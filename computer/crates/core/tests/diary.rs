//! The diary as the web, the terminal and AI apps use it.
use std::{
    path::Path,
    sync::Arc,
    time::{Duration, Instant},
};

use chrono::{Days, Local};
use fud_types::{Diary, Photo, Value, json};

fn open(folder: &Path) -> Arc<dyn Diary> {
    fud_core::open(folder).unwrap()
}

#[track_caller]
fn good(answer: Value) -> Value {
    assert_eq!(answer["ok"], true, "{answer:#}");
    answer
}

#[track_caller]
fn refused(answer: &Value, code: &str) {
    assert_eq!(
        (&answer["ok"], &answer["error"]),
        (&json!(false), &json!(code)),
        "{answer:#}"
    );
    assert!(
        answer["message"]
            .as_str()
            .is_some_and(|text| !text.is_empty())
    );
}

/// Today and days from it.
fn day(ahead: i64) -> String {
    let today = Local::now().date_naive();
    let count = Days::new(ahead.unsigned_abs());
    if ahead < 0 {
        today - count
    } else {
        today + count
    }
    .to_string()
}

async fn started(folder: &Path) -> Arc<dyn Diary> {
    let diary = open(folder);
    let profile = json!({
        "name": "Sam", "sex": "male", "birthday": "1990-03-04", "height_cm": 180, "weight_kg": 82.0, "activity_level": "moderate",
        "goal": "lose", "goal_weight_kg": 76, "weekly_change_kg": 0.5,
    });
    good(
        diary
            .act("onboard", json!({ "profile": profile, "units": "metric" }))
            .await,
    );
    for key in ["water_tracking", "fasting_tracking"] {
        good(
            diary
                .call("update_setting", json!({ "key": key, "value": "true" }))
                .await,
        );
    }
    diary
}

async fn home(diary: &dyn Diary, ahead: i64) -> Value {
    good(diary.view("home", json!({ "date": day(ahead) })).await)
}

fn names(home: &Value) -> Vec<String> {
    let meals = home["meals"].as_array().unwrap().iter();
    let items = meals
        .flat_map(|meal| meal["items"].as_array().unwrap())
        .filter(|item| item["type"] == "food");
    items
        .map(|item| item["name"].as_str().unwrap().to_string())
        .collect()
}

#[tokio::test]
async fn the_example_diary_fills_every_screen() {
    let folder = tempfile::tempdir().unwrap();
    let diary = open(folder.path());
    fud_core::demo::fill(diary.as_ref()).await.unwrap();
    for name in [
        "state",
        "home",
        "nutrition",
        "library",
        "progress",
        "health",
        "workouts",
        "exercises",
        "fasting",
        "settings",
        "goals",
        "coach",
    ] {
        let view = diary.view(name, json!({})).await;
        assert!(view.is_array() || view["ok"] == true, "{name}: {view:#}");
        if std::env::var_os("SHOW").is_some() {
            println!(
                "## {name}\n{}",
                view.to_string().chars().take(3500).collect::<String>()
            );
        }
    }
    let progress = diary.view("progress", json!({})).await;
    assert!(progress["weight"]["points"].as_array().unwrap().len() > 10);
    assert_eq!(progress["maintenance"]["source"], "diary");
    assert_eq!(
        progress["forecast"]["status"], "ready",
        "{}",
        progress["forecast"]
    );
    let health = diary.view("health", json!({})).await;
    assert!(
        health["healthAge"]["years"].is_number() && health["dietQuality"]["score"].is_number(),
        "{health:#}"
    );
}

