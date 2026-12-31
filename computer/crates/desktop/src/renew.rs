//! Puts a newer version in the place of this app, on a Mac and only when the person asks for it.
//!
//! The image comes from this version's release on GitHub. The app in it is copied next to this one,
//! checked there, and changes places with it in one step, so there is an app at every moment. The
//! old one is kept until the new one has been started. Nothing here asks for a password: what this
//! person may not change is left alone, and they get the download page.
use std::{
    ffi::OsStr,
    fs,
    io::Write,
    os::unix::fs::PermissionsExt,
    path::{Path, PathBuf},
    process::Stdio,
    time::Duration,
};

use anyhow::{Context, anyhow, bail, ensure};
use fud_types::{Value, t};
use rustix::fs::{Access, CWD, RenameFlags, access, renameat_with};
use sha2::{Digest, Sha256};
use tempfile::TempDir;
use tokio::{process::Command, runtime::Runtime, sync::oneshot, task::JoinHandle, time::timeout};

use crate::update::{self, is_newer};

const PROGRAM: &str = "Contents/MacOS/fud-ai-desktop";
const IMAGE: &str = "Fud-AI.dmg";
/// The image of 2.4.0 has 12 MB.
const LARGEST_IMAGE: usize = 150 << 20;
const LARGEST_LIST: usize = 64 << 10;

/// Who may have signed it: this app's name, and a Developer ID of the team that releases it.
macro_rules! signed_as {
    ($identifier:literal) => {
        concat!(
            "identifier \"",
            $identifier,
            "\" and anchor apple generic",
            " and certificate 1[field.1.2.840.113635.100.6.2.6] exists",
            " and certificate leaf[field.1.2.840.113635.100.6.1.13] exists",
            " and certificate leaf[subject.OU] = \"23RV7FYH36\""
        )
    };
}
const THIS_APP: &str = signed_as!("app.fud-ai.computer");
const NEW_APP: &str = concat!(signed_as!("app.fud-ai.computer"), " and notarized");
const NEW_IMAGE: &str = concat!(signed_as!("app.fud-ai.computer.image"), " and notarized");

#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Step {
    /// How many percent are here.
    Download(u8),
    Check,
}

/// This app when it can be replaced, or None when the person has to do it.
pub async fn replaceable() -> Option<PathBuf> {
    let program = std::env::current_exe().ok()?.canonicalize().ok()?;
    let app = bundle_of(&program)?;
    let is_ours = may_replace(&app)
        && !is_from_homebrew(&app, &["/opt/homebrew", "/usr/local"].map(Path::new))
        && is_released_copy(&app).await
        && Info::of(&app).await.ok()?.version == update::VERSION;
    is_ours.then_some(app)
}

#[cfg(not(feature = "rehearsal"))]
async fn is_released_copy(app: &Path) -> bool {
    is_signed(app, THIS_APP).await.is_ok()
}

/// A rehearsal starts from a copy built here. What it installs is checked like always.
#[cfg(feature = "rehearsal")]
async fn is_released_copy(app: &Path) -> bool {
    let _ = THIS_APP;
    run("/usr/bin/codesign", ["--verify".as_ref(), app.as_os_str()])
        .await
        .is_ok()
}

/// The app around a program, unless it is where macOS puts one for this start only.
fn bundle_of(program: &Path) -> Option<PathBuf> {
    let app = program.ancestors().nth(3)?;
    let is_app = app.extension() == Some(OsStr::new("app")) && app.join(PROGRAM) == program;
    let is_passing = app
        .components()
        .any(|part| part.as_os_str() == "AppTranslocation");
    (is_app && !is_passing).then(|| app.to_owned())
}

/// Also no on an image, which is read-only. Moving a folder elsewhere needs the right to change it
/// itself, not only the folder it is in.
fn may_replace(app: &Path) -> bool {
    app.parent().is_some_and(|folder| {
        [folder, app]
            .iter()
            .all(|it| access(*it, Access::WRITE_OK).is_ok())
    })
}

