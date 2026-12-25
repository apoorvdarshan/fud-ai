//! The encrypted connection to the phone. `shared/computer-link/README.md` describes it.
use std::{
    fmt,
    sync::{
        Arc, Mutex,
        atomic::{AtomicBool, Ordering},
    },
    time::Duration,
};

use aes_gcm::{
    Aes256Gcm, KeyInit,
    aead::{Aead, Nonce},
};
use base64::{Engine, engine::general_purpose::STANDARD};
use fud_types::{Value, json};
use hkdf::Hkdf;
use p256::{PublicKey, SecretKey, elliptic_curve::sec1::ToSec1Point};
use sha2::{Digest, Sha256};
use subtle::ConstantTimeEq;
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{
        TcpStream,
        tcp::{OwnedReadHalf, OwnedWriteHalf},
    },
    sync::{mpsc, watch},
    time::timeout,
};

pub const VERSION: u64 = 1;
const MAX_PLAIN: usize = 4096;
const MAX_SEALED: usize = 1024 * 1024;
const HANDSHAKE: Duration = Duration::from_secs(4);
const WRITING: Duration = Duration::from_secs(10);

/// Something that went wrong with the phone. `code` is one of the reasons in `reasons.rs`, or
/// whatever the phone sent.
#[derive(Clone, Debug, PartialEq)]
pub struct LinkError {
    pub code: String,
    pub message: String,
    /// The phone may have done what was asked before the answer got lost.
    pub sent: bool,
}

impl LinkError {
    pub fn new(code: &str) -> Self {
        Self::because(code, code)
    }
    pub fn because(code: &str, message: impl fmt::Display) -> Self {
        Self {
            code: code.into(),
            message: message.to_string(),
            sent: false,
        }
    }
}

impl fmt::Display for LinkError {
    fn fmt(&self, out: &mut fmt::Formatter<'_>) -> fmt::Result {
        out.write_str(&self.message)
    }
}

impl std::error::Error for LinkError {}

pub type Result<T> = std::result::Result<T, LinkError>;

fn bad() -> LinkError {
    LinkError::new("bad_message")
}

pub fn sha256(parts: &[&[u8]]) -> [u8; 32] {
    let mut hash = Sha256::new();
    for part in parts {
        hash.update(part);
    }
    hash.finalize().into()
}

pub fn random() -> Result<[u8; 32]> {
    let mut bytes = [0; 32];
    getrandom::fill(&mut bytes).map_err(|error| LinkError::because("no_randomness", error))?;
    Ok(bytes)
}

/// A P-256 key pair made for one connection.
pub struct Key(SecretKey);

impl Key {
    pub fn new() -> Result<Self> {
        loop {
            // Practically always the first one: almost every 32 bytes are a key.
            if let Ok(key) = Self::from_private(&random()?) {
                return Ok(key);
            }
        }
    }

    pub fn from_private(bytes: &[u8]) -> Result<Self> {
        SecretKey::from_slice(bytes).map(Self).map_err(|_| bad())
    }

    /// 65 bytes, uncompressed.
    pub fn public(&self) -> Vec<u8> {
        self.0.public_key().to_sec1_point(false).as_bytes().to_vec()
    }

    pub fn shared_with(&self, public: &[u8]) -> Result<Vec<u8>> {
        let public = PublicKey::from_sec1_bytes(public).map_err(|_| bad())?;
        Ok(self.0.diffie_hellman(&public).raw_secret_bytes().to_vec())
    }
}

pub fn commitment(phone_key: &[u8], computer_key: &[u8], phone_nonce: &[u8]) -> [u8; 32] {
    sha256(&[b"fudai commit", phone_key, computer_key, phone_nonce])
}

/// The six digits both sides show.
pub fn pairing_code(
    computer_key: &[u8],
    phone_key: &[u8],
    computer_nonce: &[u8],
    phone_nonce: &[u8],
) -> String {
    let [a, b, c, d, ..] = sha256(&[
        b"fudai code",
        computer_key,
        phone_key,
        computer_nonce,
        phone_nonce,
    ]);
    format!("{:06}", u32::from_be_bytes([a, b, c, d]) % 1_000_000)
}

/// The two directions' keys: computer → phone, phone → computer.
pub fn direction_keys(input: &[u8], transcript: &[u8], info: &str) -> Result<([u8; 32], [u8; 32])> {
    let mut bytes = [0; 64];
    Hkdf::<Sha256>::new(Some(transcript), input)
        .expand(info.as_bytes(), &mut bytes)
        .map_err(|_| bad())?;
    let (mut to_phone, mut to_computer) = ([0; 32], [0; 32]);
    to_phone.copy_from_slice(&bytes[..32]);
    to_computer.copy_from_slice(&bytes[32..]);
    Ok((to_phone, to_computer))
}

