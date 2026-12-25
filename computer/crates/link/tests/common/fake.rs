//! A stand-in for the phone. The apps have the real one. Only on this computer.
use std::{
    collections::{HashMap, HashSet},
    sync::{Arc, Mutex},
    time::Duration,
};

use fud_link::secure::{
    Key, Result, Wire, b64, bytes, commitment, direction_keys, pairing_code, random,
};
use fud_types::{Value, json};
use tokio::{net::TcpListener, sync::watch, task::JoinSet};

type OnCall = Arc<dyn Fn(&Value) -> Value + Send + Sync>;

pub struct State {
    pub name: String,
    pub is_pairing: bool,
    pub approves: bool,
    pub later: bool,
    pub tailscale: Option<String>,
    pub tools: Value,
    pub computers: HashMap<String, Vec<u8>>,
    pub codes: Vec<String>,
    pub names: Vec<String>,
    /// What was asked, with its key.
    pub calls: Vec<Value>,
    pub saved: HashSet<String>,
    pub open: usize,
    /// Saves the next `log_…` call but closes the connection instead of answering.
    pub loses_answer: bool,
}

pub struct FakePhone {
    pub address: String,
    pub state: Arc<Mutex<State>>,
    on_call: OnCall,
    running: Option<tokio::task::JoinHandle<()>>,
    drop_all: watch::Sender<u32>,
}

impl FakePhone {
    pub async fn start(on_call: impl Fn(&Value) -> Value + Send + Sync + 'static) -> Self {
        let state = State {
            name: "Test phone".into(),
            is_pairing: true,
            approves: true,
            later: false,
            tailscale: None,
            tools: json!([]),
            computers: HashMap::new(),
            codes: Vec::new(),
            names: Vec::new(),
            calls: Vec::new(),
            saved: HashSet::new(),
            open: 0,
            loses_answer: false,
        };
        let mut phone = Self {
            address: "127.0.0.1:0".into(),
            state: Arc::new(Mutex::new(state)),
            on_call: Arc::new(on_call),
            running: None,
            drop_all: watch::channel(0).0,
        };
        phone.unlock().await;
        phone
    }

    pub fn state(&self) -> std::sync::MutexGuard<'_, State> {
        self.state.lock().unwrap()
    }

    /// The names of the actions asked for so far, which are then forgotten.
    pub fn take_calls(&self) -> Vec<Value> {
        std::mem::take(&mut self.state().calls)
    }

    /// Closes every connection.
    pub async fn drop_connections(&self) {
        self.drop_all.send_modify(|count| *count += 1);
        tokio::time::sleep(Duration::from_millis(80)).await;
    }

    pub async fn lock(&mut self) {
        if let Some(running) = self.running.take() {
            running.abort();
            let _ = running.await;
        }
        self.state().open = 0;
        tokio::time::sleep(Duration::from_millis(80)).await;
    }

    pub async fn unlock(&mut self) {
        let listener = TcpListener::bind(&self.address).await.expect("a free port");
        self.address = listener.local_addr().unwrap().to_string();
        let (state, on_call, drop_all) = (
            self.state.clone(),
            self.on_call.clone(),
            self.drop_all.clone(),
        );
        self.running = Some(tokio::spawn(async move {
            let mut connections = JoinSet::new();
            while let Ok((socket, _)) = listener.accept().await {
                let (state, on_call) = (state.clone(), on_call.clone());
                let mut dropped = drop_all.subscribe();
                connections.spawn(async move {
                    let wire = Wire::new(socket);
                    state.lock().unwrap().open += 1;
                    tokio::select! {
                        _ = serve(wire, &state, &on_call) => {}
                        _ = dropped.changed() => {}
                    }
                    let mut state = state.lock().unwrap();
                    state.open = state.open.saturating_sub(1);
                });
            }
        }));
    }
}

impl Drop for FakePhone {
    fn drop(&mut self) {
        if let Some(running) = &self.running {
            running.abort();
        }
    }
}

const SOON: Duration = Duration::from_secs(2);

