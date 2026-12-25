//! The phone's diary on screens, with and without the phone, and switching between the diaries.
mod common;

use std::{
    path::Path,
    sync::{Arc, Mutex},
    time::Duration,
};

use common::{
    FakePhone,
    data::{Computer, Data, day, entry, food},
    stay_home,
};
use fud_link::Current;
use fud_types::{Diary, DiaryKind, Value, json};
use tokio::time::sleep;

struct Setup {
    phone: FakePhone,
    on_phone: Arc<Mutex<Data>>,
    folder: tempfile::TempDir,
    computer: Arc<Computer>,
    current: Arc<Current>,
}

fn open(folder: &Path, computer: &Arc<Computer>) -> Arc<Current> {
    stay_home();
    let computer = computer.clone();
    Current::new(folder, Box::new(move |_| Ok(computer.clone())))
}

async fn setup(on_phone: Data, on_computer: Option<Data>) -> Setup {
    let on_phone = Arc::new(Mutex::new(on_phone));
    let data = on_phone.clone();
    let phone = FakePhone::start(move |call| {
        data.lock()
            .unwrap()
            .call(call["name"].as_str().unwrap(), &call["arguments"])
    })
    .await;
    let folder = tempfile::tempdir().unwrap();
    if on_computer.is_some() {
        std::fs::write(folder.path().join("diary.sqlite3"), "").unwrap();
    }
    let computer = Computer::new(on_computer.unwrap_or_default());
    let current = open(folder.path(), &computer);
    Setup {
        phone,
        on_phone,
        folder,
        computer,
        current,
    }
}

impl Setup {
    async fn connect(&self) -> Value {
        let code = good(
            self.current
                .act("link_start", json!({ "address": self.phone.address }))
                .await,
        );
        assert_eq!(
            code["code"].as_str().unwrap().replace(' ', ""),
            *self.phone.state().codes.last().unwrap()
        );
        good(self.current.act("link_finish", json!({})).await)
    }

    async fn view(&self, name: &str, args: Value) -> Value {
        good(self.current.view(name, args).await)
    }

    async fn act(&self, name: &str, args: Value) -> Value {
        good(self.current.act(name, args).await)
    }
}

fn good(answer: Value) -> Value {
    assert_eq!(answer["ok"], true, "{answer}");
    answer
}

fn items<'a>(home: &'a Value, kind: &str) -> Vec<&'a Value> {
    let meals = home["meals"].as_array().unwrap().iter();
    meals
        .flat_map(|meal| meal["items"].as_array().unwrap())
        .filter(|item| item["type"] == kind)
        .collect()
}

fn on_phone() -> Data {
    Data::with(
        vec![
            food("Oats", 300, 0),
            food("Rice", 500, 0),
            food("Soup", 250, 1),
        ],
        vec![
            entry("water", "ml", 500.0, 0),
            entry("weight", "kg", 80.0, 1),
            entry("weight", "kg", 82.0, 12),
        ],
    )
}