/// Homebrew keeps a link to each app it put into Applications, and wants to update it itself.
fn is_from_homebrew(app: &Path, prefixes: &[&Path]) -> bool {
    let entries = |folder: PathBuf| {
        fs::read_dir(folder)
            .into_iter()
            .flatten()
            .flatten()
            .map(|entry| entry.path())
    };
    prefixes.iter().any(|prefix| {
        app.starts_with(prefix)
            || entries(prefix.join("Caskroom"))
                .flat_map(entries)
                .flat_map(entries)
                .any(|link| link.canonicalize().is_ok_and(|its| its == app))
    })
}

/// Where a version's files are.
fn release(version: &str) -> String {
    #[cfg(feature = "rehearsal")]
    if let Ok(address) = std::env::var("FUD_AI_REHEARSAL_RELEASE") {
        return address;
    }
    format!("https://github.com/apoorvdarshan/fud-ai/releases/download/computer-v{version}")
}

/// Why it didn't work, for the person.
#[derive(Debug)]
pub struct Failure {
    pub text: String,
    why: anyhow::Error,
}

impl Failure {
    fn download(why: anyhow::Error) -> Self {
        let text = t!(
            "The new version couldn't be downloaded. Check your internet connection and that there is room on this Mac, then try again. Nothing was changed."
        );
        Self { text, why }
    }

    fn check(why: anyhow::Error) -> Self {
        let text = t!(
            "The download isn't what it should be, so Fud AI didn't install it. Nothing was changed."
        );
        Self { text, why }
    }

    fn place(why: anyhow::Error) -> Self {
        let text =
            t!("The new version couldn't be put in the place of this one. Nothing was changed.");
        Self { text, why }
    }

    /// The new app is in place and isn't right, and the old one didn't go back.
    fn broken(why: anyhow::Error) -> Self {
        let text = t!("Something went wrong while Fud AI was replaced. Install it again.");
        Self { text, why }
    }

    /// The cause, for a terminal.
    pub fn log(&self) {
        eprintln!("Update: {:#}", self.why);
    }
}

/// An update that is on its way.
pub struct Renewal {
    stop: oneshot::Sender<()>,
    task: JoinHandle<Result<Option<Installed>, Failure>>,
}

impl Renewal {
    /// `done` comes after the last step. Then `end` has the result at once.
    pub fn start(
        runtime: &Runtime,
        app: PathBuf,
        version: String,
        tell: impl Fn(Step) + Send + Sync + 'static,
        done: impl FnOnce() + Send + 'static,
    ) -> Self {
        let (stop, stopped) = oneshot::channel();
        let task = runtime.spawn(async move {
            let result = renew(&app, &version, &release(&version), stopped, tell).await;
            done();
            result
        });
        Self { stop, task }
    }

    /// Stops a download. What comes after it is short and goes on to its end, so an image is never
    /// left open. None when there is no new app in place.
    pub fn end(self, runtime: &Runtime) -> Result<Option<Installed>, Failure> {
        let _ = self.stop.send(());
        runtime
            .block_on(async { timeout(Duration::from_secs(20), self.task).await })
            .map_err(|_| Failure::place(anyhow!("took too long to end")))?
            .map_err(|error| Failure::place(error.into()))?
    }
}

async fn renew(
    app: &Path,
    version: &str,
    release: &str,
    stopped: oneshot::Receiver<()>,
    tell: impl Fn(Step),
) -> Result<Option<Installed>, Failure> {
    tell(Step::Download(0));
    let folder = private_folder(&std::env::temp_dir()).map_err(Failure::download)?;
    let image = folder.path().join(IMAGE);
    let download = download(release, &image, |percent| tell(Step::Download(percent)));
    let (wanted, is) = tokio::select! {
        sums = download => sums.map_err(Failure::download)?,
        _ = stopped => return Ok(None),
    };
    tell(Step::Check);
    if is != wanted {
        return Err(Failure::check(anyhow!("wrong checksum")));
    }
    // Before macOS reads what is in it.
    is_signed(&image, NEW_IMAGE).await.map_err(Failure::check)?;

    let beside = app
        .parent()
        .context("no folder")
        .and_then(private_folder)
        .map_err(Failure::place)?;
    let new = beside.path().join("Fud AI.app");
    copy_out(&image, folder.path(), &new)
        .await
        .map_err(Failure::place)?;
    check_app(&new, version).await.map_err(Failure::check)?;
    install(app, new, beside, version).await.map(Some)
}