async fn serve(mut wire: Wire, state: &Mutex<State>, on_call: &OnCall) -> Result<()> {
    let first = wire.receive(SOON).await?;
    let key = Key::new()?;
    let phone_key = key.public();
    if first["mode"] == "pair" {
        if !state.lock().unwrap().is_pairing {
            return refuse(&mut wire, "not_pairing").await;
        }
        let computer_key = bytes(&first["key"], 65)?;
        let nonce = random()?;
        let commit = commitment(&phone_key, &computer_key, &nonce);
        wire.send(&json!({ "v": 1, "key": b64(&phone_key), "commit": b64(&commit) }))
            .await?;
        let computer_nonce = bytes(&wire.receive(SOON).await?["nonce"], 32)?;
        wire.send(&json!({ "nonce": b64(&nonce) })).await?;
        let (from_computer, to_computer) = direction_keys(
            &key.shared_with(&computer_key)?,
            &wire.transcript(),
            "fudai pair",
        )?;
        wire.secure(to_computer, from_computer);
        let (approves, name) = {
            let mut state = state.lock().unwrap();
            state.codes.push(pairing_code(
                &computer_key,
                &phone_key,
                &computer_nonce,
                &nonce,
            ));
            state
                .names
                .push(first["name"].as_str().unwrap_or_default().into());
            (state.approves, state.name.clone())
        };
        if !approves {
            return refuse(&mut wire, "declined").await;
        }
        let secret = random()?;
        let id = format!("computer-{}", state.lock().unwrap().codes.len());
        state
            .lock()
            .unwrap()
            .computers
            .insert(id.clone(), secret.to_vec());
        wire.send(&json!({ "paired": { "id": id, "secret": b64(&secret), "phone": name } }))
            .await?;
        return linger(&mut wire).await;
    }
    let secret = state
        .lock()
        .unwrap()
        .computers
        .get(first["id"].as_str().unwrap_or_default())
        .cloned();
    let Some(secret) = secret else {
        return refuse(&mut wire, "unknown_computer").await;
    };
    wire.send(&json!({ "v": 1, "key": b64(&phone_key), "nonce": b64(&random()?) }))
        .await?;
    let mut input = key.shared_with(&bytes(&first["key"], 65)?)?;
    input.extend(secret);
    let (from_computer, to_computer) = direction_keys(&input, &wire.transcript(), "fudai session")?;
    wire.secure(to_computer, from_computer);
    loop {
        let request = wire.receive(Duration::from_secs(600)).await?;
        let result = match request["method"].as_str() {
            Some("hello") => {
                let state = state.lock().unwrap();
                let mut hello = json!({ "app": "9.3.0", "platform": "test", "phone": state.name, "tools": state.tools, "later": state.later });
                if let Some(address) = &state.tailscale {
                    hello["tailscale"] = address.as_str().into();
                }
                hello
            }
            Some("call") => {
                let params = &request["params"];
                let key = params["key"].as_str().map(String::from);
                let is_saved = key
                    .as_ref()
                    .is_some_and(|key| state.lock().unwrap().saved.contains(key));
                if is_saved {
                    json!({ "ok": true, "already_saved": true })
                } else {
                    state.lock().unwrap().calls.push(params.clone());
                    let result = on_call(params);
                    let mut state = state.lock().unwrap();
                    if let Some(key) = key.filter(|_| result["ok"] == true) {
                        state.saved.insert(key);
                        if std::mem::take(&mut state.loses_answer) {
                            return Ok(());
                        }
                    }
                    result
                }
            }
            _ => json!({}),
        };
        wire.send(&json!({ "id": request["id"], "result": result }))
            .await?;
    }
}

/// The last message has to arrive before the connection goes away.
async fn linger(wire: &mut Wire) -> Result<()> {
    let _ = wire.receive(Duration::from_millis(500)).await;
    Ok(())
}

async fn refuse(wire: &mut Wire, error: &str) -> Result<()> {
    wire.send(&json!({ "error": error })).await?;
    linger(wire).await
}