#[tokio::test]
async fn the_phones_diary_opens_on_its_own_and_fills_the_screens() {
    let it = setup(on_phone(), None).await;
    assert_eq!(
        it.current.kind(),
        DiaryKind::Computer,
        "without a phone it is the computer's"
    );
    let linked = it.connect().await;
    assert_eq!(
        (
            &linked["name"],
            &linked["needsChoice"],
            &linked["move"]["total"]
        ),
        (&json!("Test phone"), &json!(true), &json!(0))
    );
    assert_eq!(it.current.kind(), DiaryKind::Phone);

    let state = it.view("state", json!({})).await;
    assert_eq!(
        (
            &state["diary"],
            &state["onboarded"],
            &state["phone"]["connected"]
        ),
        (&json!("phone"), &json!(true), &json!(true))
    );
    assert_eq!(
        (
            &state["theme"]["start"],
            &state["units"]["weight"],
            &state["updatedAt"]
        ),
        (&json!("#30B0C7"), &json!("kg"), &Value::Null)
    );

    let home = it.view("home", json!({ "date": day(0) })).await;
    assert_eq!(
        home["calories"],
        json!({ "eaten": 800, "goal": 2000, "left": 1200, "maintenance": 2400, "balance": 1600, "balanceKind": "deficit" })
    );
    assert_eq!(
        home["macros"]["fiber"],
        json!({ "eaten": 6, "goal": 30, "left": 24 })
    );
    assert_eq!(
        home["water"],
        json!({ "ml": 500, "goal": 2500.0, "left": 2000 })
    );
    assert_eq!(
        (&home["weight"]["kg"], &home["streak"]),
        (&json!(80.0), &json!(4))
    );
    let foods = items(&home, "food");
    assert_eq!(
        foods
            .iter()
            .map(|food| (&food["name"], &food["favorite"]))
            .collect::<Vec<_>>(),
        [
            (&json!("Oats"), &json!(true)),
            (&json!("Rice"), &json!(false))
        ]
    );
    assert!(
        foods[0]["time"].is_null() && foods[0]["emoji"].is_null(),
        "the phone doesn't tell these"
    );
    assert_eq!(items(&home, "water").len(), 1);
    assert_eq!(home["week"].as_array().unwrap().len(), 7);

    let one = it.view("food", json!({ "id": foods[1]["id"] })).await;
    assert_eq!(
        (&one["name"], &one["nutrients"][0]["key"], &one["grams"]),
        (&json!("Rice"), &json!("fiber"), &json!(100))
    );
    let progress = it
        .view("progress", json!({ "from": day(29), "to": day(0) }))
        .await;
    assert_eq!(progress["weight"]["points"].as_array().unwrap().len(), 2);
    assert_eq!(progress["weight"]["changeKg"], json!(-2));
    assert_eq!(
        progress["calories"]["average"],
        json!(250),
        "today isn't over"
    );
    for (name, args) in [
        ("nutrition", json!({ "nutrient": "fiber" })),
        ("library", json!({ "tab": "frequent" })),
        ("library", json!({ "tab": "favorites" })),
        ("health", json!({})),
        ("workouts", json!({})),
        ("exercises", json!({ "query": "press" })),
        ("fasting", json!({})),
        ("settings", json!({})),
        ("goals", json!({})),
        ("coach", json!({})),
    ] {
        let view = it.current.view(name, args).await;
        assert!(view["ok"] == true || view.is_array(), "{name}: {view}");
    }
    assert_eq!(
        it.current.view("nonsense", json!({})).await["error"],
        "unsupported"
    );
}

#[tokio::test]
async fn a_phone_from_the_older_program_opens_its_diary_without_a_question() {
    let first = setup(on_phone(), None).await;
    first.connect().await;
    // Only what the JavaScript program writes.
    let mut saved: Value =
        serde_json::from_slice(&std::fs::read(first.folder.path().join("phones.json")).unwrap())
            .unwrap();
    for field in ["app", "platform"] {
        saved["phones"][0].as_object_mut().unwrap().remove(field);
    }
    let folder = tempfile::tempdir().unwrap();
    std::fs::write(folder.path().join("phones.json"), saved.to_string()).unwrap();
    std::fs::write(folder.path().join("diary.sqlite3"), "").unwrap();
    let computer = Computer::new(Data::with(vec![food("Toast", 200, 0)], vec![]));
    let current = open(folder.path(), &computer);
    assert_eq!(current.kind(), DiaryKind::Phone);
    let home = good(current.view("home", json!({ "date": day(0) })).await);
    assert_eq!(home["calories"]["eaten"], 800);
    let status = good(current.act("link_status", json!({})).await);
    assert_eq!(
        (&status["diary"], &status["chosen"]),
        (&json!("phone"), &json!(false))
    );
    assert_eq!(
        (&status["move"]["total"], &status["move"]["asked"]),
        (&json!(1), &json!(false))
    );
    good(current.act("link_move", json!({ "skip": true })).await);
    assert_eq!(
        good(current.act("link_status", json!({})).await)["move"]["asked"],
        true
    );
}