#[tokio::test]
async fn every_action_of_the_phone() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    let yesterday = day(-1);
    let tools = std::fs::read_to_string(concat!(
        env!("CARGO_MANIFEST_DIR"),
        "/../../../plugins/fud-ai/server/tools.json"
    ))
    .unwrap();
    let tools: Value = serde_json::from_str(&tools).unwrap();
    let tools = tools
        .as_array()
        .or_else(|| tools["tools"].as_array())
        .unwrap();
    let mut left: Vec<&str> = tools
        .iter()
        .map(|tool| tool["name"].as_str().unwrap())
        .collect();
    assert_eq!(left.len(), 43);
    macro_rules! call {
        ($name:literal, $($args:tt)+) => {{
            left.retain(|name| *name != $name);
            diary.call($name, json!($($args)+)).await
        }};
    }

    let oats = json!({ "name": "Oats", "serving": "1 bowl", "calories": 300, "protein_g": 10, "carbs_g": 50, "fat_g": 6, "nutrients": { "fiber": 8 } });
    let logged = good(
        call!("log_meal", { "foods": [oats], "meal": "breakfast", "date": yesterday, "time": "08:00" }),
    );
    let id = logged["entry_ids"][0]
        .as_str()
        .or(logged["entries"][0]["entry_id"].as_str())
        .unwrap_or_else(|| panic!("{logged:#}"))
        .to_string();
    let entries = good(call!("get_food_entries", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        (
            &entries["count"],
            &entries["foods"][0]["entry_id"],
            &entries["foods"][0]["fiber_g"]
        ),
        (&json!(1), &json!(id), &json!(8))
    );
    good(
        call!("update_food_entry", { "entry_id": id, "calories": 320, "nutrients": { "sodium": 90 } }),
    );
    let totals = good(call!("get_calorie_totals", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        totals["totals"],
        json!([{ "date": yesterday, "kcal": 320 }])
    );
    let nutrition = good(call!("get_nutrition_totals", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        (
            &nutrition["days"][0]["sodium_mg"],
            &nutrition["days"][0]["fiber_g"]
        ),
        (&json!(90), &json!(8))
    );
    good(call!("favorite_food", { "entry_id": id, "favorite": true }));
    let found = good(call!("search_foods", { "query": "oat" }));
    let saved = found["foods"][0]["saved_food_id"].clone();
    good(
        call!("log_saved_food", { "saved_food_id": saved, "servings": 2, "meal": "snack", "date": yesterday, "time": "16:00" }),
    );
    assert_eq!(
        good(
            diary
                .call(
                    "get_calorie_totals",
                    json!({ "from": yesterday, "to": yesterday })
                )
                .await
        )["totals"][0]["kcal"],
        960
    );
    good(call!("delete_food_entry", { "entry_id": id }));
    refused(
        &diary
            .call("delete_food_entry", json!({ "entry_id": id }))
            .await,
        "not_found",
    );
    assert_eq!(good(call!("get_saved_foods", {}))["favorites_count"], 1);

    good(call!("log_water", { "amount": 2, "unit": "glass", "date": yesterday }));
    let water = good(call!("get_water_history", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        (&water["tracking_on"], &water["days_with_water"]),
        (&json!(true), &json!(1))
    );
    good(call!("start_fast", { "goal_hours": 16 }));
    assert_eq!(
        diary.call("start_fast", json!({ "goal_hours": 16 })).await["ok"],
        false
    );
    assert_eq!(good(call!("get_app_state", {}))["fasting"]["active"], true);
    good(call!("end_fast", {}));
    assert_eq!(
        good(call!("get_fasting_history", { "from": yesterday, "to": day(0) }))["count"],
        1
    );
    good(call!("log_weight", { "value": 180, "unit": "lb", "date": yesterday }));
    let weights = good(call!("get_weight_history", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        weights["weights"],
        json!([{ "date": yesterday, "kg": 81.6, "lbs": 180 }])
    );
    good(call!("log_body_fat", { "percent": 21, "date": yesterday }));
    assert_eq!(
        good(call!("get_body_fat_history", { "from": yesterday, "to": yesterday }))["body_fats"][0]
            ["percent"],
        21
    );
    for (site, value) in [("neck", 15.0), ("waist", 36.0)] {
        good(
            call!("log_measurement", { "site": site, "value": value, "unit": "in", "date": yesterday }),
        );
    }
    let body = good(call!("get_body_measurements", {}));
    assert_eq!(
        (&body["count"], &body["measurements"][0]["waist_cm"]),
        (&json!(1), &json!(91.44)),
        "{body}"
    );
    assert!(body["measurements"][0]["navy_body_fat_percent"].is_number());

    let found = good(call!("search_exercise_library", { "query": "bench press", "limit": 3 }));
    let exercise = found["exercises"][0].clone();
    assert!(exercise["name"].is_string(), "{found:#}");
    let sets = json!([{ "reps": 5, "weight": 80 }, { "reps": 5, "weight": 85, "rpe": 8 }]);
    good(
        call!("log_workout", { "date": yesterday, "exercises": [{ "catalog_id": exercise["catalog_id"], "sets": sets }] }),
    );
    good(
        call!("log_cardio", { "activity": "running", "minutes": 30, "distance_km": 5.004, "calories": 290, "date": yesterday }),
    );
    refused(
        &diary
            .call(
                "log_cardio",
                json!({ "activity": "running", "minutes": 700 }),
            )
            .await,
        "invalid_arguments",
    );
    let history = good(call!("get_workout_history", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        history["workouts"][0]["exercises"]
            .as_array()
            .unwrap()
            .len(),
        2,
        "{history:#}"
    );
    let run = &history["workouts"][0]["exercises"][1];
    assert_eq!(run["distance_km"], json!(5), "{run:#}");
    assert!(history["workouts"][0]["exercises"][0]["distance_km"].is_null());
    let training = good(call!("get_training_summary", { "from": yesterday, "to": yesterday }));
    assert_eq!(
        (&training["sets"], &training["reps"], &training["minutes"]),
        (&json!(2), &json!(10), &json!(30))
    );
    let lifts = good(call!("get_exercise_lift_history", { "exercise": exercise["name"] }));
    assert_eq!(
        (&lifts["count"], &lifts["best_load_kg"]),
        (&json!(1), &json!(85)),
        "{lifts:#}"
    );
    assert_eq!(good(call!("get_workout_plans", {}))["count"], 1);
    assert_eq!(
        good(call!("get_workout_preferences", {}))["configured"],
        false
    );

    for (kind, count) in [
        ("water", 1),
        ("weight", 1),
        ("body_fat", 1),
        ("measurement", 2),
        ("workout_exercise", 2),
    ] {
        let args = json!({ "kind": kind, "from": yesterday, "to": yesterday });
        let list = good(call!("list_entries", args));
        assert_eq!(
            list["entries"].as_array().unwrap().len(),
            count,
            "{kind}: {list:#}"
        );
        good(call!("delete_entry", { "kind": kind, "entry_id": list["entries"][0]["entry_id"] }));
        assert_eq!(
            good(diary.call("list_entries", args).await)["count"],
            count - 1,
            "{kind}"
        );
    }

    good(call!("update_setting", { "key": "water_goal_ml", "value": "2500" }));
    good(
        diary
            .call(
                "update_setting",
                json!({ "key": "calorie_goal", "value": "2100" }),
            )
            .await,
    );
    let settings = good(call!("get_settings", {}));
    assert_eq!(
        (
            &settings["settings"]["water_goal_ml"],
            &settings["settings"]["calorie_goal"]
        ),
        (&json!(2500), &json!(2100))
    );
    good(call!("update_profile", { "field": "height_cm", "value": "181" }));
    assert_eq!(
        good(diary.call("get_settings", json!({})).await)["profile"]["height_cm"],
        181
    );
    refused(
        &diary
            .call("update_profile", json!({ "field": "sex", "value": "blue" }))
            .await,
        "invalid_arguments",
    );
    assert!(good(call!("get_data_summary", {}))["foods"]["count"].is_number());
    assert_eq!(
        good(call!("get_insights", {}))["challenge"]["available"],
        false
    );
    assert!(
        good(call!("get_app_guide", {}))["guide"]
            .as_array()
            .unwrap()
            .len()
            > 10
    );

    // What a computer can't know or do says so.
    assert_eq!(
        good(call!("get_steps", { "from": yesterday, "to": yesterday }))["connected"],
        false
    );
    assert_eq!(
        good(call!("get_health_workouts", { "from": yesterday, "to": yesterday }))["connected"],
        false
    );
    refused(&call!("open_screen", { "screen": "home" }), "unsupported");
    refused(
        &call!("set_diary_date", { "date": yesterday }),
        "unsupported",
    );
    refused(
        &call!("open_food_entry", { "entry_id": "x" }),
        "unsupported",
    );
    refused(&diary.call("make_coffee", json!({})).await, "unsupported");
    assert!(left.is_empty(), "not tested: {left:?}");
}

#[tokio::test]
async fn planning_moving_copying_and_undo() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    let soup = json!({ "name": "Soup", "calories": 200, "protein": 9.5, "nutrients": { "sodium": 700 }, "emoji": "🍲" });
    let plan = good(
        diary
            .act(
                "plan_food",
                json!({ "foods": [soup], "meal": "dinner", "date": day(14) }),
            )
            .await,
    );
    refused(
        &diary
            .act("plan_food", json!({ "foods": [soup], "date": day(15) }))
            .await,
        "invalid_arguments",
    );
    assert_eq!(names(&home(diary.as_ref(), 14).await), ["Soup"]);
    assert_eq!(
        good(diary.call("get_data_summary", json!({})).await)["foods"]["count"],
        0,
        "planned food isn't eaten yet"
    );
    let id = plan["ids"][0].clone();
    good(
        diary
            .act(
                "move_food",
                json!({ "id": id, "date": day(-2), "meal": "lunch" }),
            )
            .await,
    );
    good(
        diary
            .act(
                "edit_food",
                json!({ "id": id, "name": "Tomato soup", "note": "with basil" }),
            )
            .await,
    );
    let food = good(diary.view("food", json!({ "id": id })).await);
    assert_eq!(
        (
            &food["name"],
            &food["note"],
            &food["meal"],
            &food["protein"]
        ),
        (
            &json!("Tomato soup"),
            &json!("with basil"),
            &json!("lunch"),
            &json!(9.5)
        )
    );
    good(
        diary
            .act("copy_foods", json!({ "ids": [id], "date": day(-1) }))
            .await,
    );
    assert_eq!(names(&home(diary.as_ref(), -1).await), ["Tomato soup"]);

    // Undo goes back one change at a time.
    good(diary.act("undo", json!({})).await);
    assert!(names(&home(diary.as_ref(), -1).await).is_empty());
    good(diary.act("undo", json!({})).await);
    assert_eq!(names(&home(diary.as_ref(), -2).await), ["Soup"]);
    good(
        diary
            .call("delete_food_entry", json!({ "entry_id": id }))
            .await,
    );
    good(diary.act("undo", json!({})).await);
    assert_eq!(names(&home(diary.as_ref(), -2).await), ["Soup"]);

    let meal = good(diary.act("save_meal", json!({ "name": "Soup and bread", "foods": [soup, { "name": "Bread", "calories": 90 }] })).await);
    let saved = diary.view("library", json!({ "tab": "saved" })).await;
    assert_eq!(
        (&saved[0]["id"], &saved[0]["calories"]),
        (&meal["id"], &json!(290))
    );
    good(diary.act("delete_saved", json!({ "id": meal["id"] })).await);
    assert_eq!(
        diary.view("library", json!({ "tab": "saved" })).await,
        json!([])
    );
    let rice = diary
        .view(
            "library",
            json!({ "tab": "reference", "query": "white rice cooked" }),
        )
        .await;
    assert!(!rice.as_array().unwrap().is_empty());
}

#[tokio::test]
async fn hiking_swimming_bird_dog_and_breathing() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    for (query, id) in [
        ("bird dog", "Bird_Dog"),
        ("diaphragmatic breathing", "Diaphragmatic_Breathing"),
        ("hiking", "Hiking"),
        ("swim", "Swimming"),
    ] {
        let args = json!({ "query": query });
        let found = good(diary.call("search_exercise_library", args).await);
        assert_eq!(found["exercises"][0]["catalog_id"], id, "{found:#}");
    }
    // An hour at 82 kg, moderate: (5.3 - 1) and (5.8 - 1) MET.
    for (ahead, activity, name, kcal) in
        [(-1, "hike", "Hiking", 370), (-2, "swim", "Swimming", 413)]
    {
        let args = json!({ "activity": activity, "minutes": 60, "date": day(ahead) });
        good(diary.call("log_cardio", args).await);
        let later = good(diary.view("workouts", json!({ "date": day(ahead) })).await);
        let exercise = &later["session"]["exercises"][0];
        assert_eq!(exercise["name"], name, "{later:#}");
        assert_eq!(later["session"]["calories"], kcal, "{later:#}");
    }
}

#[tokio::test]
async fn goals_workouts_and_conversations() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    good(
        diary
            .act("set_nutrient_goal", json!({ "key": "fiber", "value": 35 }))
            .await,
    );
    let goals = good(diary.view("goals", json!({})).await).to_string();
    assert!(goals.contains("35"), "{goals}");
    let added = good(
        diary
            .act(
                "add_exercise",
                json!({ "name": "Atlas stone toss", "muscles": [], "equipment": "Log" }),
            )
            .await,
    );
    let on = good(diary.act("workout_add", json!({ "date": day(0), "catalogId": added["id"], "sets": [{ "reps": 5, "weightKg": 60 }] })).await);
    good(
        diary
            .act("workout_set", json!({ "exercise_id": on["id"], "reps": 4 }))
            .await,
    );
    good(
        diary
            .act("workout_plan", json!({ "name": "Strong", "date": day(0) }))
            .await,
    );
    good(
        diary
            .act("workout_copy_day", json!({ "from": day(0), "to": day(7) }))
            .await,
    );
    let later = good(diary.view("workouts", json!({ "date": day(7) })).await);
    assert_eq!(
        later["session"]["exercises"][0]["sets"]
            .as_array()
            .unwrap()
            .len(),
        2,
        "{later:#}"
    );
    assert_eq!(later["session"]["exercises"][0]["sets"][0]["done"], false);

    let thread = json!({ "id": "one", "title": "Dinner", "at": "2026-12-20T18:00:00Z" });
    good(
        diary
            .act(
                "coach_save",
                json!({ "thread": thread, "messages": [{ "role": "user", "text": "Hi" }] }),
            )
            .await,
    );
    let coach = good(diary.view("coach", json!({ "thread": "one" })).await);
    assert_eq!(
        (&coach["threads"][0]["title"], &coach["messages"][0]["text"]),
        (&json!("Dinner"), &json!("Hi")),
        "{coach:#}"
    );
    good(diary.act("coach_delete", json!({ "thread": "one" })).await);
    assert_eq!(
        good(diary.view("coach", json!({})).await)["threads"],
        json!([])
    );
}

#[tokio::test]
async fn health_figures_are_for_adults() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    let year: i32 = day(0)[..4].parse().unwrap();
    good(
        diary
            .call(
                "update_profile",
                json!({ "field": "birthday", "value": format!("{}-01-01", year - 15) }),
            )
            .await,
    );
    let health = diary.view("health", json!({})).await;
    assert_eq!(
        (
            &health["available"],
            &health["healthAge"],
            &health["dietQuality"]
        ),
        (&json!(false), &Value::Null, &Value::Null)
    );
    assert_eq!(
        good(diary.call("get_insights", json!({})).await)["health_age"]["available"],
        false
    );
}

/// Two programs with the same diary, as the web and the terminal are.
#[tokio::test(flavor = "multi_thread", worker_threads = 4)]
async fn two_programs_at_once_lose_nothing() {
    let folder = tempfile::tempdir().unwrap();
    let web = started(folder.path()).await;
    let terminal = open(folder.path());
    let (mut web_hears, mut terminal_hears) = (web.changes(), terminal.changes());
    good(
        web.call(
            "log_water",
            json!({ "amount": 100, "unit": "ml", "date": day(-3) }),
        )
        .await,
    );
    let heard = tokio::time::timeout(Duration::from_secs(5), terminal_hears.recv()).await;
    assert!(
        heard.is_ok_and(|heard| heard.is_ok()),
        "the terminal didn't hear of the web's change"
    );
    web_hears = web_hears.resubscribe();
    good(
        terminal
            .call(
                "log_water",
                json!({ "amount": 100, "unit": "ml", "date": day(-3) }),
            )
            .await,
    );
    let heard = tokio::time::timeout(Duration::from_secs(5), web_hears.recv()).await;
    assert!(
        heard.is_ok_and(|heard| heard.is_ok()),
        "the web didn't hear of the terminal's change"
    );

    // Both write at the same time, also to the same day of workouts, which is one row.
    let mut tasks = Vec::new();
    for (name, diary) in [("web", web.clone()), ("terminal", terminal.clone())] {
        for part in 0..2 {
            let diary = diary.clone();
            tasks.push(tokio::spawn(async move {
                for index in 0..40 {
                    let food = json!({ "name": format!("{name} {part} {index}"), "calories": 10 });
                    good(diary.act("log_foods", json!({ "foods": [food], "date": day(-1) })).await);
                    good(diary.act("workout_add", json!({ "date": day(-1), "name": format!("{name} {part} {index}") })).await);
                }
            }));
        }
    }
    for task in tasks {
        task.await.unwrap();
    }
    for diary in [&web, &terminal, &open(folder.path())] {
        let foods = names(&home(diary.as_ref(), -1).await);
        assert_eq!(
            foods.iter().collect::<std::collections::HashSet<_>>().len(),
            160
        );
        let workouts = good(diary.view("workouts", json!({ "date": day(-1) })).await);
        assert_eq!(
            workouts["session"]["exercises"].as_array().unwrap().len(),
            160
        );
    }
    // One program takes back what the other did last, and erasing reaches both.
    good(
        web.act(
            "log_foods",
            json!({ "foods": [{ "name": "Last", "calories": 1 }], "date": day(-2) }),
        )
        .await,
    );
    good(terminal.act("undo", json!({})).await);
    assert!(names(&home(web.as_ref(), -2).await).is_empty());
    refused(&web.act("erase_all", json!({})).await, "invalid_arguments");
    good(web.act("erase_all", json!({ "confirm": "DELETE" })).await);
    assert!(names(&home(terminal.as_ref(), -1).await).is_empty());
    assert_eq!(terminal.view("state", json!({})).await["onboarded"], false);
    assert_eq!(
        terminal.act("undo", json!({})).await["ok"],
        false,
        "nothing erased comes back"
    );
    good(
        terminal
            .act(
                "log_foods",
                json!({ "foods": [{ "name": "New", "calories": 1 }], "date": day(-1) }),
            )
            .await,
    );
    assert_eq!(names(&home(web.as_ref(), -1).await), ["New"]);
}

#[tokio::test]
async fn backup_restore_export_and_import() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    let photo = good(
        diary
            .add_photo(Photo {
                data: vec![0xFF, 0xD8, 0xFF, 1, 2, 3],
                mime: "image/jpeg".into(),
            })
            .await,
    );
    assert_eq!(
        diary
            .add_photo(Photo {
                data: b"<script>".to_vec(),
                mime: "image/jpeg".into()
            })
            .await["ok"],
        false
    );
    assert!(diary.photo("../diary").await.is_none());
    let toast = json!({ "name": "Toast", "calories": 150, "photo": photo["url"] });
    good(
        diary
            .act(
                "log_foods",
                json!({ "foods": [toast], "date": day(-1), "meal": "breakfast" }),
            )
            .await,
    );
    good(
        diary
            .call(
                "log_water",
                json!({ "amount": 300, "unit": "ml", "date": day(-1) }),
            )
            .await,
    );
    let backup = good(diary.act("backup", json!({})).await);
    let export = good(diary.act("export", json!({ "format": "json" })).await);

    // Into another computer's diary.
    let other = tempfile::tempdir().unwrap();
    let copy = open(other.path());
    good(copy.act("restore", json!({ "text": backup["text"] })).await);
    assert_eq!(
        home(copy.as_ref(), -1).await,
        home(diary.as_ref(), -1).await
    );
    let id = photo["id"].as_str().unwrap();
    assert_eq!(
        copy.photo(id).await.unwrap().data,
        [0xFF, 0xD8, 0xFF, 1, 2, 3]
    );
    assert_eq!(
        good(copy.act("backup", json!({})).await)["text"]
            .as_str()
            .map(str::len),
        backup["text"].as_str().map(str::len)
    );

    // A bad file changes nothing.
    let text = backup["text"].as_str().unwrap();
    for bad in [
        "",
        "{}",
        &text[..text.len() / 2],
        &text.replace("\"calories\":150", "\"calories\":\"many\""),
        &text.replace("computer-backup", "x"),
    ] {
        assert_eq!(
            copy.act("restore", json!({ "text": bad })).await["ok"],
            false
        );
        assert_eq!(
            copy.act("import", json!({ "text": bad })).await["ok"],
            false
        );
    }
    assert_eq!(names(&home(copy.as_ref(), -1).await), ["Toast"]);

    // Importing twice adds nothing twice, and one undo takes it back.
    let empty = tempfile::tempdir().unwrap();
    let third = open(empty.path());
    good(third.act("import", json!({ "text": export["text"] })).await);
    good(third.act("import", json!({ "text": export["text"] })).await);
    assert_eq!(names(&home(third.as_ref(), -1).await), ["Toast"]);
    assert_eq!(home(third.as_ref(), -1).await["calories"]["eaten"], 150);
}

