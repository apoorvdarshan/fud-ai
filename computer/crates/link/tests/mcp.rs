//! The MCP server, as an AI app sees it, and working together with the JavaScript program.
mod common;

use std::{
    path::Path,
    process::Stdio,
    sync::{Arc, Mutex},
    time::Duration,
};

use common::{
    FakePhone,
    data::{Computer, Data, food},
    stay_home,
};
use fud_link::{Current, mcp, phone::PhoneLink};
use fud_types::{Value, json};
use tokio::io::{
    AsyncBufReadExt, AsyncWriteExt, BufReader, DuplexStream, Lines, ReadHalf, WriteHalf,
};

struct App {
    to: WriteHalf<DuplexStream>,
    from: Lines<BufReader<ReadHalf<DuplexStream>>>,
    count: u64,
    notices: Vec<Value>,
}

fn start(folder: &Path, computer: &Arc<Computer>) -> App {
    stay_home();
    let (ours, theirs) = tokio::io::duplex(1 << 20);
    let (input, output) = tokio::io::split(theirs);
    let (computer, file) = (computer.clone(), folder.join("diary.sqlite3"));
    let opener = Box::new(move |_: &Path| {
        std::fs::write(&file, "")?;
        Ok(computer.clone() as Arc<dyn fud_types::Diary>)
    });
    tokio::spawn(mcp::serve(Current::new(folder, opener), input, output));
    let (from, to) = tokio::io::split(ours);
    App {
        to,
        from: BufReader::new(from).lines(),
        count: 0,
        notices: Vec::new(),
    }
}

impl App {
    async fn line(&mut self) -> Value {
        let line = tokio::time::timeout(Duration::from_secs(30), self.from.next_line())
            .await
            .expect("an answer")
            .unwrap()
            .unwrap();
        serde_json::from_str(&line).unwrap()
    }

    async fn send(&mut self, method: &str, params: Value) -> Value {
        self.count += 1;
        let line = json!({ "jsonrpc": "2.0", "id": self.count, "method": method, "params": params })
            .to_string() + "\n";
        self.to.write_all(line.as_bytes()).await.unwrap();
        loop {
            let message = self.line().await;
            if message["id"] == self.count {
                return message;
            }
            self.notices.push(message);
        }
    }

    /// The text, and whether it is an error.
    async fn call(&mut self, name: &str, args: Value) -> (String, bool) {
        let result = self
            .send("tools/call", json!({ "name": name, "arguments": args }))
            .await["result"]
            .clone();
        let text = result["content"]
            .as_array()
            .unwrap()
            .iter()
            .map(|part| part["text"].as_str().unwrap())
            .collect::<Vec<_>>()
            .join("\n");
        (text, result["isError"] == true)
    }

    async fn tools(&mut self) -> Vec<Value> {
        self.send("tools/list", json!({})).await["result"]["tools"]
            .as_array()
            .unwrap()
            .clone()
    }
}

fn node() -> bool {
    std::process::Command::new("node")
        .arg("--version")
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .status()
        .is_ok_and(|status| status.success())
}

