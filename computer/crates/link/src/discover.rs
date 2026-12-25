//! Finds phones: on the local network, where Fud AI announces itself (Bonjour, also called mDNS),
//! and in the person's Tailscale network.
use std::{
    collections::{BTreeSet, HashMap},
    ffi::OsString,
    io,
    net::{IpAddr, Ipv4Addr, SocketAddr, SocketAddrV4, UdpSocket},
    path::PathBuf,
    process::Stdio,
    sync::atomic::{AtomicBool, Ordering},
    time::Duration,
};

use fud_types::{Value, json};
use socket2::{Domain, Protocol, Socket, Type};
use tokio::{
    sync::mpsc,
    time::{Instant, sleep_until, timeout},
};

use crate::secure::LinkError;

/// The port Fud AI listens on, unless something else on the phone has it.
pub const DEFAULT_PORT: u16 = 47820;

const GROUP: Ipv4Addr = Ipv4Addr::new(224, 0, 0, 251);
const PORT: u16 = 5353;
const SERVICE: &str = "_fudai._tcp.local";
const A: u16 = 1;
const PTR: u16 = 12;
const SRV: u16 = 33;
const PATIENCE: Duration = Duration::from_secs(4);
const ASK_EVERY: Duration = Duration::from_millis(700);

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct Place {
    pub host: String,
    pub port: u16,
}

impl std::fmt::Display for Place {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        if self.port == DEFAULT_PORT {
            f.write_str(&self.host)
        } else {
            write!(f, "{}:{}", self.host, self.port)
        }
    }
}

impl Place {
    /// "192.168.1.20" or "192.168.1.20:47820".
    pub fn parse(text: &str) -> Result<Self, LinkError> {
        let text = text.trim();
        let (host, port) = match text.split_once(':') {
            Some((host, port))
                if port.len() <= 5 && port.bytes().all(|byte| byte.is_ascii_digit()) =>
            {
                (host, port.parse().unwrap_or(0))
            }
            Some(_) => ("", 0),
            None => (text, DEFAULT_PORT),
        };
        let is_host = !host.is_empty()
            && host
                .bytes()
                .all(|byte| byte.is_ascii_alphanumeric() || b".-".contains(&byte));
        if is_host && port > 0 {
            Ok(Self {
                host: host.into(),
                port,
            })
        } else {
            Err(LinkError::new("bad_address"))
        }
    }

    /// From `phones.json`.
    pub fn from_json(value: &Value) -> Option<Self> {
        let port = value["port"]
            .as_u64()
            .and_then(|port| u16::try_from(port).ok())?;
        Some(Self {
            host: value["host"].as_str()?.into(),
            port,
        })
    }

    pub fn to_json(&self) -> Value {
        json!({ "host": self.host, "port": self.port })
    }
}

