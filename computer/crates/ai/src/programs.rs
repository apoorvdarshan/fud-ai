//! AI programs that are already on the computer, such as Claude Code. Each one runs unchanged with
//! the sign-in the person gave it. Fud AI never reads its files or tokens, gives it no tools and
//! starts it in an empty folder. What the person wrote goes in through stdin or a file, never
//! through the command line.
use std::{
    collections::HashMap,
    ffi::OsString,
    path::{Path, PathBuf},
    process::Stdio,
    time::Duration,
};

use base64::{Engine, prelude::BASE64_STANDARD};
use fud_types::{Photo, t};
use serde_json::{Value, json};
use tokio::{
    io::{AsyncBufReadExt, AsyncReadExt, AsyncWriteExt, BufReader},
    process::{Child, Command},
};

use crate::{
    error::{AiError, Kind, Result, classify_program},
    wire::Deltas,
};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Sort {
    Claude,
    Codex,
    OpenCode,
    Copilot,
    Grok,
    Cursor,
    Qwen,
    Goose,
    Vibe,
    Droid,
    Amp,
}

pub struct Program {
    pub id: &'static str,
    pub name: &'static str,
    command: &'static str,
    sort: Sort,
    pub install: &'static str,
    pub sign_in: &'static str,
    /// Prints whether someone is signed in, without asking the AI anything.
    check: &'static [&'static str],
    pub models: &'static [(&'static str, &'static str)],
    pub vision: bool,
    note: &'static str,
}

/// The program's own choice.
pub const DEFAULT: &str = "default";

static ALL: [Program; 11] = [
    Program {
        id: "claude-code",
        name: "Claude Code",
        command: "claude",
        sort: Sort::Claude,
        install: "https://code.claude.com/docs/en/setup",
        sign_in: "claude auth login",
        check: &["auth", "status"],
        models: &[
            // Haiku can't think less here, which makes it the slower one.
            ("sonnet", "Claude Sonnet"),
            ("haiku", "Claude Haiku"),
            ("opus", "Claude Opus"),
            (DEFAULT, "Your default"),
        ],
        vision: true,
        note: "Counts towards the limits of your own Claude plan.",
    },
    Program {
        id: "codex",
        name: "Codex",
        command: "codex",
        sort: Sort::Codex,
        install: "https://developers.openai.com/codex/cli",
        sign_in: "codex login",
        check: &["login", "status"],
        models: &[
            (DEFAULT, "Codex's default"),
            ("gpt-6-luna", "GPT-6 Luna"),
            ("gpt-6.1-terra", "GPT-6.1 Terra"),
            ("gpt-6.3-astra", "GPT-6.3 Astra"),
        ],
        vision: true,
        note: "Counts towards the limits of your own ChatGPT plan.",
    },
    Program {
        id: "opencode",
        name: "OpenCode",
        command: "opencode",
        sort: Sort::OpenCode,
        install: "https://opencode.ai/docs",
        sign_in: "opencode auth login",
        check: &[],
        models: &[(DEFAULT, "OpenCode's default")],
        vision: true,
        note: "Uses the providers you connected in OpenCode, and their limits.",
    },
    Program {
        id: "copilot",
        name: "GitHub Copilot CLI",
        command: "copilot",
        sort: Sort::Copilot,
        install: "https://docs.github.com/copilot/how-tos/copilot-cli",
        sign_in: "copilot login",
        check: &[],
        models: &[(DEFAULT, "Copilot's default")],
        vision: true,
        note: "Each question uses credits of your own Copilot plan.",
    },
    Program {
        id: "grok",
        name: "Grok CLI",
        command: "grok",
        sort: Sort::Grok,
        install: "https://docs.x.ai/build/overview",
        sign_in: "grok login",
        check: &["models"],
        models: &[(DEFAULT, "Grok's default")],
        vision: true,
        note: "Uses your own Grok plan or credits.",
    },
    Program {
        id: "cursor",
        name: "Cursor Agent",
        command: "cursor-agent",
        sort: Sort::Cursor,
        install: "https://cursor.com/cli",
        sign_in: "cursor-agent login",
        check: &["status"],
        models: &[(DEFAULT, "Cursor's default")],
        vision: false,
        note: "Uses your own Cursor plan. It could read files on this computer, and can't look at photos here.",
    },
    Program {
        id: "qwen-code",
        name: "Qwen Code",
        command: "qwen",
        sort: Sort::Qwen,
        install: "https://qwenlm.github.io/qwen-code-docs",
        sign_in: "qwen",
        check: &[],
        models: &[(DEFAULT, "Qwen Code's default")],
        vision: false,
        note: "Uses the sign-in or key you gave Qwen Code. Can't look at photos here.",
    },
    Program {
        id: "goose",
        name: "Goose",
        command: "goose",
        sort: Sort::Goose,
        install: "https://goose-docs.ai/docs/getting-started/installation",
        sign_in: "goose configure",
        check: &[],
        models: &[(DEFAULT, "Goose's default")],
        vision: false,
        note: "Uses the provider you set up in Goose. Can't look at photos here.",
    },
    Program {
        id: "vibe",
        name: "Mistral Vibe",
        command: "vibe",
        sort: Sort::Vibe,
        install: "https://docs.mistral.ai/mistral-vibe",
        sign_in: "vibe --setup",
        check: &[],
        models: &[(DEFAULT, "Vibe's default")],
        vision: false,
        note: "Uses your own Mistral plan or key. Can't look at photos here.",
    },
    Program {
        id: "droid",
        name: "Factory Droid",
        command: "droid",
        sort: Sort::Droid,
        install: "https://docs.factory.ai/cli/getting-started/overview",
        sign_in: "droid",
        check: &[],
        models: &[(DEFAULT, "Droid's default")],
        vision: false,
        note: "Uses your own Factory plan. It could read files on this computer, and can't look at photos here.",
    },
    Program {
        id: "amp",
        name: "Amp",
        command: "amp",
        sort: Sort::Amp,
        install: "https://ampcode.com/manual",
        sign_in: "amp login",
        check: &[],
        models: &[(DEFAULT, "Amp's default")],
        vision: false,
        note: "Each question costs Amp credits. Can't look at photos here.",
    },
];