#[tokio::test]
async fn without_the_phone_the_last_known_diary_is_shown() {
    let mut it = setup(on_phone(), None).await;
    it.connect().await;
    let before = it.view("home", json!({ "date": day(0) })).await;
    it.view("home", json!({ "date": day(1) })).await;
    it.view("state", json!({})).await;
    sleep(Duration::from_millis(2300)).await;
    let copies: Vec<_> = std::fs::read_dir(it.folder.path().join("phone-copy"))
        .unwrap()
        .flatten()
        .collect();
    assert_eq!(copies.len(), 1);
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        assert_eq!(
            copies[0].metadata().unwrap().permissions().mode() & 0o777,
            0o600
        );
    }
    it.phone.lock().await;

    // The same program, and one that starts while the phone is away.
    let later = open(it.folder.path(), &it.computer);
    for current in [&it.current, &later] {
        good(current.act("link_status", json!({})).await);
        let home = good(current.view("home", json!({ "date": day(1) })).await);
        assert_eq!(home["calories"]["eaten"], 250);
    }
    let home = good(later.view("home", json!({ "date": day(0) })).await);
    assert_eq!(
        (&home["calories"], &home["water"]),
        (&before["calories"], &before["water"])
    );
    let updated_at = home["updatedAt"].as_str().expect("it says how old it is");
    chrono::DateTime::parse_from_rfc3339(updated_at).unwrap();
    let state = good(later.view("state", json!({})).await);
    assert_eq!(
        (&state["phone"]["connected"], &state["phone"]["name"]),
        (&json!(false), &json!("Test phone"))
    );
    assert!(state["phone"]["updatedAt"].is_string());

    // Nothing is written without Save for Later, and the person learns why.
    let answer = later
        .call("log_water", json!({ "amount": 250, "unit": "ml" }))
        .await;
    assert_eq!(answer["error"], "phone_away");
    assert!(
        answer["message"]
            .as_str()
            .unwrap()
            .contains("Save for Later"),
        "{answer}"
    );
    // A day that was never read.
    let unknown = later.view("home", json!({ "date": day(200) })).await;
    assert_eq!(unknown["error"], "phone_away");

    // It comes back by itself.
    let mut changes = later.changes();
    it.on_phone.lock().unwrap().add_food(food("Apple", 80, 0));
    it.phone.unlock().await;
    tokio::time::timeout(Duration::from_secs(12), async {
        loop {
            changes.recv().await.unwrap();
            let home = good(later.view("home", json!({ "date": day(0) })).await);
            if home["calories"]["eaten"] == 880 && home["updatedAt"].is_null() {
                return;
            }
        }
    })
    .await
    .expect("the screen is told");
}

