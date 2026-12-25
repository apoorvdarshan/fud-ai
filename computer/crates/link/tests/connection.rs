//! The connection to the phone: the same messages, files and rules as the JavaScript program.
mod common;

use std::{path::Path, time::Duration};

use base64::{Engine, engine::general_purpose::STANDARD};
use chrono::{Local, TimeZone};
use common::{FakePhone, stay_home};
use fud_link::{
    discover::{Place, encode_query, is_tailscale, read_answers, read_tailscale},
    later::dated,
    phone::{PhoneLink, name_of},
    secure::{Key, b64, commitment, direction_keys, open, pairing_code, seal, sha256},
    tools,
};
use fud_types::{Value, json};
use tokio::time::sleep;

fn read(path: &str) -> Value {
    serde_json::from_str(
        &std::fs::read_to_string(
            Path::new(env!("CARGO_MANIFEST_DIR"))
                .canonicalize()
                .unwrap()
                .ancestors()
                .nth(3)
                .unwrap()
                .join(path),
        )
        .unwrap(),
    )
    .unwrap()
}

fn from(value: &Value) -> Vec<u8> {
    STANDARD.decode(value.as_str().unwrap()).unwrap()
}

#[test]
fn the_worked_example_matches() {
    let example = read("shared/computer-link/examples.json");
    let computer = Key::from_private(&from(&example["computerPrivateKey"])).unwrap();
    let phone = Key::from_private(&from(&example["phonePrivateKey"])).unwrap();
    let (computer_key, phone_key) = (computer.public(), phone.public());
    assert_eq!(b64(&computer_key), example["computerKey"]);
    assert_eq!(b64(&phone_key), example["phoneKey"]);
    let shared = computer.shared_with(&phone_key).unwrap();
    assert_eq!(shared, phone.shared_with(&computer_key).unwrap());

    let (pair, session) = (&example["pair"], &example["session"]);
    let (computer_nonce, phone_nonce) = (from(&pair["computerNonce"]), from(&pair["phoneNonce"]));
    assert_eq!(
        b64(&commitment(&phone_key, &computer_key, &phone_nonce)),
        pair["commit"]
    );
    assert_eq!(
        pairing_code(&computer_key, &phone_key, &computer_nonce, &phone_nonce),
        pair["code"].as_str().unwrap()
    );
    let with_secret = [shared.clone(), from(&session["secret"])].concat();
    for (part, input, info) in [
        (pair, &shared, "fudai pair"),
        (session, &with_secret, "fudai session"),
    ] {
        let plain: Vec<&[u8]> = part["plain"]
            .as_array()
            .unwrap()
            .iter()
            .map(|text| text.as_str().unwrap().as_bytes())
            .collect();
        let (to_phone, to_computer) = direction_keys(input, &sha256(&plain), info).unwrap();
        assert_eq!(
            (b64(&to_phone), b64(&to_computer)),
            (
                part["toPhone"].as_str().unwrap().into(),
                part["toComputer"].as_str().unwrap().into()
            )
        );
    }
    let key: [u8; 32] = from(&session["toPhone"]).try_into().unwrap();
    for message in session["sealed"].as_array().unwrap() {
        let (counter, plain) = (
            message["counter"].as_u64().unwrap(),
            message["plain"].as_str().unwrap().as_bytes(),
        );
        assert_eq!(b64(&seal(&key, counter, plain).unwrap()), message["sealed"]);
        assert_eq!(
            open(&key, counter, &from(&message["sealed"])).unwrap(),
            plain
        );
        assert!(open(&key, counter + 1, &from(&message["sealed"])).is_err());
    }
}

#[test]
fn the_list_of_actions_is_the_phones() {
    let ours: Value = serde_json::from_str(include_str!("../tools.json")).unwrap();
    assert_eq!(ours, read("plugins/fud-ai/server/tools.json"));
    assert_eq!(tools::names().count(), 43);
    assert_eq!(tools::titled("log_meal"), "Log meal");
}

#[test]
fn addresses_and_network_announcements() {
    let place = |host: &str, port| Place {
        host: host.into(),
        port,
    };
    assert_eq!(
        Place::parse(" 192.168.1.20 ").unwrap(),
        place("192.168.1.20", 47820)
    );
    assert_eq!(
        Place::parse("192.168.1.20:5000").unwrap(),
        place("192.168.1.20", 5000)
    );
    for wrong in [
        "http://x/",
        "",
        "1.2.3.4:0",
        "1.2.3.4:70000",
        "1.2.3.4:",
        "a b",
    ] {
        assert_eq!(
            Place::parse(wrong).unwrap_err().code,
            "bad_address",
            "{wrong}"
        );
    }
    assert_eq!(read_answers(&encode_query("_fudai._tcp.local", 12)), []);
    assert_eq!(read_answers(&[1, 2, 3]), []);
    // One A record whose name is a pointer to itself must not loop forever.
    let mut looped = vec![0, 0, 0x84, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0xc0, 0x0c];
    looped.extend([0, 1, 0, 1, 0, 0, 0, 0x78, 0, 4, 0xc0, 0xa8, 1, 0x14]);
    assert_eq!(read_answers(&looped), []);
}