/// Only this person can look into it. Hidden, since one of them is next to the app for a moment.
fn private_folder(within: &Path) -> anyhow::Result<TempDir> {
    Ok(tempfile::Builder::new()
        .prefix(".fud-ai-update-")
        .permissions(fs::Permissions::from_mode(0o700))
        .tempdir_in(within)?)
}

/// Gives the checksum it should have and the one it has.
async fn download(
    release: &str,
    image: &Path,
    tell: impl Fn(u8),
) -> anyhow::Result<([u8; 32], [u8; 32])> {
    update::prepare_tls();
    let client = reqwest::Client::builder()
        .user_agent("fud-ai")
        .https_only(!cfg!(any(test, feature = "rehearsal")))
        .connect_timeout(Duration::from_secs(20))
        .read_timeout(Duration::from_secs(30))
        .timeout(Duration::from_secs(30 * 60))
        .build()?;
    let mut list = Vec::new();
    let address = format!("{release}/SHA256SUMS");
    fetch(&client, &address, LARGEST_LIST, |piece, _| {
        list.extend_from_slice(piece);
        Ok(())
    })
    .await?;
    let wanted = sum_of(&String::from_utf8_lossy(&list), IMAGE).context("no checksum")?;

    let mut file = fs::File::create_new(image)?;
    let (mut sum, mut last) = (Sha256::new(), 0);
    let address = format!("{release}/{IMAGE}");
    fetch(&client, &address, LARGEST_IMAGE, |piece, percent| {
        sum.update(piece);
        if percent != last {
            last = percent;
            tell(percent);
        }
        Ok(file.write_all(piece)?)
    })
    .await?;
    Ok((wanted, sum.finalize().into()))
}

/// Gives each piece as it comes, and how many percent are there with it.
async fn fetch(
    client: &reqwest::Client,
    address: &str,
    largest: usize,
    mut take: impl FnMut(&[u8], u8) -> anyhow::Result<()>,
) -> anyhow::Result<()> {
    let mut answer = client.get(address).send().await?.error_for_status()?;
    let whole = answer.content_length().unwrap_or(0);
    ensure!(whole <= largest as u64, "too big");
    let mut size = 0;
    while let Some(piece) = answer.chunk().await? {
        size += piece.len();
        ensure!(size <= largest, "too big");
        let percent = (size as u64 * 100).checked_div(whole).unwrap_or(0);
        take(&piece, percent.min(100) as u8)?;
    }
    Ok(())
}

/// The checksum of one file in a `SHA256SUMS`. None when it isn't there exactly once.
fn sum_of(list: &str, name: &str) -> Option<[u8; 32]> {
    let mut found = list.lines().filter_map(|line| {
        let (sum, its) = line.split_once(' ')?;
        // With a star when it was read as a binary file.
        (its.strip_prefix([' ', '*']) == Some(name)).then_some(sum)
    });
    let sum = found.next()?;
    if found.next().is_some() || sum.len() != 64 || !sum.bytes().all(|it| it.is_ascii_hexdigit()) {
        return None;
    }
    let mut bytes = [0; 32];
    for (at, byte) in bytes.iter_mut().enumerate() {
        *byte = u8::from_str_radix(&sum[at * 2..at * 2 + 2], 16).ok()?;
    }
    Some(bytes)
}

/// Takes the image away again, however it ends.
struct Mounted(PathBuf);

impl Drop for Mounted {
    fn drop(&mut self) {
        let mut eject = std::process::Command::new("/usr/bin/hdiutil");
        eject.args(["detach", "-quiet", "-force"]).arg(&self.0);
        let _ = eject
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status();
    }
}