pub fn all() -> &'static [Program] {
    &ALL
}

impl Program {
    /// The variable whose key pays instead of the person's plan. Claude Code and Codex prefer it
    /// to their sign-in when they run without a window; Codex ignores `OPENAI_API_KEY` there.
    pub fn billed_key(&self, places: &Places) -> Option<&'static str> {
        let names: &[&str] = match self.sort {
            Sort::Claude => &["ANTHROPIC_AUTH_TOKEN", "ANTHROPIC_API_KEY"],
            Sort::Codex => &["CODEX_API_KEY"],
            _ => &[],
        };
        names.iter().copied().find(|name| places.has(name))
    }

    /// Such as "Claude Sonnet" for `sonnet`. Nothing for the program's own choice.
    pub fn model_name(&self, id: &str) -> Option<&'static str> {
        let mut models = self.models.iter().filter(|(model, _)| *model != DEFAULT);
        models
            .find(|(model, _)| *model == id)
            .map(|(_, name)| *name)
    }

    pub fn note(&self, places: &Places) -> String {
        match self.billed_key(places) {
            Some(key) => t!(
                "{key} is set, so {} bills that key instead of your plan. Unset it to use your plan.",
                self.name
            ),
            // Grok prefers its sign-in.
            None if self.sort == Sort::Grok && places.has("XAI_API_KEY") => {
                t!(
                    "{} XAI_API_KEY is set, so without a sign-in it bills that key.",
                    self.note
                )
            }
            None => self.note.to_owned(),
        }
    }

    pub fn file(&self, places: &Places) -> Option<PathBuf> {
        places.find(self.command)
    }
}

pub fn find(id: &str) -> Option<&'static Program> {
    ALL.iter().find(|program| program.id == id)
}

/// Where programs are looked for and what they are told about this computer.
#[derive(Clone)]
pub struct Places {
    folders: Vec<PathBuf>,
    /// Tests see only their own folder.
    pub env: HashMap<String, String>,
}