#[tokio::test]
async fn what_waits_for_the_phone_is_shown_once() {
    let mut it = setup(on_phone(), None).await;
    it.phone.state().later = true;
    it.connect().await;
    it.view("home", json!({ "date": day(0) })).await;
    it.phone.lock().await;
    let logged = it.act("log_foods", json!({ "foods": [{ "name": "Pizza", "calories": 700, "protein": 30, "carbs": 80, "fat": 25 }, { "name": "Cola", "calories": 140, "protein": 0, "carbs": 35, "fat": 0 }], "meal": "dinner", "date": day(0) })).await;
    assert_eq!(logged["saved_for_later"], true);
    good(
        it.current
            .call("log_water", json!({ "amount": 1, "unit": "glass" }))
            .await,
    );
    good(
        it.current
            .call("log_weight", json!({ "value": 79.0, "unit": "kg" }))
            .await,
    );

    let home = it.view("home", json!({ "date": day(0) })).await;
    assert_eq!(
        (
            &home["calories"]["eaten"],
            &home["water"]["ml"],
            &home["weight"]["kg"]
        ),
        (&json!(1640), &json!(750), &json!(79))
    );
    let waiting: Vec<_> = items(&home, "food")
        .into_iter()
        .filter(|item| item["waiting"] == true)
        .collect();
    assert_eq!(waiting.len(), 2);
    assert_eq!(
        it.view("food", json!({ "id": waiting[0]["id"] })).await["name"],
        "Pizza"
    );
    assert_eq!(it.view("state", json!({})).await["phone"]["waiting"], 3);
    // One of them was a mistake, and so was the weight.
    good(
        it.current
            .call("delete_food_entry", json!({ "entry_id": waiting[1]["id"] }))
            .await,
    );
    it.act("undo", json!({})).await;
    let home = it.view("home", json!({ "date": day(0) })).await;
    assert_eq!(
        (&home["calories"]["eaten"], &home["weight"]["kg"]),
        (&json!(1500), &json!(80.0))
    );

    it.phone.unlock().await;
    for _ in 0..80 {
        sleep(Duration::from_millis(150)).await;
        let home = it.view("home", json!({ "date": day(0) })).await;
        // Never both, and never more.
        assert!(
            home["calories"]["eaten"].as_i64().unwrap() <= 1500,
            "{home}"
        );
        if home["calories"]["eaten"] == 1500
            && items(&home, "food")
                .iter()
                .all(|item| item["waiting"].is_null())
        {
            assert_eq!(home["water"]["ml"], 750);
            return;
        }
    }
    panic!("what waited was never added");
}

#[tokio::test]
async fn food_is_changed_with_only_what_differs() {
    let it = setup(on_phone(), None).await;
    it.connect().await;
    let home = it.view("home", json!({ "date": day(0) })).await;
    let id = items(&home, "food")[0]["id"].clone();
    let mut food = it.view("food", json!({ "id": id })).await;
    food["nutrients"] = json!({ "fiber": 6 });
    for (key, value) in [
        ("grams", 200.0),
        ("calories", 600.0),
        ("protein", 20.0),
        ("carbs", 40.0),
        ("fat", 12.0),
    ] {
        food[key] = value.into();
    }
    it.act("edit_food", food.clone()).await;
    let change = it.on_phone.lock().unwrap().foods[0]["change"].clone();
    assert_eq!(
        change,
        json!({ "entry_id": id, "servings": 2.0, "fat_g": 12.0 })
    );

    // The phone asks before it deletes. After a no, nothing has changed.
    let weights = good(
        it.current
            .call(
                "list_entries",
                json!({ "kind": "weight", "from": day(3), "to": day(0) }),
            )
            .await,
    );
    let answer = it.current.act("edit_entry", json!({ "kind": "weight", "entry_id": weights["entries"][0]["entry_id"], "value": 79.5 })).await;
    assert_eq!(answer["error"], "cancelled");
    assert_eq!(it.on_phone.lock().unwrap().entries.len(), 3);

    it.act("coach_save", json!({ "thread": { "id": "a", "title": "Hello", "at": "2026-12-25T10:00:00Z" }, "messages": [{ "role": "user", "content": "Hi" }] })).await;
    let coach = it.view("coach", json!({ "thread": "a" })).await;
    assert_eq!(
        (
            &coach["threads"][0]["title"],
            &coach["messages"][0]["content"]
        ),
        (&json!("Hello"), &json!("Hi"))
    );
}

fn on_computer() -> Data {
    let mut tomorrow = food("Pasta", 600, 0);
    tomorrow["date"] = (common::data::today() + chrono::Days::new(1))
        .to_string()
        .into();
    Data::with(
        // Oats twice: one is on the phone already, the other isn't.
        vec![
            food("oats", 300, 0),
            food("Oats", 300, 0),
            food("Bread", 150, 40),
            tomorrow,
        ],
        vec![
            entry("water", "ml", 500.0, 0),
            entry("water", "ml", 250.0, 3),
            entry("weight", "kg", 78.0, 30),
            entry("weight", "kg", 900.0, 31),
            entry("fast", "hours", 16.0, 2),
        ],
    )
}

