//! The program itself, with a folder of its own and a stand-in for the phone.
#[path = "../../link/tests/common/mod.rs"]
mod common;

use std::{
    path::Path,
    process::Stdio,
    sync::{Arc, Mutex},
};

use common::{
    FakePhone,
    data::{Data, day, entry, food},
};
use fud_types::{Value, json};
use tokio::{io::AsyncWriteExt, process::Command};

struct Said {
    code: i32,
    out: String,
    err: String,
}

impl Said {
    fn json(&self) -> Value {
        serde_json::from_str(&self.out)
            .unwrap_or_else(|_| panic!("not JSON: {} {}", self.out, self.err))
    }
}

/// Another build can be tried, such as the finished one.
fn program() -> String {
    std::env::var("FUD_AI_PROGRAM").unwrap_or_else(|_| env!("CARGO_BIN_EXE_fud-ai").into())
}

async fn fud_ai(folder: &Path, args: &[&str], input: &str) -> Said {
    let mut command = Command::new(program());
    command
        .args(args)
        .env("FUD_AI_HOME", folder)
        .env("FUD_AI_NO_DISCOVERY", "1")
        .env("FUD_AI_NO_UPDATE_CHECK", "1")
        .env_remove("COLORTERM");
    let mut running = command
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .kill_on_drop(true)
        .spawn()
        .unwrap();
    let mut stdin = running.stdin.take().unwrap();
    // A command that asks nothing may be gone already.
    let _ = stdin.write_all(input.as_bytes()).await;
    drop(stdin);
    let done = running.wait_with_output().await.unwrap();
    let text = |bytes: Vec<u8>| String::from_utf8(bytes).unwrap();
    Said {
        code: done.status.code().unwrap(),
        out: text(done.stdout),
        err: text(done.stderr),
    }
}

#[tokio::test]
async fn without_a_diary_reading_makes_none() {
    let home = tempfile::tempdir().unwrap();
    let folder = home.path().join("fud-ai");
    let today = fud_ai(&folder, &["today"], "").await;
    assert_eq!(today.code, 1);
    assert!(
        today.err.contains("fud-ai web") && today.err.contains("fud-ai connect"),
        "{}",
        today.err
    );
    assert!(!folder.exists(), "looking around leaves nothing behind");

    let mcp = fud_ai(
        &folder,
        &[],
        "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}\n",
    )
    .await;
    assert_eq!(
        (mcp.code, &mcp.json()["result"]["serverInfo"]["name"]),
        (0, &json!("fud-ai"))
    );
    let mcp = fud_ai(
        &folder,
        &["mcp"],
        "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}\n",
    )
    .await;
    assert_eq!(
        mcp.json()["result"]["tools"].as_array().unwrap().len(),
        43 + 5
    );
    assert!(!folder.join("diary.sqlite3").exists());
}

#[tokio::test]
async fn words_that_make_no_sense_are_explained() {
    let home = tempfile::tempdir().unwrap();
    for (args, part) in [
        (&["water", "lots"][..], "500ml"),
        (&["weight", "5", "stone"], "77kg"),
        (&["restore", "nothing.json"], "couldn't be read"),
    ] {
        let said = fud_ai(home.path(), args, "").await;
        assert_eq!(said.code, 1, "{args:?}");
        assert!(said.err.contains(part), "{}", said.err);
    }
    for args in [
        &["today", "--date", "someday"][..],
        &["nonsense"],
        &["log"],
        &["water"],
    ] {
        assert_eq!(fud_ai(home.path(), args, "").await.code, 2, "{args:?}");
    }
    assert!(
        fud_ai(home.path(), &["--help"], "")
            .await
            .out
            .contains("ko-fi.com/apoorvdarshan")
    );
    assert!(
        fud_ai(home.path(), &["about"], "")
            .await
            .out
            .contains("github.com/sponsors/apoorvdarshan")
    );
    assert!(
        fud_ai(home.path(), &["completions", "zsh"], "")
            .await
            .out
            .contains("#compdef fud-ai")
    );
    assert_eq!(
        fud_ai(home.path(), &["demo-here", "tui"], "").await.code,
        1,
        "only fud-ai demo starts this"
    );
}