fn nonce_for(counter: u64) -> Nonce<Aes256Gcm> {
    let mut nonce = [0; 12];
    nonce[4..].copy_from_slice(&counter.to_be_bytes());
    nonce.into()
}

pub fn seal(key: &[u8; 32], counter: u64, plain: &[u8]) -> Result<Vec<u8>> {
    Aes256Gcm::new(key.into())
        .encrypt(&nonce_for(counter), plain)
        .map_err(|_| bad())
}

pub fn open(key: &[u8; 32], counter: u64, sealed: &[u8]) -> Result<Vec<u8>> {
    Aes256Gcm::new(key.into())
        .decrypt(&nonce_for(counter), sealed)
        .map_err(|_| bad())
}

pub fn b64(bytes: &[u8]) -> String {
    STANDARD.encode(bytes)
}

pub fn bytes(value: &Value, length: usize) -> Result<Vec<u8>> {
    let bytes = value
        .as_str()
        .and_then(|text| STANDARD.decode(text).ok())
        .unwrap_or_default();
    if bytes.len() == length {
        Ok(bytes)
    } else {
        Err(bad())
    }
}

struct Direction {
    key: [u8; 32],
    counter: u64,
}

impl Direction {
    fn seal(&mut self, plain: &[u8]) -> Result<Vec<u8>> {
        self.counter += 1;
        seal(&self.key, self.counter - 1, plain)
    }

    fn open(&mut self, sealed: &[u8]) -> Result<Vec<u8>> {
        self.counter += 1;
        open(&self.key, self.counter - 1, sealed)
    }
}

/// Whole messages over a socket, plain at first and encrypted once `secure` is called.
pub struct Wire {
    write: OwnedWriteHalf,
    incoming: mpsc::Receiver<Vec<u8>>,
    transcript: Vec<u8>,
    sending: Option<Direction>,
    receiving: Option<Direction>,
    is_secure: Arc<AtomicBool>,
    failure: Arc<Mutex<Option<LinkError>>>,
    closed: watch::Receiver<bool>,
    reader: tokio::task::JoinHandle<()>,
}

impl Wire {
    pub fn new(socket: TcpStream) -> Self {
        let _ = socket.set_nodelay(true);
        let (read, write) = socket.into_split();
        let (queue, incoming) = mpsc::channel(16);
        let (closing, closed) = watch::channel(false);
        let is_secure = Arc::new(AtomicBool::new(false));
        let failure = Arc::new(Mutex::new(None));
        let reader = tokio::spawn({
            let (is_secure, failure) = (is_secure.clone(), failure.clone());
            async move {
                let error = read_messages(read, &queue, &is_secure).await;
                *failure.lock().unwrap() = Some(error);
                drop(queue);
                closing.send_replace(true);
            }
        });
        Self {
            write,
            incoming,
            transcript: Vec::new(),
            sending: None,
            receiving: None,
            is_secure,
            failure,
            closed,
            reader,
        }
    }

    pub fn is_open(&self) -> bool {
        !*self.closed.borrow()
    }

    /// Turns true when the other side closes the connection.
    pub fn closed(&self) -> watch::Receiver<bool> {
        self.closed.clone()
    }

    /// Everything from here on is encrypted.
    pub fn secure(&mut self, send_key: [u8; 32], receive_key: [u8; 32]) {
        self.sending = Some(Direction {
            key: send_key,
            counter: 0,
        });
        self.receiving = Some(Direction {
            key: receive_key,
            counter: 0,
        });
        self.is_secure.store(true, Ordering::SeqCst);
    }

    /// SHA-256 of the plain messages so far, in the order they crossed the wire.
    pub fn transcript(&self) -> [u8; 32] {
        sha256(&[&self.transcript])
    }

    pub async fn send(&mut self, message: &Value) -> Result<()> {
        let mut body = message.to_string().into_bytes();
        match &mut self.sending {
            Some(direction) => body = direction.seal(&body)?,
            None => self.transcript.extend(&body),
        }
        let mut framed = (body.len() as u32).to_be_bytes().to_vec();
        framed.extend(body);
        match timeout(WRITING, self.write.write_all(&framed)).await {
            Ok(Ok(())) => Ok(()),
            Ok(Err(error)) => Err(LinkError::because("disconnected", error)),
            Err(_) => Err(LinkError::new("timeout")),
        }
    }