/// The real folder, because Node.js takes `..` as text.
fn server() -> String {
    let folder = Path::new(env!("CARGO_MANIFEST_DIR"))
        .canonicalize()
        .unwrap();
    folder
        .ancestors()
        .nth(3)
        .unwrap()
        .join("plugins/fud-ai/server")
        .to_str()
        .unwrap()
        .trim_start_matches(r"\\?\")
        .replace('\\', "/")
}

#[tokio::test]
async fn without_a_phone_or_diary_both_choices_are_explained() {
    let folder = tempfile::tempdir().unwrap();
    let computer = Computer::new(Data::default());
    let mut app = start(folder.path(), &computer);
    let hello = app
        .send("initialize", json!({ "protocolVersion": "2025-06-18" }))
        .await["result"]
        .clone();
    assert_eq!(
        (&hello["protocolVersion"], &hello["serverInfo"]["name"]),
        (&json!("2025-06-18"), &json!("fud-ai"))
    );
    assert!(
        hello["instructions"]
            .as_str()
            .unwrap()
            .contains("choose_diary")
    );
    assert_eq!(
        app.send("initialize", json!({ "protocolVersion": "1999" }))
            .await["result"]["protocolVersion"],
        "2025-11-25"
    );
    assert_eq!(
        app.send("nonsense", json!({})).await["error"]["code"],
        -32601
    );
    app.to.write_all(b"{oops\n").await.unwrap();
    assert_eq!(app.line().await["error"]["code"], -32700);

    let (text, is_error) = app.call("get_app_state", json!({})).await;
    assert!(is_error);
    for part in [
        "apps.apple.com/app/id6758935726",
        "play.google.com",
        "connect_phone",
        "choose_diary",
        "fud-ai web",
    ] {
        assert!(text.contains(part), "{part}: {text}");
    }
    assert!(
        !folder.path().join("diary.sqlite3").exists(),
        "no second diary is made silently"
    );
}

#[tokio::test]
async fn the_computers_diary_asks_before_deleting() {
    let folder = tempfile::tempdir().unwrap();
    let computer = Computer::new(Data::with(vec![food("Oats", 300, 0)], vec![]));
    let mut app = start(folder.path(), &computer);
    assert!(
        app.call("choose_diary", json!({ "diary": "nonsense" }))
            .await
            .1
    );
    let (text, is_error) = app
        .call("choose_diary", json!({ "diary": "computer" }))
        .await;
    assert!(!is_error, "{text}");
    let tools = app.tools().await;
    assert!(
        app.notices
            .iter()
            .any(|notice| notice["method"] == "notifications/tools/list_changed")
    );
    let find = |name: &str| tools.iter().find(|tool| tool["name"] == name);
    assert!(find("open_screen").is_none());
    for name in [
        "delete_food_entry",
        "delete_entry",
        "update_setting",
        "update_profile",
    ] {
        let tool = find(name).unwrap();
        assert!(
            tool["inputSchema"]["required"]
                .as_array()
                .unwrap()
                .contains(&json!("confirmed")),
            "{name}"
        );
        assert!(
            tool["description"]
                .as_str()
                .unwrap()
                .contains("wait for their yes")
        );
        assert_eq!(tool["annotations"]["destructiveHint"], true);
    }
    assert!(find("log_meal").unwrap()["inputSchema"]["properties"]["confirmed"].is_null());

    let (text, is_error) = app
        .call("delete_food_entry", json!({ "entry_id": "id-1" }))
        .await;
    assert!(is_error && text.contains("Nothing was changed"), "{text}");
    assert!(
        app.call(
            "delete_food_entry",
            json!({ "entry_id": "id-1", "confirmed": "true" })
        )
        .await
        .1
    );
    assert_eq!(computer.data.lock().unwrap().foods.len(), 1);
    assert!(
        !app.call(
            "delete_food_entry",
            json!({ "entry_id": "id-1", "confirmed": true })
        )
        .await
        .1
    );
    assert_eq!(computer.data.lock().unwrap().foods.len(), 0);
    let logged = app.call("log_meal", json!({ "foods": [{ "name": "Rice", "calories": 200, "protein_g": 4, "carbs_g": 40, "fat_g": 1 }] })).await;
    assert!(logged.0.contains("entry_ids") && !logged.1);
}

#[tokio::test]
async fn an_ai_connects_a_phone_and_uses_it() {
    let data = Arc::new(Mutex::new(Data::default()));
    let on_phone = data.clone();
    let mut phone = FakePhone::start(move |call| match call["name"].as_str() {
        Some("delete_entry") => json!({ "ok": false, "error": "cancelled" }),
        Some(name) => on_phone.lock().unwrap().call(name, &call["arguments"]),
        None => Value::Null,
    })
    .await;
    phone.state().later = true;
    phone.state().tools = ["log_water", "log_weight", "get_diary", "update_setting"]
        .map(|name| json!({ "name": name, "description": "Reworded by the phone", "inputSchema": { "type": "object", "properties": { "date": {} } } }))
        .into_iter()
        .collect();
    let folder = tempfile::tempdir().unwrap();
    let mut app = start(folder.path(), &Computer::new(Data::default()));
    let (text, _) = app
        .call("connect_phone", json!({ "address": phone.address }))
        .await;
    let code = phone.state().codes[0].clone();
    assert!(
        text.contains(&format!("{} {}", &code[..3], &code[3..])),
        "{text}"
    );
    assert_eq!(app.call("finish_connecting", json!({})).await, ("Connected to Fud AI on Test phone. The user can leave the Connect to Computer page, but Fud AI has to stay open on screen while you use it.".into(), false));
    let tools = app.tools().await;
    let names: Vec<&str> = tools
        .iter()
        .map(|tool| tool["name"].as_str().unwrap())
        .collect();
    assert_eq!(
        names,
        [
            "connect_phone",
            "finish_connecting",
            "phones",
            "saved_for_later",
            "choose_diary",
            "log_water",
            "log_weight",
            "get_diary",
            "update_setting"
        ]
    );
    assert_eq!(tools[5]["annotations"]["title"], "Log water");
    assert_eq!(
        tools[5]["description"], "Log water.",
        "the phone can't reword what is known"
    );
    assert_eq!(
        (
            &tools[7]["description"],
            &tools[8]["annotations"]["destructiveHint"]
        ),
        (&json!("Reworded by the phone"), &json!(true))
    );
    assert!(
        tools[8]["inputSchema"]["properties"]["confirmed"].is_null(),
        "the phone asks itself"
    );

    assert!(
        !app.call("log_water", json!({ "amount": 1, "unit": "l" }))
            .await
            .1
    );
    assert!(app.call("delete_entry", json!({})).await.1);
    assert_eq!(
        app.call("phones", json!({})).await.0,
        "Using Test phone. Connected phones: Test phone."
    );
    assert!(app.call("phones", json!({ "use": "nobody" })).await.1);

    phone.lock().await;
    let (kept, _) = app
        .call("log_weight", json!({ "value": 900, "unit": "kg" }))
        .await;
    assert!(kept.contains("\"saved_for_later\":true"), "{kept}");
    app.call("log_water", json!({ "amount": 2, "unit": "l" }))
        .await;
    let waiting: Value =
        serde_json::from_str(&app.call("saved_for_later", json!({})).await.0).unwrap();
    assert_eq!(
        (&waiting[0]["tool"], &waiting[0]["phone"]),
        (&json!("log_weight"), &json!("Test phone"))
    );
    app.call("saved_for_later", json!({ "remove": waiting[1]["id"] }))
        .await;
    assert!(
        app.call("get_diary", json!({})).await.1,
        "only logging waits"
    );
    phone.unlock().await;
    let (text, _) = app.call("get_diary", json!({})).await;
    assert!(text.contains("Too heavy."), "{text}");
    assert_eq!(
        app.call("saved_for_later", json!({})).await.0,
        "[]",
        "a problem is told once"
    );
    let (text, _) = app.call("phones", json!({ "forget": "test phone" })).await;
    assert!(text.contains("choose_diary"), "{text}");
}

#[tokio::test]
async fn the_javascript_program_and_this_one_share_a_phone() {
    if !node() {
        return;
    }
    let phone = FakePhone::start(|_| json!({ "ok": true, "from": "the phone" })).await;
    let folder = tempfile::tempdir().unwrap();
    let javascript = |arguments: &[&str]| {
        let mut command = tokio::process::Command::new("node");
        command
            .arg(format!("{}/fud-ai.mjs", server()))
            .args(arguments)
            .env("FUD_AI_HOME", folder.path())
            .env("FUD_AI_TAILSCALE", "/nonexistent");
        command
            .kill_on_drop(true)
            .stdin(Stdio::piped())
            .stdout(Stdio::piped())
            .spawn()
            .unwrap()
    };
    let done = javascript(&["connect", &phone.address])
        .wait_with_output()
        .await
        .unwrap();
    assert!(String::from_utf8_lossy(&done.stdout).contains("Connected to Fud AI on Test phone"));

    // Connected there, used here.
    let mut app = start(folder.path(), &Computer::new(Data::default()));
    assert_eq!(
        app.call("get_settings", json!({})).await,
        (r#"{"ok":true,"from":"the phone"}"#.into(), false)
    );

    // And the other way around, with the file as this program writes it.
    let folder_2 = tempfile::tempdir().unwrap();
    let link = PhoneLink::new(folder_2.path());
    link.pair(Some(&phone.address)).await.unwrap();
    link.finish_pairing().await.unwrap();
    std::fs::copy(
        folder_2.path().join("phones.json"),
        folder.path().join("phones.json"),
    )
    .unwrap();
    let mut running = javascript(&[]);
    let mut to = running.stdin.take().unwrap();
    to.write_all(b"{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\",\"params\":{\"name\":\"get_settings\"}}\n").await.unwrap();
    let mut lines = BufReader::new(running.stdout.take().unwrap()).lines();
    let answer = tokio::time::timeout(Duration::from_secs(20), lines.next_line())
        .await
        .unwrap()
        .unwrap()
        .unwrap();
    assert!(
        answer.contains("from the phone") || answer.contains("the phone"),
        "{answer}"
    );
    assert!(!answer.contains("isError"), "{answer}");
}

#[tokio::test]
async fn the_javascript_fake_phone_accepts_this_program() {
    if !node() {
        return;
    }
    stay_home();
    let script = format!(
        "import {{ fakePhone }} from 'file:///{}/test/fake-phone.mjs';
         const phone = await fakePhone({{ onCall: (call) => ({{ ok: true, name: call.name, unicode: 'Käse 🧀' }}) }});
         console.log(phone.address);",
        server().trim_start_matches('/')
    );
    let mut running = tokio::process::Command::new("node")
        .args(["--input-type=module", "-e", &script])
        .stdout(Stdio::piped())
        .kill_on_drop(true)
        .spawn()
        .unwrap();
    let address = BufReader::new(running.stdout.take().unwrap())
        .lines()
        .next_line()
        .await
        .unwrap()
        .unwrap();
    let folder = tempfile::tempdir().unwrap();
    let link = PhoneLink::new(folder.path());
    assert_eq!(link.pair(Some(&address)).await.unwrap().len(), 6);
    link.finish_pairing().await.unwrap();
    for _ in 0..3 {
        assert_eq!(
            link.call("log_water", json!({ "note": "é".repeat(50_000) }))
                .await
                .unwrap(),
            json!({ "ok": true, "name": "log_water", "unicode": "Käse 🧀" })
        );
    }
}