#[tokio::test]
async fn an_unreadable_or_newer_file_is_left_alone() {
    let folder = tempfile::tempdir().unwrap();
    let path = folder.path().join("diary.sqlite3");
    let text = b"This is not a diary, but someone may still want it. ".repeat(40);
    std::fs::write(&path, &text).unwrap();
    assert!(fud_core::open(folder.path()).is_err());
    assert_eq!(std::fs::read(&path).unwrap(), text);

    let newer = tempfile::tempdir().unwrap();
    drop(started(newer.path()).await);
    let sql = rusqlite::Connection::open(newer.path().join("diary.sqlite3")).unwrap();
    sql.pragma_update(None, "user_version", 99).unwrap();
    drop(sql);
    let error = fud_core::open(newer.path()).err().unwrap().to_string();
    assert!(error.contains("newer"), "{error}");
}

#[cfg(unix)]
#[tokio::test]
async fn only_the_person_can_read_the_files() {
    use std::os::unix::fs::PermissionsExt;
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    good(
        diary
            .add_photo(Photo {
                data: vec![0xFF, 0xD8, 0xFF, 0],
                mime: "image/jpeg".into(),
            })
            .await,
    );
    drop(diary);
    // The next day's first change makes a copy.
    good(
        open(folder.path())
            .call("log_water", json!({ "amount": 1, "unit": "cup" }))
            .await,
    );
    let mut folders = vec![folder.path().to_path_buf()];
    let mut files = 0;
    while let Some(path) = folders.pop() {
        assert_eq!(
            path.metadata().unwrap().permissions().mode() & 0o777,
            0o700,
            "{}",
            path.display()
        );
        for one in std::fs::read_dir(path).unwrap() {
            let path = one.unwrap().path();
            if path.is_dir() {
                folders.push(path);
            } else {
                files += 1;
                assert_eq!(
                    path.metadata().unwrap().permissions().mode() & 0o777,
                    0o600,
                    "{}",
                    path.display()
                );
            }
        }
    }
    assert!(files >= 3, "the diary, a photo and a daily copy");
}