impl Places {
    pub fn system() -> Self {
        let env: HashMap<String, String> = std::env::vars_os()
            .filter_map(|(key, value)| Some((key.into_string().ok()?, value.into_string().ok()?)))
            .collect();
        let mut folders: Vec<PathBuf> = std::env::var_os("PATH")
            .map(|path| std::env::split_paths(&path).collect())
            .unwrap_or_default();
        let home = PathBuf::from(
            env.get("HOME")
                .or_else(|| env.get("USERPROFILE"))
                .cloned()
                .unwrap_or_default(),
        );
        // Started from the desktop, a program gets a short PATH without these.
        folders.extend(
            [
                ".local/bin",
                ".bun/bin",
                ".npm-global/bin",
                ".cargo/bin",
                ".opencode/bin",
                ".amp/bin",
                ".grok/bin",
                ".factory/bin",
                ".volta/bin",
            ]
            .map(|folder| home.join(folder)),
        );
        if cfg!(windows) {
            folders.extend(
                env.get("APPDATA")
                    .map(|folder| Path::new(folder).join("npm")),
            );
        } else {
            folders.extend(
                [
                    "/opt/homebrew/bin",
                    "/usr/local/bin",
                    "/home/linuxbrew/.linuxbrew/bin",
                ]
                .map(PathBuf::from),
            );
        }
        Places::new(folders, env)
    }

    /// A relative folder could hold anyone's program.
    pub fn new(folders: Vec<PathBuf>, env: HashMap<String, String>) -> Self {
        let mut unique: Vec<PathBuf> = Vec::new();
        for folder in folders.into_iter().filter(|folder| folder.is_absolute()) {
            if !unique.contains(&folder) {
                unique.push(folder);
            }
        }
        Places {
            folders: unique,
            env,
        }
    }

    fn has(&self, name: &str) -> bool {
        self.env
            .get(name)
            .is_some_and(|value| !value.trim().is_empty())
    }

    pub fn find(&self, command: &str) -> Option<PathBuf> {
        let names: Vec<String> = if cfg!(windows) {
            ["exe", "cmd", "bat"]
                .iter()
                .map(|end| format!("{command}.{end}"))
                .collect()
        } else {
            vec![command.to_owned()]
        };
        self.folders
            .iter()
            .flat_map(|folder| names.iter().map(|name| folder.join(name)))
            .find(|file| is_program(file))
    }

    pub fn command(&self, program: &Path, folder: &Path) -> Command {
        let mut command = Command::new(program);
        if let Ok(path) = std::env::join_paths(&self.folders) {
            command.env("PATH", path);
        }
        // Fud AI may itself run inside one of these programs.
        for (name, _) in std::env::vars_os() {
            let name_text = name.to_string_lossy();
            if name_text == "CLAUDECODE"
                || name_text.starts_with("CLAUDE_CODE_ENTRY")
                || name_text.starts_with("OPENCODE_SESSION")
                || name_text.starts_with("FUD_AI")
            {
                command.env_remove(&name);
            }
        }
        command
            .current_dir(folder)
            .env("NO_COLOR", "1")
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .kill_on_drop(true);
        #[cfg(unix)]
        command.process_group(0);
        #[cfg(windows)]
        command.creation_flags(0x0800_0000); // no console window
        command
    }
}

fn is_program(file: &Path) -> bool {
    let Ok(about) = std::fs::metadata(file) else {
        return false;
    };
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        about.is_file() && about.permissions().mode() & 0o111 != 0
    }
    #[cfg(not(unix))]
    about.is_file()
}

/// Ends a program and everything it started, also when the person cancels.
pub struct Running {
    pub child: Child,
}

impl Drop for Running {
    fn drop(&mut self) {
        let Some(id) = self.child.id() else { return };
        #[cfg(unix)]
        if let Some(group) = i32::try_from(id)
            .ok()
            .and_then(rustix::process::Pid::from_raw)
        {
            let _ = rustix::process::kill_process_group(group, rustix::process::Signal::KILL);
        }
        #[cfg(windows)]
        let _ = std::process::Command::new("taskkill")
            .args(["/T", "/F", "/PID", &id.to_string()])
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn();
        #[cfg(not(any(unix, windows)))]
        let _ = id;
    }
}

/// Runs a short command and returns whether it went well and what it printed.
pub async fn output(
    places: &Places,
    program: &Path,
    args: &[&str],
    patience: Duration,
) -> Option<(bool, String)> {
    let folder = tempfile::tempdir().ok()?;
    let mut command = places.command(program, folder.path());
    command.args(args).stdin(Stdio::null());
    let mut running = Running {
        child: command.spawn().ok()?,
    };
    let (mut out, mut errors) = (
        running.child.stdout.take()?.take(1 << 20),
        running.child.stderr.take()?.take(1 << 16),
    );
    let work = async {
        let (mut text, mut more) = (Vec::new(), Vec::new());
        let (_, _, status) = tokio::join!(
            out.read_to_end(&mut text),
            errors.read_to_end(&mut more),
            running.child.wait()
        );
        text.push(b'\n');
        text.extend(more);
        Some((
            status.ok()?.success(),
            String::from_utf8_lossy(&text).trim().to_owned(),
        ))
    };
    tokio::time::timeout(patience, work).await.ok()?
}