pub fn encode_query(name: &str, kind: u16) -> Vec<u8> {
    let mut query = vec![0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0];
    for label in name.split('.') {
        // A label has at most 63 bytes; names that came in over the network were read that way.
        let label = &label.as_bytes()[..label.len().min(63)];
        query.push(label.len() as u8);
        query.extend(label);
    }
    query.push(0);
    query.extend(kind.to_be_bytes());
    query.extend([0, 1]);
    query
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub enum Answer {
    Ptr {
        name: String,
        ttl: u32,
        target: String,
    },
    Srv {
        name: String,
        port: u16,
        target: String,
    },
    A {
        name: String,
        address: Ipv4Addr,
    },
}

fn u16_at(packet: &[u8], at: usize) -> Option<u16> {
    Some(u16::from_be_bytes([*packet.get(at)?, *packet.get(at + 1)?]))
}

/// The name in lower case, and where it ends.
fn read_name(packet: &[u8], mut offset: usize) -> Option<(String, usize)> {
    let mut labels = Vec::new();
    let mut end = None;
    for _ in 0..64 {
        let length = *packet.get(offset)? as usize;
        if length == 0 {
            return Some((labels.join(".").to_lowercase(), end.unwrap_or(offset + 1)));
        }
        if length & 0xc0 == 0xc0 {
            end = end.or(Some(offset + 2));
            offset = (u16_at(packet, offset)? & 0x3fff) as usize;
            continue;
        }
        labels.push(
            String::from_utf8_lossy(packet.get(offset + 1..offset + 1 + length)?).into_owned(),
        );
        offset += 1 + length;
    }
    None
}

/// PTR, SRV and A records in a packet. Anything unreadable gives an empty list.
pub fn read_answers(packet: &[u8]) -> Vec<Answer> {
    let read = || -> Option<Vec<Answer>> {
        let mut answers = Vec::new();
        let mut offset = 12;
        for _ in 0..u16_at(packet, 4)? {
            offset = read_name(packet, offset)?.1 + 4;
        }
        let count = [6, 8, 10]
            .into_iter()
            .map(|at| u16_at(packet, at).map(u32::from))
            .sum::<Option<u32>>()?;
        for _ in 0..count {
            let (name, end) = read_name(packet, offset)?;
            let ttl =
                u32::from(u16_at(packet, end + 4)?) << 16 | u32::from(u16_at(packet, end + 6)?);
            let length = u16_at(packet, end + 8)? as usize;
            let data = end + 10;
            let bytes = packet.get(data..data + length)?;
            match u16_at(packet, end)? {
                PTR => answers.push(Answer::Ptr {
                    name,
                    ttl,
                    target: read_name(packet, data)?.0,
                }),
                SRV => {
                    let (port, target) =
                        (u16_at(packet, data + 4)?, read_name(packet, data + 6)?.0);
                    answers.push(Answer::Srv { name, port, target });
                }
                A => {
                    if let [a, b, c, d] = *bytes {
                        answers.push(Answer::A {
                            name,
                            address: Ipv4Addr::new(a, b, c, d),
                        });
                    }
                }
                _ => {}
            }
            offset = data + length;
        }
        Some(answers)
    };
    read().unwrap_or_default()
}

fn local_addresses() -> Vec<Ipv4Addr> {
    let interfaces = if_addrs::get_if_addrs().unwrap_or_default();
    let mut addresses: Vec<_> = interfaces
        .iter()
        .filter(|interface| !interface.is_loopback())
        .filter_map(|interface| match interface.ip() {
            IpAddr::V4(address) => Some(address),
            IpAddr::V6(_) => None,
        })
        .collect();
    addresses.sort_unstable();
    addresses.dedup();
    addresses
}

/// True when macOS keeps this program off the local network. It does that until the person allows
/// the app the program runs in, and then every packet fails at once.
pub fn is_blocked() -> bool {
    const NO_ROUTE: i32 = 65;
    if !cfg!(target_os = "macos") || !looks_around() {
        return false;
    }
    let sent = UdpSocket::bind((Ipv4Addr::UNSPECIFIED, 0))
        .and_then(|socket| socket.send_to(&encode_query(SERVICE, PTR), (GROUP, PORT)));
    sent.is_err_and(|error| error.raw_os_error() == Some(NO_ROUTE)) && !local_addresses().is_empty()
}

static STAYS_HOME: AtomicBool = AtomicBool::new(false);

/// For tests, which must not touch the network they run in.
pub fn never_look_around() {
    STAYS_HOME.store(true, Ordering::Relaxed);
}

fn looks_around() -> bool {
    !STAYS_HOME.load(Ordering::Relaxed) && std::env::var_os("FUD_AI_NO_DISCOVERY").is_none()
}

fn listen_on(address: Ipv4Addr) -> io::Result<tokio::net::UdpSocket> {
    let socket = Socket::new(Domain::IPV4, Type::DGRAM, Some(Protocol::UDP))?;
    socket.set_reuse_address(true)?;
    #[cfg(unix)]
    socket.set_reuse_port(true)?;
    socket.bind(&SocketAddr::from((Ipv4Addr::UNSPECIFIED, PORT)).into())?;
    socket.join_multicast_v4(&GROUP, &address)?;
    socket.set_multicast_if_v4(&address)?;
    socket.set_nonblocking(true)?;
    tokio::net::UdpSocket::from_std(socket.into())
}

#[derive(Default)]
struct Heard {
    names: BTreeSet<String>,
    services: HashMap<String, (u16, String)>,
    hosts: HashMap<String, BTreeSet<Ipv4Addr>>,
}

impl Heard {
    fn take(&mut self, answer: Answer) {
        match answer {
            Answer::Ptr { name, ttl, target } if name == SERVICE => {
                if ttl == 0 {
                    self.names.remove(&target)
                } else {
                    self.names.insert(target)
                };
            }
            Answer::Ptr { .. } => {}
            Answer::Srv { name, port, target } => {
                self.services.insert(name, (port, target));
            }
            Answer::A { name, address } => {
                self.hosts.entry(name).or_default().insert(address);
            }
        }
    }

    fn phones(&self) -> Vec<Place> {
        let services = self.names.iter().filter_map(|name| self.services.get(name));
        let places = services.flat_map(|(port, target)| {
            let hosts = self.hosts.get(target).into_iter().flatten();
            hosts.map(|host| Place {
                host: host.to_string(),
                port: *port,
            })
        });
        places.collect()
    }

    fn questions(&self) -> Vec<Vec<u8>> {
        let mut questions = vec![encode_query(SERVICE, PTR)];
        for name in &self.names {
            match self.services.get(name) {
                None => questions.push(encode_query(name, SRV)),
                Some((_, target)) if !self.hosts.contains_key(target) => {
                    questions.push(encode_query(target, A))
                }
                Some(_) => {}
            }
        }
        questions
    }
}

/// Phones on this network, or none after four seconds.
async fn find_phones() -> Vec<Place> {
    let sockets: Vec<_> = local_addresses()
        .into_iter()
        .filter_map(|address| listen_on(address).ok())
        .collect();
    if sockets.is_empty() {
        return Vec::new();
    }
    let sockets: Vec<_> = sockets.into_iter().map(std::sync::Arc::new).collect();
    let (queue, mut packets) = mpsc::channel::<Vec<Answer>>(64);
    let mut listeners = tokio::task::JoinSet::new();
    for socket in &sockets {
        let (socket, queue) = (socket.clone(), queue.clone());
        listeners.spawn(async move {
            let mut packet = vec![0; 9000];
            while let Ok(length) = socket.recv(&mut packet).await {
                if queue.send(read_answers(&packet[..length])).await.is_err() {
                    return;
                }
            }
        });
    }
    let mut heard = Heard::default();
    let mut end = Instant::now() + PATIENCE;
    let mut has_settled = false;
    let mut ask = tokio::time::interval(ASK_EVERY);
    loop {
        tokio::select! {
            () = sleep_until(end) => return heard.phones(),
            _ = ask.tick() => {
                for question in heard.questions() {
                    for socket in &sockets {
                        let _ = socket.send_to(&question, SocketAddrV4::new(GROUP, PORT)).await;
                    }
                }
            }
            Some(answers) = packets.recv() => {
                answers.into_iter().for_each(|answer| heard.take(answer));
                // A short wait after the first answer, so a second phone is found too.
                if !has_settled && !heard.phones().is_empty() {
                    has_settled = true;
                    end = end.min(Instant::now() + Duration::from_millis(500));
                }
            }
        }
    }
}

/// Tailscale gives every device an address from 100.64.0.0/10.
pub fn is_tailscale(host: &str) -> bool {
    matches!(
        host.parse::<Ipv4Addr>().map(|address| address.octets()),
        Ok([100, 64..=127, _, _])
    )
}

fn tailscale_programs() -> Vec<OsString> {
    if let Some(program) =
        std::env::var_os("FUD_AI_TAILSCALE").filter(|program| !program.is_empty())
    {
        return vec![program];
    }
    if cfg!(windows) {
        // Windows would also run a program of that name from the current folder, so only its full path is used.
        let folder = std::env::var_os("ProgramFiles").unwrap_or_else(|| "C:\\Program Files".into());
        return vec![
            PathBuf::from(folder)
                .join("Tailscale")
                .join("tailscale.exe")
                .into(),
        ];
    }
    [
        "tailscale",
        "/Applications/Tailscale.app/Contents/MacOS/Tailscale",
        "/opt/homebrew/bin/tailscale",
        "/usr/local/bin/tailscale",
    ]
    .map(OsString::from)
    .to_vec()
}

/// Phones that are on in the person's Tailscale network, when this computer is in one.
async fn find_tailscale_phones() -> Vec<Place> {
    for program in tailscale_programs() {
        let mut command = tokio::process::Command::new(program);
        command
            .args(["status", "--json"])
            .env("TAILSCALE_BE_CLI", "1");
        command
            .stdin(Stdio::null())
            .stderr(Stdio::null())
            .kill_on_drop(true);
        #[cfg(windows)]
        command.creation_flags(0x0800_0000); // No console window.
        if let Ok(Ok(output)) = timeout(Duration::from_secs(3), command.output()).await
            && output.status.success()
            && !output.stdout.is_empty()
        {
            return read_tailscale(&output.stdout);
        }
    }
    Vec::new()
}

pub fn read_tailscale(status: &[u8]) -> Vec<Place> {
    let status: Value = serde_json::from_slice(status).unwrap_or_default();
    let peers = status["Peer"]
        .as_object()
        .into_iter()
        .flat_map(|peers| peers.values());
    let phones = peers.filter(|peer| {
        let system = peer["OS"].as_str().unwrap_or_default().to_lowercase();
        peer["Online"] == true && ["ios", "android"].contains(&system.as_str())
    });
    let addresses = phones.filter_map(|peer| {
        let addresses = peer["TailscaleIPs"].as_array()?;
        addresses
            .iter()
            .filter_map(Value::as_str)
            .find(|address| is_tailscale(address))
    });
    addresses
        .map(|host| Place {
            host: host.into(),
            port: DEFAULT_PORT,
        })
        .collect()
}

/// Phones on this network first, then those in the person's Tailscale network.
pub async fn find_everywhere() -> Vec<Place> {
    if !looks_around() {
        return Vec::new();
    }
    let (mut near, far) = tokio::join!(find_phones(), find_tailscale_phones());
    near.extend(far);
    near
}