#[tokio::test]
async fn the_computers_entries_are_added_to_the_phone_once() {
    let it = setup(on_phone(), Some(on_computer())).await;
    let linked = it.connect().await;
    assert_eq!(
        (&linked["move"]["total"], &linked["move"]["asked"]),
        (&json!(8), &json!(false))
    );
    let preview = it.act("link_move", json!({})).await;
    assert_eq!(
        (
            &preview["preview"],
            &preview["add"]["total"],
            &preview["add"]["food"],
            &preview["alreadyThere"]["total"]
        ),
        (&json!(true), &json!(6), &json!(3), &json!(2))
    );
    assert!(
        preview["stays"]
            .to_string()
            .contains("1 stay on this computer"),
        "{preview}"
    );
    assert_eq!(
        it.on_phone.lock().unwrap().foods.len(),
        3,
        "a preview adds nothing"
    );

    // The phone saves one, but its answer is lost: the move stops there.
    it.phone.state().loses_answer = true;
    let stopped = it.act("link_move", json!({ "confirm": true })).await;
    assert_eq!(
        (
            &stopped["finished"],
            &stopped["added"]["total"],
            &stopped["left"]
        ),
        (&json!(false), &json!(0), &json!(6))
    );
    let done = it.act("link_move", json!({ "confirm": true })).await;
    assert_eq!(
        (&done["finished"], &done["left"], &done["refused"]["weight"]),
        (&json!(true), &json!(0), &json!(1))
    );
    assert_eq!(
        done["refusedBecause"],
        json!([{ "reason": "Too heavy.", "count": 1 }])
    );
    {
        let phone = it.on_phone.lock().unwrap();
        let mut names: Vec<String> = phone
            .foods
            .iter()
            .map(|food| food["name"].as_str().unwrap().to_lowercase())
            .collect();
        names.sort_unstable();
        assert_eq!(names, ["bread", "oats", "oats", "pasta", "rice", "soup"]);
        let bread = phone
            .foods
            .iter()
            .find(|food| food["name"] == "Bread")
            .unwrap();
        assert_eq!(
            (&bread["date"], &bread["time"], &bread["meal_type"]),
            (&json!(day(40)), &json!("07:30"), &json!("breakfast"))
        );
        assert_eq!(
            (&bread["sent"]["emoji"], &bread["sent"]["nutrients"]),
            (&json!("🥣"), &json!({ "fiber": 3 })),
            "only nutrients the phone takes"
        );
        assert_eq!(phone.entries.len(), 5);
    }

    // Deleted on the phone afterwards, so it stays deleted.
    it.on_phone
        .lock()
        .unwrap()
        .foods
        .retain(|food| food["name"] != "Bread");
    let again = it.act("link_move", json!({ "confirm": true })).await;
    assert_eq!(again["added"]["total"], 0);
    assert_eq!(
        it.computer.data.lock().unwrap().foods.len(),
        4,
        "the computer keeps its own"
    );
    assert_eq!(
        it.act("link_status", json!({})).await["move"]["asked"],
        true
    );
}

#[tokio::test]
async fn food_isnt_moved_during_a_fast_and_the_reason_is_told() {
    let it = setup(
        Data {
            is_fasting: true,
            ..Data::default()
        },
        Some(Data::with(vec![food("Oats", 300, 0)], vec![])),
    )
    .await;
    it.connect().await;
    let done = it.act("link_move", json!({ "confirm": true })).await;
    assert_eq!(
        (
            &done["refused"]["food"],
            &done["refusedBecause"][0]["reason"]
        ),
        (&json!(1), &json!("A fast is running."))
    );
    it.on_phone.lock().unwrap().is_fasting = false;
    assert_eq!(
        it.act("link_move", json!({ "confirm": true })).await["added"]["food"],
        1
    );
}