#[tokio::test]
async fn the_phones_diary_from_the_command_line() {
    let data = Data::with(
        vec![food("Oats", 300, 0), food("Soup", 250, 1)],
        vec![
            entry("water", "ml", 500.0, 0),
            entry("weight", "kg", 80.0, 1),
        ],
    );
    let data = Arc::new(Mutex::new(data));
    let on_phone = data.clone();
    let mut phone = FakePhone::start(move |call| {
        on_phone
            .lock()
            .unwrap()
            .call(call["name"].as_str().unwrap(), &call["arguments"])
    })
    .await;
    let home = tempfile::tempdir().unwrap();
    let run = async |args: &[&str]| fud_ai(home.path(), args, "").await;

    let connected = run(&["connect", &phone.address]).await;
    let code = phone.state().codes[0].clone();
    assert!(
        connected
            .err
            .contains(&format!("{} {}", &code[..3], &code[3..])),
        "{}",
        connected.err
    );
    assert_eq!(connected.code, 0);
    assert!(connected.out.contains("Connected to Fud AI on Test phone."));

    let today = run(&["today"]).await;
    assert!(
        today.out.contains("300 of 2,000 kcal")
            && today.out.contains("Oats")
            && today.out.contains("On Test phone"),
        "{}{}",
        today.out,
        today.err
    );
    assert!(!today.out.contains('\x1b'), "no colours in a pipe");
    assert_eq!(
        run(&["today", "--date", "yesterday", "--json"])
            .await
            .json()["calories"]["eaten"],
        250
    );
    let week = run(&["week"]).await;
    assert!(
        week.out.contains("Average 250 kcal a day, goal 2,000"),
        "{}",
        week.out
    );
    assert!(
        run(&["water", "250ml"])
            .await
            .out
            .contains("Logged 250 ml of water.")
    );
    assert!(
        run(&["weight", "175", "lb", "--date", "yesterday"])
            .await
            .out
            .contains("Logged 175 lb.")
    );
    assert_eq!(data.lock().unwrap().entries.last().unwrap()["date"], day(1));

    // What was logged on the phone meanwhile is there with --fresh, and by itself a little later.
    data.lock().unwrap().add_food(food("Apple", 80, 0));
    assert!(
        run(&["today", "--fresh"])
            .await
            .out
            .contains("380 of 2,000")
    );

    phone.lock().await;
    let today = run(&["today"]).await;
    assert_eq!(today.code, 0);
    assert!(
        today.out.contains("Last updated"),
        "{}{}",
        today.out,
        today.err
    );
    let water = run(&["water", "250ml"]).await;
    assert_eq!(water.code, 3);
    assert!(water.err.contains("Save for Later"), "{}", water.err);
    let status = run(&["link", "--json"]).await.json();
    assert_eq!(
        (
            &status["diary"],
            &status["chosen"],
            &status["phone"]["connected"]
        ),
        (&json!("phone"), &json!(false), &json!(false))
    );
    assert_eq!(run(&["link", "forget"]).await.code, 0);
    assert!(run(&["link"]).await.out.contains("No phone is connected"));
}

#[tokio::test]
async fn the_computers_diary_its_files_and_moving_it_to_a_phone() {
    let home = tempfile::tempdir().unwrap();
    let diary = fud_core::open(home.path()).unwrap();
    fud_core::demo::fill(&*diary).await.unwrap();
    drop(diary);
    let run = async |args: &[&str]| {
        let said = fud_ai(home.path(), args, "").await;
        assert_eq!(said.code, 0, "{args:?}: {}{}", said.out, said.err);
        said
    };
    let path = |name: &str| home.path().join(name).to_string_lossy().into_owned();

    let yesterday = run(&["today", "--date", "yesterday"]).await.out;
    assert!(
        yesterday.contains("On this computer") && yesterday.contains("Dinner"),
        "{yesterday}"
    );
    run(&["export", "--format", "json", "-o", &path("diary.json")]).await;
    assert!(
        run(&["import", &path("diary.json")])
            .await
            .out
            .contains("Nothing was added")
    );
    assert!(run(&["export"]).await.out.starts_with("date,meal,"));
    run(&["backup", "-o", &path("backup.json")]).await;
    run(&["water", "333ml"]).await;
    assert!(run(&["today"]).await.out.contains("333"));
    assert_eq!(
        fud_ai(home.path(), &["restore", &path("backup.json")], "")
            .await
            .code,
        1,
        "asks first"
    );
    run(&["restore", &path("backup.json"), "--yes"]).await;
    assert!(!run(&["today"]).await.out.contains("333"));

    let calls = |arguments: Value| {
        format!(
            "{}\n",
            json!({ "jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": { "name": "delete_food_entry", "arguments": arguments } })
        )
    };
    let before = run(&["today", "--date", "yesterday", "--json"])
        .await
        .json();
    let items = before["meals"]
        .as_array()
        .unwrap()
        .iter()
        .flat_map(|meal| meal["items"].as_array().unwrap());
    let food = items.clone().find(|item| item["type"] == "food").unwrap();
    let id = food["id"].as_str().unwrap();
    let asked = fud_ai(home.path(), &["mcp"], &calls(json!({ "entry_id": id })))
        .await
        .json();
    assert_eq!(asked["result"]["isError"], true, "{asked}");
    assert_eq!(
        run(&["today", "--date", "yesterday", "--json"])
            .await
            .json()["calories"],
        before["calories"]
    );
    let deleted = fud_ai(
        home.path(),
        &["mcp"],
        &calls(json!({ "entry_id": id, "confirmed": true })),
    )
    .await
    .json();
    assert_ne!(deleted["result"]["isError"], true, "{deleted}");
    assert_ne!(
        run(&["today", "--date", "yesterday", "--json"])
            .await
            .json()["calories"],
        before["calories"]
    );

    let data = Arc::new(Mutex::new(Data::with(vec![food_on_phone()], vec![])));
    let on_phone = data.clone();
    let phone = FakePhone::start(move |call| {
        on_phone
            .lock()
            .unwrap()
            .call(call["name"].as_str().unwrap(), &call["arguments"])
    })
    .await;
    let connected = run(&["connect", &phone.address]).await;
    assert!(
        connected.out.contains("fud-ai link move"),
        "{}",
        connected.out
    );
    let preview = run(&["link", "move", "--json"]).await.json();
    let count = preview["add"]["total"].as_u64().unwrap();
    assert!(count > 300, "{preview}");
    assert_eq!(
        data.lock().unwrap().foods.len(),
        1,
        "a preview adds nothing"
    );
    let moved = run(&["link", "move", "--yes", "--json"]).await.json();
    assert_eq!(
        (
            &moved["finished"],
            moved["added"]["total"].as_u64().or(moved["added"].as_u64())
        ),
        (&json!(true), Some(count)),
        "{moved}"
    );
    assert_eq!(
        data.lock().unwrap().foods.len() as u64,
        1 + preview["add"]["food"].as_u64().unwrap()
    );
    assert_eq!(
        run(&["link", "move", "--json"]).await.json()["add"]["total"],
        0
    );
    run(&["link", "computer"]).await;
    assert!(run(&["today"]).await.out.contains("On this computer"));
}