#[test]
fn only_phones_that_are_on_in_the_tailscale_network_are_tried() {
    let status = json!({ "Peer": {
        "a": { "OS": "iOS", "Online": true, "TailscaleIPs": ["fd7a:115c:a1e0::1", "100.100.1.2"] },
        "b": { "OS": "android", "Online": false, "TailscaleIPs": ["100.100.1.3"] },
        "c": { "OS": "linux", "Online": true, "TailscaleIPs": ["100.100.1.4"] },
        "d": { "OS": "android", "Online": true, "TailscaleIPs": ["100.127.1.5"] },
        "e": { "OS": "iOS", "Online": true },
    } });
    let hosts: Vec<_> = read_tailscale(status.to_string().as_bytes())
        .into_iter()
        .map(|place| place.host)
        .collect();
    assert_eq!(hosts, ["100.100.1.2", "100.127.1.5"]);
    assert_eq!(read_tailscale(b"Tailscale is stopped."), []);
    let addresses = [
        "100.63.0.1",
        "100.64.0.1",
        "100.127.0.1",
        "100.128.0.1",
        "192.168.1.4",
    ];
    assert_eq!(
        addresses.map(is_tailscale),
        [false, true, true, false, false]
    );
}

#[test]
fn something_saved_for_later_keeps_the_day_and_time_it_was_said() {
    let now = Local.with_ymd_and_hms(2026, 12, 24, 6, 5, 0).unwrap();
    let both = json!({ "date": {}, "time": {} });
    let check = |args: Value, properties: &Value, expected: Value| {
        assert_eq!(dated(&args, properties, now), expected)
    };
    check(
        json!({ "a": 1 }),
        &both,
        json!({ "a": 1, "date": "2026-12-24", "time": "06:05" }),
    );
    check(
        json!({ "a": 1 }),
        &json!({ "date": {} }),
        json!({ "a": 1, "date": "2026-12-24" }),
    );
    check(
        json!({ "date": "2026-12-23" }),
        &both,
        json!({ "date": "2026-12-23" }),
    );
    check(
        json!({ "time": "05:00" }),
        &both,
        json!({ "time": "05:00", "date": "2026-12-24" }),
    );
    check(json!({ "a": 1 }), &Value::Null, json!({ "a": 1 }));
}

async fn paired(phone: &FakePhone, folder: &Path) -> std::sync::Arc<PhoneLink> {
    stay_home();
    let link = PhoneLink::new(folder);
    let code = link.pair(Some(&phone.address)).await.unwrap();
    assert_eq!(
        phone.state().codes.last(),
        Some(&code),
        "both sides show the same code"
    );
    let connected = link.finish_pairing().await.unwrap();
    assert_eq!(name_of(&connected), phone.state().name);
    link
}

#[tokio::test]
async fn a_phone_is_connected_used_and_remembered() {
    let folder = tempfile::tempdir().unwrap();
    let phone = FakePhone::start(|_| json!({ "ok": true, "day_total_ml": 500 })).await;
    let link = paired(&phone, folder.path()).await;
    let args = json!({ "amount": 500, "unit": "ml" });
    assert_eq!(
        link.call("log_water", args.clone()).await.unwrap(),
        json!({ "ok": true, "day_total_ml": 500 })
    );
    let calls = phone.take_calls();
    assert_eq!(
        (&calls[0]["name"], &calls[0]["arguments"]),
        (&json!("log_water"), &args)
    );
    assert!(calls[0]["key"].is_string());
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let mode = std::fs::metadata(folder.path().join("phones.json"))
            .unwrap()
            .permissions()
            .mode();
        assert_eq!(mode & 0o777, 0o600);
    }

    // The phone was locked and opened again, and another program starts later.
    phone.drop_connections().await;
    assert!(link.call("log_water", args.clone()).await.is_ok());
    let another = PhoneLink::new(folder.path());
    assert!(another.call("get_app_state", json!({})).await.is_ok());
    assert!(
        phone.take_calls().last().unwrap()["key"].is_null(),
        "only logging has a key"
    );

    phone.state().computers.clear();
    phone.drop_connections().await;
    assert_eq!(
        link.call("log_water", args).await.unwrap_err().code,
        "unknown_computer"
    );
}

#[tokio::test]
async fn nothing_is_saved_when_the_person_says_no_or_the_page_is_closed() {
    stay_home();
    let folder = tempfile::tempdir().unwrap();
    let phone = FakePhone::start(|_| json!({ "ok": true })).await;
    phone.state().approves = false;
    let link = PhoneLink::new(folder.path());
    assert_eq!(link.finish_pairing().await.unwrap_err().code, "not_started");
    link.pair(Some(&phone.address)).await.unwrap();
    assert_eq!(link.finish_pairing().await.unwrap_err().code, "declined");
    assert_eq!(link.book.all(), Vec::<Value>::new());
    assert_eq!(
        link.call("log_water", json!({})).await.unwrap_err().code,
        "not_paired"
    );
    phone.state().is_pairing = false;
    assert_eq!(
        link.pair(Some(&phone.address)).await.unwrap_err().code,
        "not_pairing"
    );
}