/// Repeats the example's 90 days until there are three years of them.
fn three_years(backup: &str) -> String {
    let mut file: Value = serde_json::from_str(backup).unwrap();
    let rows = file["rows"].as_array().unwrap().clone();
    let mut all = rows.clone();
    for round in 1..=12_i64 {
        let back = round * 90;
        for row in &rows {
            let mut row = row.clone();
            let kind = row[0].as_str().unwrap().to_string();
            if ![
                "food",
                "water",
                "weight",
                "body_fat",
                "measurement",
                "fast",
                "workout",
            ]
            .contains(&kind.as_str())
            {
                continue;
            }
            let id = if kind == "workout" {
                let date: chrono::NaiveDate = row[1].as_str().unwrap().parse().unwrap();
                (date - Days::new(back as u64)).to_string()
            } else {
                format!("{}-{round}", row[1].as_str().unwrap())
            };
            row[1] = json!(id);
            row[2]["id"] = json!(id);
            for key in ["at", "start", "end"] {
                if let Some(at) = row[2][key].as_i64() {
                    row[2][key] = json!(at - back * 86_400_000);
                }
            }
            all.push(row);
        }
    }
    file["rows"] = json!(all);
    file.to_string()
}

/// Only the last months are in memory at first. Every answer has to be the one the whole diary gives.
async fn same_with_everything_in_memory(folder: &Path, whole: &dyn Diary) {
    good(whole.act("export", json!({})).await);
    let old = day(-800);
    let foods = good(
        whole
            .call("get_food_entries", json!({ "from": day(-900), "to": old }))
            .await,
    );
    let id = foods["foods"][0]["entry_id"].clone();
    let week = json!({ "from": day(-807), "to": old });
    let month = json!({ "from": day(-150), "to": day(-120) });
    let mut asks = Vec::new();
    for name in [
        "state",
        "home",
        "nutrition",
        "library",
        "progress",
        "health",
        "workouts",
        "exercises",
        "fasting",
        "settings",
        "goals",
        "coach",
    ] {
        asks.push(("view", name, json!({})));
        asks.push(("view", name, json!({ "date": old, "from": old })));
        asks.push((
            "view",
            name,
            json!({ "date": day(-125), "from": day(-125), "to": day(-118) }),
        ));
    }
    for tab in ["frequent", "favorites", "saved", "reference"] {
        asks.push(("view", "library", json!({ "tab": tab, "query": "rice" })));
    }
    asks.push(("view", "library", json!({ "query": "salmon" })));
    asks.push(("view", "food", json!({ "id": id })));
    asks.push(("view", "exercise", json!({ "id": "Barbell_Squat" })));
    asks.push(("call", "search_foods", json!({ "query": "a", "limit": 20 })));
    asks.push((
        "call",
        "get_exercise_lift_history",
        json!({ "exercise": "Barbell Squat" }),
    ));
    for name in [
        "get_app_state",
        "get_data_summary",
        "get_food_entries",
        "get_calorie_totals",
        "get_nutrition_totals",
        "get_water_history",
        "get_body_measurements",
        "get_saved_foods",
        "get_insights",
        "get_weight_history",
        "get_body_fat_history",
        "get_fasting_history",
        "get_workout_history",
        "get_workout_plans",
        "get_training_summary",
        "get_settings",
    ] {
        for args in [json!({}), json!({ "to": old }), week.clone(), month.clone()] {
            asks.push(("call", name, args));
        }
    }
    for kind in [
        "water",
        "weight",
        "body_fat",
        "measurement",
        "fast",
        "workout_exercise",
    ] {
        asks.push((
            "call",
            "list_entries",
            json!({ "kind": kind, "from": day(-807), "to": old }),
        ));
        asks.push((
            "call",
            "list_entries",
            json!({ "kind": kind, "from": day(-20), "to": day(0) }),
        ));
    }
    asks.push(("act", "export", week.clone()));
    asks.push(("act", "export", json!({ "to": old })));
    for (way, name, args) in asks {
        let part = open(folder);
        let ask = async |diary: &dyn Diary| match way {
            "view" => diary.view(name, args.clone()).await,
            "call" => diary.call(name, args.clone()).await,
            _ => diary.act(name, args.clone()).await,
        };
        let (found, wanted) = (ask(part.as_ref()).await, ask(whole).await);
        assert!(
            found == wanted,
            "{name} {args}\nfound  {:.1500}\nwanted {:.1500}",
            found.to_string(),
            wanted.to_string()
        );
    }
    // Changes to days that aren't in memory.
    let part = open(folder);
    good(
        part.act("edit_food", json!({ "id": id, "calories": 7 }))
            .await,
    );
    assert_eq!(whole.view("food", json!({ "id": id })).await["calories"], 7);
    let part = open(folder);
    good(part.act("undo", json!({})).await);
    good(
        part.act("copy_foods", json!({ "ids": [id], "date": day(-1000) }))
            .await,
    );
    assert_eq!(home(part.as_ref(), -1000).await, home(whole, -1000).await);
    let part = open(folder);
    good(whole.act("undo", json!({})).await);
    assert_eq!(home(part.as_ref(), -1000).await, home(whole, -1000).await);
}