async fn copy_out(image: &Path, folder: &Path, new: &Path) -> anyhow::Result<()> {
    let disk = folder.join("disk");
    fs::create_dir(&disk)?;
    // Made first, because it may get there and hdiutil still fail or take too long.
    let mounted = Mounted(disk.clone());
    let attach = [
        "attach",
        "-quiet",
        "-nobrowse",
        "-noautoopen",
        "-readonly",
        "-mountpoint",
    ];
    run(
        "/usr/bin/hdiutil",
        attach
            .iter()
            .map(OsStr::new)
            .chain([disk.as_os_str(), image.as_os_str()]),
    )
    .await?;
    let app = disk.join("Fud AI.app");
    ensure!(fs::symlink_metadata(&app)?.is_dir(), "no app in the image");
    run("/usr/bin/ditto", [&app, new]).await?;
    tokio::task::spawn_blocking(move || drop(mounted)).await?;
    Ok(())
}

/// Whether this copy may take the place of the app: ours, whole, accepted by Apple, the version
/// that was offered, and able to start on this Mac.
async fn check_app(app: &Path, version: &str) -> anyhow::Result<()> {
    is_signed(app, NEW_APP).await?;
    // The Mac's own rules, which can be stricter.
    let assess = ["--assess", "--type", "execute"].map(OsStr::new);
    run(
        "/usr/sbin/spctl",
        assess.into_iter().chain([app.as_os_str()]),
    )
    .await?;
    let system = run("/usr/bin/sw_vers", ["-productVersion"]).await?;
    Info::of(app)
        .await?
        .fits(version, update::VERSION, system.trim())?;
    let says = run(app.join(PROGRAM), ["--version"]).await?;
    ensure!(
        says.trim() == format!("fud-ai-desktop {version}"),
        "it says {says}"
    );
    Ok(())
}

async fn is_signed(path: &Path, rule: &str) -> anyhow::Result<()> {
    let rule = format!("-R={rule}");
    let verify = ["--verify", "--deep", "--strict", &rule].map(OsStr::new);
    run(
        "/usr/bin/codesign",
        verify.into_iter().chain([path.as_os_str()]),
    )
    .await
    .map(drop)
}

/// What an app says about itself.
#[derive(Debug)]
struct Info {
    identifier: String,
    version: String,
    /// The oldest macOS it runs on.
    system: String,
}

impl Info {
    async fn of(app: &Path) -> anyhow::Result<Self> {
        let file = app.join("Contents/Info.plist");
        let convert = ["-convert", "json", "-o", "-"].map(OsStr::new);
        let text = run(
            "/usr/bin/plutil",
            convert.into_iter().chain([file.as_os_str()]),
        )
        .await?;
        let info: Value = serde_json::from_str(&text)?;
        let word = |key: &str| info[key].as_str().unwrap_or_default().to_owned();
        Ok(Self {
            identifier: word("CFBundleIdentifier"),
            version: word("CFBundleShortVersionString"),
            system: word("LSMinimumSystemVersion"),
        })
    }

    fn fits(&self, offered: &str, running: &str, system: &str) -> anyhow::Result<()> {
        ensure!(self.identifier == "app.fud-ai.computer", "another app");
        ensure!(self.version == offered, "it is version {}", self.version);
        ensure!(is_newer(&self.version, running), "not newer");
        ensure!(
            numbers(&self.system)? <= numbers(system)?,
            "needs macOS {}",
            self.system
        );
        Ok(())
    }
}

/// "12.0" → [12, 0, 0]
fn numbers(version: &str) -> anyhow::Result<[u32; 3]> {
    let mut numbers = [0; 3];
    for (at, part) in version.split('.').enumerate() {
        *numbers.get_mut(at).context("no version")? = part.parse()?;
    }
    Ok(numbers)
}

/// Runs a program without a shell and gives what it says.
async fn run<Word: AsRef<OsStr>>(
    program: impl AsRef<Path>,
    words: impl IntoIterator<Item = Word>,
) -> anyhow::Result<String> {
    let program = program.as_ref();
    let name = program.file_name().unwrap_or_default().to_string_lossy();
    let output = Command::new(program)
        .args(words)
        .current_dir("/")
        .stdin(Stdio::null())
        .kill_on_drop(true)
        .output();
    let output = timeout(Duration::from_secs(180), output)
        .await
        .with_context(|| format!("{name} took too long"))??;
    if !output.status.success() {
        let why = String::from_utf8_lossy(&output.stderr);
        bail!("{name}: {} {}", output.status, why.trim());
    }
    Ok(String::from_utf8(output.stdout)?)
}