#[tokio::test]
async fn a_phone_that_left_the_wifi_is_reached_at_its_tailscale_address() {
    let folder = tempfile::tempdir().unwrap();
    let phone = FakePhone::start(|_| json!({ "ok": true })).await;
    phone.state().tailscale = Some(phone.address.clone());
    let link = paired(&phone, folder.path()).await;
    let mut saved = link.book.first().unwrap();
    let tailscale = saved["tailscale"].clone();
    assert_eq!(tailscale, Place::parse(&phone.address).unwrap().to_json());
    // Port 1 on this computer refuses, like an address the phone no longer has.
    saved["address"] = json!({ "host": "127.0.0.1", "port": 1 });
    link.book.put_first(saved).unwrap();
    link.disconnect().await;
    assert!(
        link.call("log_water", json!({ "amount": 1, "unit": "l" }))
            .await
            .is_ok()
    );
    assert_eq!(link.book.first().unwrap()["address"], tailscale);
}

#[tokio::test]
async fn save_for_later_keeps_what_is_logged_and_adds_it_once() {
    let folder = tempfile::tempdir().unwrap();
    let mut phone = FakePhone::start(|call| match call["name"].as_str() {
        Some("log_weight") => {
            json!({ "ok": false, "error": "invalid_arguments", "message": "Too heavy." })
        }
        _ => json!({ "ok": true }),
    })
    .await;
    let link = paired(&phone, folder.path()).await;

    // Off until the person turns it on.
    phone.lock().await;
    assert!(
        link.call("log_water", json!({ "amount": 1 }))
            .await
            .is_err()
    );
    assert!(link.later.all().is_empty());

    phone.state().later = true;
    phone.unlock().await;
    link.call("get_app_state", json!({})).await.unwrap();
    phone.lock().await;
    let kept = link
        .call("log_water", json!({ "amount": 2 }))
        .await
        .unwrap();
    assert_eq!(
        (&kept["saved_for_later"], &kept["waiting"]),
        (&json!(true), &json!(1))
    );
    link.call("log_water", json!({ "amount": 3 }))
        .await
        .unwrap();
    link.call("log_weight", json!({ "value": 900 }))
        .await
        .unwrap();
    assert!(
        link.call("get_app_state", json!({})).await.is_err(),
        "only logging waits"
    );
    let waiting = link.later.waiting();
    assert_eq!(
        waiting
            .iter()
            .map(|item| item.saved["arguments"]["amount"].clone())
            .collect::<Vec<_>>(),
        [json!(2), json!(3), json!(null)]
    );
    assert_eq!(
        waiting[0].saved["arguments"]["date"],
        Local::now().format("%Y-%m-%d").to_string()
    );
    link.later.remove(&waiting[1]);

    // The phone had saved the first one before it was locked. Nobody asks for anything now.
    phone.state().saved.insert(waiting[0].text("key").into());
    phone.take_calls();
    sleep(Duration::from_millis(1200)).await;
    phone.unlock().await;
    link.watch();
    sleep(Duration::from_secs(7)).await;
    assert_eq!(
        phone
            .take_calls()
            .iter()
            .map(|call| call["name"].clone())
            .collect::<Vec<_>>(),
        ["log_weight"]
    );
    assert_eq!(
        phone.state().open,
        0,
        "a connection made only for this is closed"
    );
    let failed = link.later.all();
    assert_eq!(failed.len(), 1);
    assert_eq!(failed[0].problem(), Some("Too heavy."));
}

#[tokio::test]
async fn an_answer_that_got_lost_is_not_logged_twice() {
    let folder = tempfile::tempdir().unwrap();
    let phone = FakePhone::start(|_| json!({ "ok": true })).await;
    phone.state().later = true;
    let link = paired(&phone, folder.path()).await;
    phone.state().loses_answer = true;
    let kept = link
        .call("log_water", json!({ "amount": 2 }))
        .await
        .unwrap();
    assert_eq!(kept["saved_for_later"], true);
    link.connect().await.unwrap();
    assert!(link.later.all().is_empty());
    assert_eq!(phone.take_calls().len(), 1);
}

#[tokio::test]
async fn a_call_nobody_waits_for_any_more_still_finishes() {
    let folder = tempfile::tempdir().unwrap();
    let phone = FakePhone::start(|call| {
        std::thread::sleep(Duration::from_millis(if call["name"] == "log_water" {
            300
        } else {
            0
        }));
        json!({ "ok": true, "name": call["name"] })
    })
    .await;
    let link = paired(&phone, folder.path()).await;
    let slow = tokio::time::timeout(
        Duration::from_millis(50),
        link.call("log_water", json!({ "amount": 2 })),
    )
    .await;
    assert!(slow.is_err());
    assert_eq!(
        link.call("get_settings", json!({})).await.unwrap()["name"],
        "get_settings",
        "not the late answer"
    );
    assert_eq!(phone.take_calls().len(), 2);
}