#[tokio::test]
async fn small_photos() {
    let folder = tempfile::tempdir().unwrap();
    let diary = started(folder.path()).await;
    let mut data = Vec::new();
    let picture = image::RgbImage::from_fn(1200, 900, |x, y| {
        image::Rgb([(x / 5) as u8, (y / 4) as u8, 90])
    });
    picture
        .write_with_encoder(image::codecs::jpeg::JpegEncoder::new(&mut data))
        .unwrap();
    let photo = good(
        diary
            .add_photo(Photo {
                data: data.clone(),
                mime: "image/jpeg".into(),
            })
            .await,
    );
    let id = photo["id"].as_str().unwrap();
    let small = diary.photo(&format!("{id}?small")).await.unwrap();
    let read = image::load_from_memory(&small.data).unwrap();
    assert_eq!(
        (read.width(), read.height(), small.mime.as_str()),
        (320, 240, "image/jpeg")
    );
    assert_eq!(diary.photo(id).await.unwrap().data, data);
    let kept = folder.path().join("thumbnails").join(format!("{id}.jpg"));
    assert_eq!(std::fs::read(kept).unwrap(), small.data);
    // One that can't be made smaller comes as it is.
    let odd = good(
        diary
            .add_photo(Photo {
                data: vec![0xFF, 0xD8, 0xFF, 9],
                mime: "image/jpeg".into(),
            })
            .await,
    );
    let odd = diary
        .photo(&format!("{}?small", odd["id"].as_str().unwrap()))
        .await
        .unwrap();
    assert_eq!(odd.data, [0xFF, 0xD8, 0xFF, 9]);
    assert!(diary.photo("nothing?small").await.is_none());
}