/// What a program says about itself.
#[derive(Clone, Debug, Default)]
pub struct State {
    pub version: Option<String>,
    /// `None` when only a real question shows it.
    pub signed_in: Option<bool>,
}

pub async fn state(places: &Places, program: &Program, file: &Path) -> State {
    const PATIENCE: Duration = Duration::from_secs(8);
    let version = output(places, file, &["--version"], PATIENCE);
    let check = async {
        if program.check.is_empty() {
            None
        } else {
            output(places, file, program.check, PATIENCE).await
        }
    };
    let (version, check) = tokio::join!(version, check);
    State {
        version: version
            .filter(|(went_well, _)| *went_well)
            .and_then(|(_, text)| version_in(&text)),
        signed_in: check.map(|(went_well, text)| {
            // Only the yes or no is used; the rest can name the person.
            if let Some(answer) = serde_json::from_str::<Value>(&text)
                .ok()
                .and_then(|json| json["loggedIn"].as_bool())
            {
                return answer;
            }
            let text = text.to_lowercase();
            went_well
                && ![
                    "not logged in",
                    "not authenticated",
                    "not signed in",
                    "logged out",
                ]
                .iter()
                .any(|part| text.contains(part))
        }),
    }
}

fn version_in(text: &str) -> Option<String> {
    let word = text
        .split_whitespace()
        .map(|word| word.trim_start_matches('v'))
        .find(|word| word.starts_with(|c: char| c.is_ascii_digit()) && word.contains('.'))?;
    Some(word.trim_end_matches([',', ')', '.']).to_owned())
}

/// The models OpenCode can use now.
pub async fn opencode_models(places: &Places, file: &Path) -> Vec<Value> {
    let Some((true, text)) = output(places, file, &["models"], Duration::from_secs(15)).await
    else {
        return Vec::new();
    };
    let is_model = |line: &&str| line.contains('/') && is_model_name(line);
    text.lines()
        .map(str::trim)
        .filter(is_model)
        .map(|id| json!({ "id": id, "name": id, "vision": null }))
        .collect()
}

/// A model's name is the one thing of the settings that goes on a command line.
pub fn is_model_name(name: &str) -> bool {
    !name.is_empty()
        && !name.starts_with('-')
        && name
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || "._:/@-#[]".contains(c))
}

pub struct Question<'a> {
    pub model: &'a str,
    pub system: &'a str,
    pub prompt: &'a str,
    pub photos: &'a [Photo],
}

const PATIENCE: Duration = Duration::from_secs(300);

pub async fn ask(
    places: &Places,
    program: &'static Program,
    question: Question<'_>,
    deltas: Option<&Deltas>,
) -> Result<String> {
    let file = places.find(program.command).ok_or(Kind::NotInstalled)?;
    if !question.photos.is_empty() && !program.vision {
        return Err(Kind::NoVision.into());
    }
    if !is_model_name(question.model) {
        return Err(Kind::ModelGone.into());
    }
    let folder = tempfile::Builder::new()
        .prefix("fud-ai-")
        .tempdir()
        .map_err(|_| Kind::Generic)?;
    let mut command = places.command(&file, folder.path());
    let input =
        arrange(program, &question, folder.path(), &mut command).map_err(|_| Kind::Generic)?;
    let mut running = Running {
        child: command.spawn().map_err(|_| Kind::Generic)?,
    };
    tokio::time::timeout(PATIENCE, talk(program.sort, &mut running, input, deltas))
        .await
        .map_err(|_| Kind::Timeout)?
}