/// Changes places with the app that runs. When anything is wrong afterwards, back again.
async fn install(
    app: &Path,
    new: PathBuf,
    beside: TempDir,
    version: &str,
) -> Result<Installed, Failure> {
    let there = Info::of(app).await.map_err(Failure::place)?.version;
    if there != update::VERSION {
        return Err(Failure::place(anyhow!("version {there} is there already")));
    }
    swap(app, &new).map_err(Failure::place)?;
    let installed = Installed {
        app: app.to_owned(),
        old: new,
        beside,
    };
    // Another program of this person could have changed it between the first look and the swap.
    let checked = async {
        is_signed(app, NEW_APP).await?;
        ensure!(Info::of(app).await?.version == version, "another version");
        Ok(())
    };
    match checked.await {
        Ok(()) => Ok(installed),
        Err(why) => {
            installed.undo().map_err(Failure::broken)?;
            Err(Failure::check(why))
        }
    }
}

/// One step for the disk, so there is never a moment without an app.
fn swap(one: &Path, other: &Path) -> anyhow::Result<()> {
    Ok(renameat_with(CWD, one, CWD, other, RenameFlags::EXCHANGE)?)
}

/// The new app is in its place. The old one is kept until this is dropped.
#[derive(Debug)]
pub struct Installed {
    app: PathBuf,
    old: PathBuf,
    beside: TempDir,
}

impl Installed {
    fn undo(mut self) -> anyhow::Result<()> {
        let undone = swap(&self.app, &self.old);
        // Better a hidden folder too many than the last good copy gone.
        self.beside.disable_cleanup(undone.is_err());
        undone
    }

    /// Opens the new app, or the old one again when the system doesn't open it. For when this one
    /// has ended its work.
    pub fn open(self) {
        let app = self.app.clone();
        if !open(&app) && self.undo().is_ok() {
            open(&app);
        }
    }
}

fn open(app: &Path) -> bool {
    let mut open = std::process::Command::new("/usr/bin/open");
    // Another one, since this one is still ending.
    open.arg("-n");
    #[cfg(feature = "rehearsal")]
    open.arg("-g");
    // It starts from the system, which doesn't know what a terminal had set, such as where the
    // diary is.
    for (name, value) in std::env::vars_os() {
        let word = name.to_string_lossy();
        if word.starts_with("FUD_AI_") || word == "XDG_CONFIG_HOME" {
            let mut setting = name;
            setting.push("=");
            setting.push(value);
            open.arg("--env").arg(setting);
        }
    }
    open.arg(app)
        .stdin(Stdio::null())
        .status()
        .is_ok_and(|status| status.success())
}

#[cfg(test)]
mod tests {
    use std::{io::Read, net::TcpListener, os::unix::fs::symlink, time::Instant};

    use super::*;

    const SUM: &str = "7150bf1918a916fc3fd477c1fe94cd06160c7ac831b4d7aa179e0c318788422c";

    #[test]
    fn only_an_app_that_stays_where_it_is_gets_replaced() {
        let of = |program: &str| bundle_of(Path::new(program));
        assert_eq!(
            of("/Applications/Fud AI.app/Contents/MacOS/fud-ai-desktop"),
            Some("/Applications/Fud AI.app".into())
        );
        for not in [
            "/Users/a/fud-ai/target/debug/fud-ai-desktop",
            "/private/var/folders/x/T/AppTranslocation/1-2/d/Fud AI.app/Contents/MacOS/fud-ai-desktop",
            "/Applications/Fud AI.app/Contents/Helpers/fud-ai-desktop",
            "/Applications/Fud AI/Contents/MacOS/fud-ai-desktop",
            "/fud-ai-desktop",
        ] {
            assert_eq!(of(not), None, "{not}");
        }
    }