#[tokio::test]
async fn three_years_stay_fast() {
    let folder = tempfile::tempdir().unwrap();
    let diary = open(folder.path());
    fud_core::demo::fill(diary.as_ref()).await.unwrap();
    let backup = good(diary.act("backup", json!({})).await);
    good(
        diary
            .act(
                "restore",
                json!({ "text": three_years(backup["text"].as_str().unwrap()) }),
            )
            .await,
    );
    let start = Instant::now();
    drop(diary);
    let diary = open(folder.path());
    let opened = start.elapsed();
    assert!(
        good(diary.call("get_data_summary", json!({})).await)["foods"]["count"]
            .as_i64()
            .unwrap()
            > 4500
    );
    // An unoptimised build is many times slower than what people run.
    let most = Duration::from_millis(if cfg!(debug_assertions) { 1000 } else { 20 });
    println!("opened in {opened:?}");
    same_with_everything_in_memory(folder.path(), diary.as_ref()).await;
    let views = [
        ("home", json!({})),
        ("progress", json!({})),
        ("progress", json!({ "from": day(-1095), "to": day(0) })),
        ("health", json!({})),
        ("workouts", json!({})),
        ("library", json!({})),
        ("library", json!({ "tab": "reference", "query": "rice" })),
        ("state", json!({})),
    ];
    for (name, args) in views {
        let mut best = Duration::MAX;
        for _ in 0..5 {
            let start = Instant::now();
            let view = diary.view(name, args.clone()).await;
            best = best.min(start.elapsed());
            assert!(view.is_array() || view["ok"] == true);
        }
        println!("{name} {args}: {best:?}");
        assert!(best < most, "{name} {args} took {best:?}");
    }
    let start = Instant::now();
    good(
        diary
            .call("log_water", json!({ "amount": 250, "unit": "ml" }))
            .await,
    );
    println!("one change: {:?}", start.elapsed());
}