fn food_on_phone() -> Value {
    food("Already on the phone", 100, 0)
}

#[cfg(unix)]
#[tokio::test]
async fn a_demo_leaves_nothing_behind() {
    let (home, temp) = (tempfile::tempdir().unwrap(), tempfile::tempdir().unwrap());
    let mut command = Command::new(program());
    command
        .args(["demo", "--no-open"])
        .env("FUD_AI_HOME", home.path())
        .env("TMPDIR", temp.path())
        .stdout(Stdio::piped())
        .stderr(Stdio::null());
    let mut running = command.kill_on_drop(true).spawn().unwrap();
    let stdout = tokio::io::BufReader::new(running.stdout.take().unwrap());
    let mut lines = tokio::io::AsyncBufReadExt::lines(stdout);
    let line = tokio::time::timeout(std::time::Duration::from_secs(60), lines.next_line())
        .await
        .unwrap()
        .unwrap()
        .unwrap();
    assert!(line.contains("http://127.0.0.1:"), "{line}");
    assert_eq!(temp.path().read_dir().unwrap().count(), 1);
    let id = running.id().unwrap().to_string();
    assert!(
        Command::new("kill")
            .arg(&id)
            .status()
            .await
            .unwrap()
            .success()
    );
    running.wait().await.unwrap();
    assert_eq!(
        temp.path().read_dir().unwrap().count(),
        0,
        "the made-up diary is deleted"
    );
    assert_eq!(
        home.path().read_dir().unwrap().count(),
        0,
        "the person's folder isn't touched"
    );
}

/// Numbers for the finished program:
/// `FUD_AI_PROGRAM=target/release/fud-ai cargo test -p fud-ai --test commands measure -- --ignored --nocapture`
#[tokio::test]
#[ignore = "measures, checks nothing"]
async fn measure_the_phones_diary() {
    let foods = (0..1095)
        .flat_map(|ago| ["Oats", "Soup", "Rice", "Apple"].map(|name| food(name, 400, ago)))
        .collect();
    let data = Arc::new(Mutex::new(Data::with(
        foods,
        vec![entry("weight", "kg", 80.0, 1)],
    )));
    let mut phone = FakePhone::start(move |call| {
        data.lock()
            .unwrap()
            .call(call["name"].as_str().unwrap(), &call["arguments"])
    })
    .await;
    let home = tempfile::tempdir().unwrap();
    fud_ai(home.path(), &["connect", &phone.address], "").await;
    let measure = async |what: &str, args: &[&str]| {
        let mut times = Vec::new();
        for _ in 0..10 {
            let started = std::time::Instant::now();
            assert_eq!(fud_ai(home.path(), args, "").await.code, 0);
            times.push(started.elapsed());
        }
        times.sort();
        println!("{what}: {:?}, slowest {:?}", times[5], times[9]);
    };
    measure("today, first time and then from the copy", &["today"]).await;
    measure("week", &["week"]).await;
    measure("today --fresh, over localhost", &["today", "--fresh"]).await;
    measure("water, over localhost", &["water", "250ml"]).await;
    phone.lock().await;
    // An address where nobody ever answers.
    let file = home.path().join("phones.json");
    let mut saved: Value = serde_json::from_slice(&std::fs::read(&file).unwrap()).unwrap();
    saved["phones"][0]["address"] = json!({ "host": "192.0.2.1", "port": 47820 });
    std::fs::write(&file, saved.to_string()).unwrap();
    measure("today, phone out of reach", &["today"]).await;
    measure("week, phone out of reach", &["week"]).await;
}