    #[test]
    fn an_app_that_this_person_may_not_change_is_left_alone() {
        let folder = tempfile::tempdir().unwrap();
        let app = folder.path().join("Fud AI.app");
        fs::create_dir(&app).unwrap();
        let allow = |path: &Path, mode| {
            fs::set_permissions(path, fs::Permissions::from_mode(mode)).unwrap()
        };
        assert!(may_replace(&app));
        allow(&app, 0o555);
        assert!(!may_replace(&app));
        allow(&app, 0o755);
        allow(folder.path(), 0o555);
        assert!(!may_replace(&app));
        allow(folder.path(), 0o755);
        assert!(!may_replace(Path::new("/System/Applications/Notes.app")));
    }

    #[test]
    fn homebrew_keeps_its_own() {
        let folder = tempfile::tempdir().unwrap();
        let root = folder.path().canonicalize().unwrap();
        let (app, brew) = (root.join("Fud AI.app"), root.join("homebrew"));
        let version = brew.join("Caskroom/fud-ai-app/2.4.0");
        fs::create_dir_all(&version).unwrap();
        fs::create_dir(&app).unwrap();
        assert!(!is_from_homebrew(&app, &[&brew]));
        symlink(&app, version.join("Fud AI.app")).unwrap();
        assert!(is_from_homebrew(&app, &[&brew]));
        assert!(is_from_homebrew(&version.join("Fud AI.app"), &[&brew]));
        assert!(!is_from_homebrew(&app, &[&root.join("nothing")]));
    }

    #[test]
    fn a_checksum_is_only_taken_when_it_is_clear() {
        let list = format!(
            "{}  fud-ai-macos-x64.tar.gz\n{SUM}  Fud-AI.dmg\n",
            "0".repeat(64)
        );
        assert_eq!(sum_of(&list, IMAGE).unwrap()[..3], [0x71, 0x50, 0xbf]);
        assert!(sum_of(&format!("{SUM} *Fud-AI.dmg\r\n"), IMAGE).is_some());
        for unclear in [
            String::new(),
            format!("{SUM}  Fud-AI.dmg.old"),
            format!("{SUM}  old/Fud-AI.dmg"),
            format!("{SUM}  Fud-AI.dmg\n{}  Fud-AI.dmg", "0".repeat(64)),
            format!("{}  Fud-AI.dmg", &SUM[1..]),
            format!("+{}  Fud-AI.dmg", &SUM[1..]),
            format!("é{}  Fud-AI.dmg", &SUM[2..]),
        ] {
            assert_eq!(sum_of(&unclear, IMAGE), None, "{unclear}");
        }
    }

    #[test]
    fn only_the_offered_newer_version_for_this_mac_fits() {
        let info = |identifier: &str, version: &str, system: &str| Info {
            identifier: identifier.into(),
            version: version.into(),
            system: system.into(),
        };
        let ours = "app.fud-ai.computer";
        assert!(
            info(ours, "2.5.0", "12.0")
                .fits("2.5.0", "2.4.0", "12.0.1")
                .is_ok()
        );
        assert!(
            info(ours, "2.5.0", "12.0")
                .fits("2.5.0", "2.4.0", "27.3")
                .is_ok()
        );
        for (info, offered, running) in [
            (info("app.fud-ai.other", "2.5.0", "12.0"), "2.5.0", "2.4.0"),
            (info(ours, "2.4.9", "12.0"), "2.5.0", "2.4.0"),
            (info(ours, "2.4.0", "12.0"), "2.4.0", "2.4.0"),
            (info(ours, "2.3.0", "12.0"), "2.3.0", "2.4.0"),
            (info(ours, "2.5.0", "28.0"), "2.5.0", "2.4.0"),
            (info(ours, "2.5.0", ""), "2.5.0", "2.4.0"),
        ] {
            assert!(info.fits(offered, running, "27.3").is_err(), "{info:?}");
        }
    }