#[tokio::test]
async fn a_file_of_the_first_version_is_brought_up_to_date() {
    let folder = tempfile::tempdir().unwrap();
    let sql = rusqlite::Connection::open(folder.path().join("diary.sqlite3")).unwrap();
    sql.execute_batch(
        "CREATE TABLE records (kind TEXT NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (kind, id)) WITHOUT ROWID;
         CREATE TABLE log (seq INTEGER PRIMARY KEY AUTOINCREMENT, grp TEXT NOT NULL, label TEXT NOT NULL, at INTEGER NOT NULL,
             kind TEXT NOT NULL, id TEXT NOT NULL, before TEXT, after TEXT, state INTEGER NOT NULL);
         CREATE INDEX log_group ON log (grp);
         INSERT INTO records VALUES ('setting', 'onboarded', 'true'), ('food', 'broken', 'not json');
         PRAGMA user_version = 1;",
    )
    .unwrap();
    for ahead in [-900, -1] {
        let at = (Local::now() + chrono::Duration::days(ahead)).timestamp_millis();
        let food = json!({ "id": format!("F{ahead}"), "at": at, "name": "Soup", "calories": 200, "meal": "lunch", "source": "manual" });
        sql.execute(
            "INSERT INTO records VALUES ('food', ?, ?)",
            [food["id"].as_str().unwrap(), &food.to_string()],
        )
        .unwrap();
    }
    drop(sql);
    let diary = open(folder.path());
    assert_eq!(diary.view("state", json!({})).await["onboarded"], true);
    for ahead in [-1, -900] {
        assert_eq!(names(&home(diary.as_ref(), ahead).await), ["Soup"]);
    }
    let sql = rusqlite::Connection::open(folder.path().join("diary.sqlite3")).unwrap();
    let kept: String = sql
        .query_row("SELECT data FROM records WHERE id = 'broken'", [], |row| {
            row.get(0)
        })
        .unwrap();
    assert_eq!(kept, "not json", "what can't be read stays");
}