/// Sets the arguments and writes the files; returns what goes to stdin.
fn arrange(
    program: &Program,
    question: &Question,
    folder: &Path,
    command: &mut Command,
) -> std::io::Result<Vec<u8>> {
    let mut args: Vec<OsString> = Vec::new();
    let mut add = |list: &[&str]| args.extend(list.iter().map(OsString::from));
    let write = |name: &str, content: &[u8]| {
        let file = folder.join(name);
        std::fs::write(&file, content).map(|()| file)
    };
    let model = Some(question.model).filter(|model| *model != DEFAULT);
    // For programs without a system prompt of their own.
    let whole = format!("{}\n\n{}", question.system, question.prompt);
    let mut input = whole.clone().into_bytes();
    let photos: Vec<PathBuf> = match program.sort {
        Sort::Claude => Vec::new(),
        _ => question
            .photos
            .iter()
            .enumerate()
            .map(|(at, photo)| write(&format!("photo-{}.jpg", at + 1), &photo.data))
            .collect::<std::io::Result<_>>()?,
    };

    match program.sort {
        Sort::Claude => {
            add(&[
                "-p",
                "--output-format",
                "stream-json",
                "--input-format",
                "stream-json",
                "--include-partial-messages",
                "--verbose",
            ]);
            add(&[
                "--tools",
                "",
                "--strict-mcp-config",
                "--restricted",
                "--safe-mode",
                "--disable-slash-commands",
            ]);
            add(&[
                "--no-session-persistence",
                "--no-chrome",
                "--permission-prompts",
                "none",
            ]);
            // Short thinking, as on the phone: half the wait for the same food.
            add(&[
                "--effort",
                "low",
                "--settings",
                r#"{"alwaysThinkingEnabled":false}"#,
            ]);
            add(&["--system-prompt-file", "system.txt"]);
            write("system.txt", question.system.as_bytes())?;
            let mut content: Vec<Value> = question.photos.iter().map(|photo| json!({ "type": "image", "source": {
                "type": "base64", "media_type": photo.mime, "data": BASE64_STANDARD.encode(&photo.data) } })).collect();
            content.push(json!({ "type": "text", "text": question.prompt }));
            input = format!(
                "{}\n",
                json!({ "type": "user", "message": { "role": "user", "content": content } })
            )
            .into_bytes();
        }
        Sort::Codex => {
            add(&[
                "exec",
                "--json",
                "--ephemeral",
                "--skip-git-repo-check",
                "--ignore-user-config",
                "--ignore-rules",
                "--sandbox",
                "read-only",
            ]);
            add(&[
                "--web-search",
                "disabled",
                "--no-subagents",
                "--disable",
                "shell_tool",
                "--disable",
                "apps",
                "--color",
                "never",
                "--effort",
                "low",
            ]);
        }
        Sort::OpenCode => {
            // Read from the folder it starts in.
            let config = json!({ "$schema": "https://opencode.ai/config.json", "default_agent": "fud", "snapshots": false, "agents": { "fud": {
                "mode": "primary", "system": question.system, "permissions": [{ "action": "*", "resource": "*", "effect": "deny" }] } } });
            write("opencode.json", config.to_string().as_bytes())?;
            input = question.prompt.as_bytes().to_vec();
            add(&[
                "run",
                "--standalone",
                "--agent",
                "fud",
                "--archived",
                "--title",
                "Fud AI",
                "--format",
                "json",
            ]);
        }
        Sort::Copilot => {
            add(&[
                "-s",
                "--output-format=text",
                "--available-tools=",
                "--no-custom-instructions",
                "--disable-builtin-mcps",
                "--no-ask-user",
                "--no-auto-update",
            ]);
        }
        Sort::Grok => {
            add(&[
                "--prompt-file",
                "prompt.txt",
                "--output-format",
                "streaming-json",
                "--tools",
                "",
                "--disable-web-search",
            ]);
            add(&[
                "--no-subagents",
                "--no-memory",
                "--no-plan",
                "--no-auto-update",
            ]);
            write("prompt.txt", whole.as_bytes())?;
            input.clear();
        }
        Sort::Cursor => add(&["-p", "--output-format", "text", "--mode", "ask", "--trust"]),
        Sort::Qwen => add(&[
            "--output-format",
            "stream-json",
            "--include-partial-messages",
            "--safe-mode",
            "--exclude-tools",
            "shell,write,edit,read_file,web_fetch,agent",
            "--max-session-turns",
            "2",
        ]),
        Sort::Goose => {
            // Its mode without any tools.
            command.env("GOOSE_MODE", "chat");
            add(&["run", "--no-session", "-q", "--max-turns", "2", "-i", "-"]);
        }
        Sort::Vibe => {
            // Naming one tool turns off all others, and none has this name.
            add(&[
                "-p",
                "--output",
                "text",
                "--enabled-tools",
                "none",
                "--max-turns",
                "2",
            ]);
        }
        Sort::Droid => {
            // Read-only, in an empty folder.
            add(&["exec", "-o", "json", "--disable-builtin-skills"]);
        }
        Sort::Amp => {
            write("settings.json", br#"{"amp.tools.disable":["*"],"amp.mcpPermissions":[{"matches":{"command":"*"},"action":"reject"},{"matches":{"url":"*"},"action":"reject"}]}"#)?;
            add(&["-x", "--settings-file", "settings.json"]);
        }
    }
    if let Some(model) = model {
        match program.sort {
            Sort::Vibe
            | Sort::Claude
            | Sort::Copilot
            | Sort::OpenCode
            | Sort::Codex
            | Sort::Grok
            | Sort::Cursor
            | Sort::Qwen
            | Sort::Goose
            | Sort::Droid => add(&["--model", model]),
            Sort::Amp => {}
        }
    }
    for photo in photos.iter().filter_map(|file| file.to_str()) {
        match program.sort {
            Sort::Codex => add(&["-i", photo]),
            Sort::OpenCode => add(&["--file", photo]),
            Sort::Copilot => add(&[&format!("--attachment={photo}")]),
            Sort::Grok => add(&["--image", photo]),
            _ => {}
        }
    }
    if program.sort == Sort::Codex {
        // Reads the prompt from stdin; `-i` would take it for a photo without the dashes.
        add(&["--", "-"]);
    }
    command.args(args);
    Ok(input)
}

async fn talk(
    sort: Sort,
    running: &mut Running,
    input: Vec<u8>,
    deltas: Option<&Deltas>,
) -> Result<String> {
    let broken = || AiError::from(Kind::Generic);
    let mut stdin = running.child.stdin.take().ok_or_else(broken)?;
    let out = running.child.stdout.take().ok_or_else(broken)?;
    let mut errors = running
        .child
        .stderr
        .take()
        .ok_or_else(broken)?
        .take(1 << 16);

    let write = async move {
        let _ = stdin.write_all(&input).await;
        let _ = stdin.shutdown().await;
    };
    let read_errors = async {
        let mut text = Vec::new();
        let _ = errors.read_to_end(&mut text).await;
        String::from_utf8_lossy(&text).into_owned()
    };
    let read = async {
        let mut answer = Answer::default();
        let mut out = BufReader::new(out);
        let mut line = Vec::new();
        while out
            .read_until(b'\n', &mut line)
            .await
            .is_ok_and(|size| size > 0)
        {
            let text = answer.line(sort, &String::from_utf8_lossy(&line));
            if let (Some(text), Some(deltas)) = (text, deltas) {
                let _ = deltas.send(text);
            }
            line.clear();
        }
        answer
    };
    let ((), problems, answer) = tokio::join!(write, read_errors, read);
    let went_well = running
        .child
        .wait()
        .await
        .is_ok_and(|status| status.success());

    let text = answer.text();
    if let Some(error) = answer.error {
        return Err(classify_program(&error));
    }
    if !went_well {
        return Err(classify_program(&format!("{problems}\n{text}")));
    }
    if text.trim().is_empty() {
        Err(Kind::Unreadable.into())
    } else {
        Ok(text)
    }
}

/// What a program prints, put together.
#[derive(Default)]
struct Answer {
    /// Pieces as they came.
    streamed: String,
    /// The answer as the program sums it up.
    full: Option<String>,
    error: Option<String>,
}

impl Answer {
    fn text(&self) -> String {
        self.full
            .clone()
            .filter(|text| !text.trim().is_empty())
            .unwrap_or_else(|| self.streamed.clone())
    }

    fn add(&mut self, text: &str) -> Option<String> {
        self.streamed.push_str(text);
        Some(text.to_owned())
    }

    /// Reads one line and returns the new text in it.
    fn line(&mut self, sort: Sort, line: &str) -> Option<String> {
        if matches!(
            sort,
            Sort::Copilot | Sort::Cursor | Sort::Goose | Sort::Vibe | Sort::Amp
        ) {
            return self.add(line);
        }
        let event: Value = serde_json::from_str(line.trim()).ok()?;
        let text = |value: &Value| {
            value
                .as_str()
                .filter(|text| !text.is_empty())
                .map(str::to_owned)
        };
        match event["type"].as_str()? {
            // Claude Code and Qwen Code
            "stream_event" => {
                let delta = &event["event"]["delta"];
                (delta["type"] == "text_delta")
                    .then(|| text(&delta["text"]))
                    .flatten()
                    .and_then(|text| self.add(&text))
            }
            "assistant" => {
                let parts = event["message"]["content"].as_array()?;
                let all: String = parts
                    .iter()
                    .filter(|part| part["type"] == "text")
                    .filter_map(|part| part["text"].as_str())
                    .collect();
                // Already streamed, unless this version doesn't.
                if self.streamed.is_empty() && !all.is_empty() {
                    self.add(&all)
                } else {
                    None
                }
            }
            "result" => {
                let result = text(&event["result"]);
                if event["is_error"] == true {
                    self.error = Some(
                        result
                            .or_else(|| text(&event["error"]["message"]))
                            .unwrap_or_else(|| event["subtype"].to_string()),
                    );
                } else {
                    self.full = result;
                }
                None
            }
            // Codex
            "item.completed" if event["item"]["type"] == "agent_message" => {
                let new = text(&event["item"]["text"])?;
                self.full = Some(new.clone());
                self.add(&new)
            }
            "error" | "turn.failed" => {
                let found = [
                    &event["message"],
                    &event["error"]["message"],
                    &event["error"]["data"]["message"],
                    &event["error"],
                ]
                .into_iter()
                .find_map(text);
                // The first one says most.
                self.error
                    .get_or_insert_with(|| found.unwrap_or_else(|| event.to_string()));
                None
            }
            // OpenCode and Grok
            "text" => {
                let new = text(&event["part"]["text"])
                    .or_else(|| text(&event["data"]))
                    .or_else(|| text(&event["text"]))?;
                self.add(&new)
            }
            _ => None,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn read(sort: Sort, lines: &[&str]) -> (Answer, String) {
        let mut answer = Answer::default();
        let streamed = lines
            .iter()
            .filter_map(|line| answer.line(sort, line))
            .collect();
        (answer, streamed)
    }

    #[test]
    fn output_of_the_programs() {
        let (answer, streamed) = read(
            Sort::Claude,
            &[
                r#"{"type":"system","subtype":"init"}"#,
                r#"{"type":"stream_event","event":{"type":"content_block_delta","delta":{"type":"text_delta","text":"Hel"}}}"#,
                r#"{"type":"stream_event","event":{"type":"content_block_delta","delta":{"type":"text_delta","text":"lo"}}}"#,
                r#"{"type":"assistant","message":{"content":[{"type":"text","text":"Hello"}]}}"#,
                r#"{"type":"result","is_error":false,"result":"Hello"}"#,
            ],
        );
        assert_eq!(
            (answer.text().as_str(), streamed.as_str()),
            ("Hello", "Hello")
        );

        let (answer, _) = read(
            Sort::Codex,
            &[
                r#"{"type":"error","message":"You’ve hit your usage limit. Visit https://chatgpt.com/settings/usage to purchase more credits or try again at Dec 27th, 2026 10:00 AM."}"#,
                r#"{"type":"turn.failed","error":{"message":"other"}}"#,
            ],
        );
        let error = classify_program(&answer.error.unwrap());
        assert_eq!(
            (error.kind, error.until.as_deref()),
            (Kind::Quota, Some("Dec 27th, 2026 10:00 AM"))
        );

        assert_eq!(
            read(
                Sort::OpenCode,
                &[r#"{"type":"text","part":{"type":"text","text":"Hi"}}"#]
            )
            .0
            .text(),
            "Hi"
        );
        assert_eq!(
            read(
                Sort::Grok,
                &[
                    r#"{"type":"text","data":"H"}"#,
                    r#"{"type":"text","data":"i"}"#,
                    r#"{"type":"end"}"#
                ]
            )
            .0
            .text(),
            "Hi"
        );
        assert_eq!(
            read(
                Sort::Droid,
                &[r#"{"type":"result","is_error":false,"result":"Hi"}"#]
            )
            .0
            .text(),
            "Hi"
        );
    }

    #[test]
    fn versions_and_names() {
        assert_eq!(
            version_in("2.1.358 (Claude Code)").as_deref(),
            Some("2.1.358")
        );
        assert_eq!(version_in("codex-cli 0.180.0").as_deref(), Some("0.180.0"));
        assert_eq!(version_in("v2.6.7").as_deref(), Some("2.6.7"));
        assert!(is_model_name("opencode-go/deepseek-v4.1-flash"));
        for bad in ["", "-x", "a b", "a\"b", "a&b", "a%PATH%"] {
            assert!(!is_model_name(bad), "{bad}");
        }
    }
}