    pub async fn receive(&mut self, patience: Duration) -> Result<Value> {
        let body = match timeout(patience, self.incoming.recv()).await {
            Err(_) => return Err(LinkError::new("timeout")),
            Ok(None) => {
                let failure = self.failure.lock().unwrap().clone();
                return Err(failure.unwrap_or_else(|| LinkError::new("disconnected")));
            }
            Ok(Some(body)) => body,
        };
        let plain = match &mut self.receiving {
            Some(direction) => direction.open(&body)?,
            None => {
                self.transcript.extend(&body);
                body
            }
        };
        serde_json::from_slice(&plain).map_err(|_| bad())
    }
}

impl Drop for Wire {
    fn drop(&mut self) {
        self.reader.abort();
    }
}

async fn read_messages(
    mut read: OwnedReadHalf,
    queue: &mpsc::Sender<Vec<u8>>,
    is_secure: &AtomicBool,
) -> LinkError {
    let lost = |error| LinkError::because("disconnected", error);
    loop {
        let mut length = [0; 4];
        if let Err(error) = read.read_exact(&mut length).await {
            return lost(error);
        }
        let length = u32::from_be_bytes(length) as usize;
        if length
            > if is_secure.load(Ordering::SeqCst) {
                MAX_SEALED
            } else {
                MAX_PLAIN
            }
        {
            return bad();
        }
        let mut body = vec![0; length];
        if let Err(error) = read.read_exact(&mut body).await {
            return lost(error);
        }
        if queue.send(body).await.is_err() {
            return LinkError::new("disconnected");
        }
    }
}

/// What the phone said as an error, which is text in everything it sends.
pub fn text_of(value: &Value) -> String {
    value
        .as_str()
        .map_or_else(|| value.to_string(), String::from)
}

fn check_reply(reply: &Value) -> Result<()> {
    if !reply["error"].is_null() {
        return Err(LinkError::new(&text_of(&reply["error"])));
    }
    if reply["v"] != VERSION {
        Err(LinkError::new("version"))
    } else {
        Ok(())
    }
}

/// A phone that is asking its person whether this computer may connect.
pub struct Pairing {
    pub code: String,
    wire: Wire,
}

/// Asks the phone to approve this computer.
pub async fn start_pairing(mut wire: Wire, name: &str) -> Result<Pairing> {
    let key = Key::new()?;
    let computer_key = key.public();
    wire.send(&json!({ "v": VERSION, "mode": "pair", "key": b64(&computer_key), "name": name }))
        .await?;
    let reply = wire.receive(HANDSHAKE).await?;
    check_reply(&reply)?;
    let phone_key = bytes(&reply["key"], 65)?;
    let commit = bytes(&reply["commit"], 32)?;
    let computer_nonce = random()?;
    wire.send(&json!({ "nonce": b64(&computer_nonce) })).await?;
    let phone_nonce = bytes(&wire.receive(HANDSHAKE).await?["nonce"], 32)?;
    if !bool::from(commit.ct_eq(&commitment(&phone_key, &computer_key, &phone_nonce))) {
        return Err(bad());
    }
    let (to_phone, to_computer) = direction_keys(
        &key.shared_with(&phone_key)?,
        &wire.transcript(),
        "fudai pair",
    )?;
    wire.secure(to_phone, to_computer);
    Ok(Pairing {
        code: pairing_code(&computer_key, &phone_key, &computer_nonce, &phone_nonce),
        wire,
    })
}

impl Pairing {
    /// Waits for the person's tap. Gives `{ id, secret, phone }`.
    pub async fn answer(mut self, patience: Duration) -> Result<Value> {
        let reply = self.wire.receive(patience).await?;
        let paired = &reply["paired"];
        if !paired.is_object() {
            let error = &reply["error"];
            return Err(LinkError::new(&if error.is_null() {
                "declined".into()
            } else {
                text_of(error)
            }));
        }
        let name = if paired["phone"].is_null() {
            "Phone".into()
        } else {
            text_of(&paired["phone"])
        };
        Ok(
            json!({ "id": text_of(&paired["id"]), "secret": b64(&bytes(&paired["secret"], 32)?), "phone": name }),
        )
    }
}

/// Opens an encrypted connection to a phone that approved this computer.
pub async fn start_session(wire: &mut Wire, id: &str, secret: &Value) -> Result<()> {
    let key = Key::new()?;
    let hello = json!({ "v": VERSION, "mode": "session", "id": id, "key": b64(&key.public()), "nonce": b64(&random()?) });
    wire.send(&hello).await?;
    let reply = wire.receive(HANDSHAKE).await?;
    check_reply(&reply)?;
    let mut input = key.shared_with(&bytes(&reply["key"], 65)?)?;
    input.extend(bytes(secret, 32)?);
    let (to_phone, to_computer) = direction_keys(&input, &wire.transcript(), "fudai session")?;
    wire.secure(to_phone, to_computer);
    Ok(())
}