    #[test]
    fn two_apps_change_places_and_back() {
        let folder = tempfile::tempdir().unwrap();
        let [app, old] = ["Fud AI.app", "other/Fud AI.app"].map(|it| folder.path().join(it));
        for (path, says) in [(&app, "new"), (&old, "old")] {
            fs::create_dir_all(path).unwrap();
            fs::write(path.join("version"), says).unwrap();
        }
        let beside = tempfile::tempdir().unwrap();
        let installed = Installed {
            app: app.clone(),
            old: old.clone(),
            beside,
        };
        installed.undo().unwrap();
        assert_eq!(fs::read_to_string(app.join("version")).unwrap(), "old");
        assert_eq!(fs::read_to_string(old.join("version")).unwrap(), "new");
        assert!(swap(&app, &folder.path().join("missing")).is_err());
        assert!(app.is_dir());
    }

    /// Answers each request with the file of that name, and says it has `extra` more bytes.
    fn serve(files: Vec<(&'static str, Vec<u8>)>, extra: usize) -> String {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = format!("http://{}", listener.local_addr().unwrap());
        std::thread::spawn(move || {
            for connection in listener.incoming() {
                let mut connection = connection.unwrap();
                let mut asked = [0; 2048];
                let size = connection.read(&mut asked).unwrap();
                let asked = String::from_utf8_lossy(&asked[..size]).into_owned();
                let file = files
                    .iter()
                    .find(|(name, _)| asked.starts_with(&format!("GET /{name} ")));
                let _ = match file {
                    Some((name, data)) => {
                        let length = data.len() + if *name == IMAGE { extra } else { 0 };
                        let head = format!(
                            "HTTP/1.1 200 OK\r\nContent-Length: {length}\r\nConnection: close\r\n\r\n"
                        );
                        connection.write_all(&[head.as_bytes(), data].concat())
                    }
                    None => connection.write_all(
                        b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
                    ),
                };
            }
        });
        address
    }

    fn list_for(image: &[u8]) -> Vec<u8> {
        let sum: String = Sha256::digest(image)
            .iter()
            .map(|byte| format!("{byte:02x}"))
            .collect();
        format!("{sum}  {IMAGE}\n").into_bytes()
    }

    async fn why_not(address: &str) -> String {
        let folder = tempfile::tempdir().unwrap();
        let app = folder.path().join("Fud AI.app");
        fs::create_dir(&app).unwrap();
        let (_stop, stopped) = oneshot::channel();
        let failure = renew(&app, "99.0.0", address, stopped, |_| ())
            .await
            .unwrap_err();
        let left = fs::read_dir(folder.path()).unwrap().count();
        assert_eq!(left, 1, "only the app is left");
        format!("{:#}", failure.why)
    }

    #[tokio::test]
    async fn a_download_that_is_not_right_replaces_nothing() {
        let image = b"not an image".to_vec();
        let good = list_for(&image);
        let why = async |files, extra| why_not(&serve(files, extra)).await;

        assert!(why(vec![], 0).await.contains("404"));
        assert!(
            why(vec![("SHA256SUMS", b"nothing".to_vec())], 0)
                .await
                .contains("no checksum")
        );
        assert!(
            why(vec![("SHA256SUMS", vec![b'a'; LARGEST_LIST + 1])], 0)
                .await
                .contains("too big")
        );
        assert!(
            why(vec![("SHA256SUMS", good.clone())], 0)
                .await
                .contains("404")
        );
        let wrong = vec![("SHA256SUMS", list_for(b"other")), (IMAGE, image.clone())];
        assert_eq!(why(wrong, 0).await, "wrong checksum");
        let both = vec![("SHA256SUMS", good), (IMAGE, image)];
        assert!(why(both.clone(), LARGEST_IMAGE).await.contains("too big"));
        // The connection ends too early.
        let early = why(both.clone(), 100).await;
        assert!(
            early.contains("body") || early.contains("request"),
            "{early}"
        );
        // The right checksum of something that isn't signed.
        assert!(why(both, 0).await.starts_with("codesign"));
    }

    #[test]
    fn a_download_can_be_stopped() {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let address = format!("http://{}", listener.local_addr().unwrap());
        let runtime = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(1)
            .enable_all()
            .build()
            .unwrap();
        let (stop, stopped) = oneshot::channel();
        // It waits for an answer that never comes.
        let task = runtime.spawn(async move {
            renew(
                Path::new("/nowhere/Fud AI.app"),
                "99.0.0",
                &address,
                stopped,
                |_| (),
            )
            .await
        });
        let connection = listener.accept().unwrap();
        let began = Instant::now();
        let ended = Renewal { stop, task }.end(&runtime);
        assert!(matches!(ended, Ok(None)));
        assert!(began.elapsed() < Duration::from_secs(5));
        drop(connection);
    }

    /// What a program that changed the new app after its check would get.
    #[tokio::test]
    async fn a_new_app_that_changed_goes_out_again() {
        let folder = tempfile::tempdir().unwrap();
        let make = |app: &Path, version: &str| {
            fs::create_dir_all(app.join("Contents")).unwrap();
            let info = include_str!("../macos/Info.plist").replace("@VERSION@", version);
            fs::write(app.join("Contents/Info.plist"), info).unwrap();
        };
        let app = folder.path().join("Fud AI.app");
        for (there, says) in [(update::VERSION, "codesign"), ("98.0.0", "version 98.0.0")] {
            make(&app, there);
            let beside = private_folder(folder.path()).unwrap();
            let new = beside.path().join("Fud AI.app");
            make(&new, "99.0.0");
            let failure = install(&app, new, beside, "99.0.0").await.unwrap_err();
            assert!(failure.why.to_string().starts_with(says), "{failure:?}");
            assert_eq!(Info::of(&app).await.unwrap().version, there);
            assert_eq!(fs::read_dir(folder.path()).unwrap().count(), 1);
        }
    }

    /// With the released image, by `release/desktop/try-update-macos.sh`.
    #[tokio::test]
    #[ignore = "needs a released image"]
    async fn a_released_app_passes_and_a_changed_one_does_not() {
        let image = PathBuf::from(std::env::var_os("FUD_AI_RELEASED_IMAGE").unwrap());
        is_signed(&image, NEW_IMAGE).await.unwrap();
        assert!(is_signed(&image, NEW_APP).await.is_err());

        let folder = tempfile::tempdir().unwrap();
        let app = folder.path().join("Fud AI.app");
        copy_out(&image, folder.path(), &app).await.unwrap();
        is_signed(&app, THIS_APP).await.unwrap();
        is_signed(&app, NEW_APP).await.unwrap();
        let version = Info::of(&app).await.unwrap().version;
        let why = check_app(&app, "99.0.0").await.unwrap_err();
        assert_eq!(why.to_string(), format!("it is version {version}"));

        let changed = |name: &str| {
            let copy = folder.path().join(name);
            let status = std::process::Command::new("/usr/bin/ditto")
                .args([&app, &copy])
                .status();
            assert!(status.unwrap().success());
            copy
        };
        let one = changed("one.app");
        let mut program = fs::OpenOptions::new()
            .append(true)
            .open(one.join(PROGRAM))
            .unwrap();
        program.write_all(b"more").unwrap();
        drop(program);
        let two = changed("two.app");
        let info = two.join("Contents/Info.plist");
        let text = fs::read_to_string(&info).unwrap();
        fs::write(&info, text.replace(&version, "99.0.0")).unwrap();
        let three = changed("three.app");
        fs::write(three.join("Contents/Resources/more"), "more").unwrap();
        // Whole, but signed by nobody.
        let four = changed("four.app");
        let status = std::process::Command::new("/usr/bin/codesign")
            .args([
                "--force",
                "--sign",
                "-",
                "--identifier",
                "app.fud-ai.computer",
            ])
            .arg(&four)
            .status();
        assert!(status.unwrap().success());
        for app in [one, two, three, four] {
            let why = check_app(&app, "99.0.0").await.unwrap_err().to_string();
            assert!(why.starts_with("codesign"), "{why}");
        }
        assert!(
            is_signed(Path::new("/System/Applications/Notes.app"), NEW_APP)
                .await
                .is_err()
        );
    }
}