#[tokio::test]
async fn the_choice_applies_everywhere_and_forgetting_deletes_the_copy() {
    let it = setup(on_phone(), Some(Data::default())).await;
    it.connect().await;
    it.view("home", json!({ "date": day(0) })).await;
    it.act(
        "coach_save",
        json!({ "thread": { "id": "a" }, "messages": [] }),
    )
    .await;
    let other = open(it.folder.path(), &it.computer);
    assert_eq!(other.kind(), DiaryKind::Phone);
    let mut changes = other.changes();
    it.act("link_use", json!({ "diary": "computer" })).await;
    assert_eq!(
        (it.current.kind(), other.kind()),
        (DiaryKind::Computer, DiaryKind::Computer)
    );
    tokio::time::timeout(Duration::from_secs(4), changes.recv())
        .await
        .expect("the other program is told")
        .unwrap();
    let state = good(other.view("state", json!({})).await);
    assert_eq!(
        (&state["diary"], &state["phone"]["name"]),
        (&json!("computer"), &json!("Test phone"))
    );
    assert_eq!(
        it.current
            .act("link_use", json!({ "phone": "Nobody" }))
            .await["ok"],
        false
    );
    it.act(
        "link_use",
        json!({ "diary": "phone", "phone": "test phone" }),
    )
    .await;
    assert_eq!(it.current.kind(), DiaryKind::Phone);

    it.act("link_forget", json!({})).await;
    drop((other, it.current));
    sleep(Duration::from_millis(2500)).await;
    let left = std::fs::read_dir(it.folder.path().join("phone-copy"))
        .unwrap()
        .count();
    assert_eq!(left, 0, "nothing of the phone's diary stays");
    let after = open(it.folder.path(), &it.computer);
    assert_eq!((after.kind(), after.chosen()), (DiaryKind::Computer, None));
    assert_eq!(
        after.act("link_use", json!({ "diary": "phone" })).await["error"],
        "not_paired"
    );
}

#[tokio::test]
async fn recent_weeks_are_read_ahead_quietly() {
    let mut old = on_phone();
    old.add_food(food("Stew", 400, 20));
    let mut it = setup(old, None).await;
    it.connect().await;
    it.view("home", json!({ "date": day(0) })).await;
    sleep(Duration::from_secs(20)).await;
    let calls = it.phone.take_calls();
    assert!(calls.len() < 70, "{} calls", calls.len());
    it.phone.lock().await;
    let home = it.view("home", json!({ "date": day(20) })).await;
    assert_eq!(
        (&home["calories"]["eaten"], home["updatedAt"].is_string()),
        (&json!(400), true)
    );
}

#[tokio::test]
async fn opening_never_waits_for_the_phone() {
    let it = setup(on_phone(), None).await;
    it.connect().await;
    it.view("home", json!({ "date": day(0) })).await;
    it.view("state", json!({})).await;
    sleep(Duration::from_millis(2300)).await;

    // The phone's address answers the door, and then says nothing.
    let silent = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
    let file = it.folder.path().join("phones.json");
    let mut saved: Value = serde_json::from_slice(&std::fs::read(&file).unwrap()).unwrap();
    saved["phones"][0]["address"] =
        json!({ "host": "127.0.0.1", "port": silent.local_addr().unwrap().port() });
    let folder = tempfile::tempdir().unwrap();
    std::fs::write(folder.path().join("phones.json"), saved.to_string()).unwrap();
    std::fs::create_dir(folder.path().join("phone-copy")).unwrap();
    for file in std::fs::read_dir(it.folder.path().join("phone-copy"))
        .unwrap()
        .flatten()
    {
        std::fs::copy(
            file.path(),
            folder.path().join("phone-copy").join(file.file_name()),
        )
        .unwrap();
    }
    let started = std::time::Instant::now();
    let current = open(folder.path(), &it.computer);
    for _ in 0..5 {
        good(current.view("state", json!({})).await);
        let home = good(current.view("home", json!({ "date": day(0) })).await);
        assert_eq!(
            (&home["calories"]["eaten"], home["updatedAt"].is_string()),
            (&json!(800), true)
        );
    }
    assert!(
        started.elapsed() < Duration::from_millis(500),
        "{:?}",
        started.elapsed()
    );
}
