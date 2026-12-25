//! A made-up person's last 90 days, for tests and screenshots.
use chrono::{Duration, Local, NaiveDate, NaiveTime};
use fud_types::{Diary, Value, json};

/// Name, emoji, kcal, protein, carbs, fat, grams, unit, amount, fiber, sugar, saturated fat, sodium.
type Dish = (
    &'static str,
    &'static str,
    f64,
    f64,
    f64,
    f64,
    f64,
    &'static str,
    f64,
    f64,
    f64,
    f64,
    f64,
);

const BREAKFASTS: [Dish; 6] = [
    (
        "Oatmeal with blueberries",
        "🥣",
        342.0,
        12.4,
        58.0,
        7.2,
        310.0,
        "bowl",
        1.0,
        8.4,
        12.1,
        1.3,
        120.0,
    ),
    (
        "Scrambled eggs on sourdough",
        "🍳",
        418.0,
        24.6,
        32.0,
        21.0,
        220.0,
        "plate",
        1.0,
        2.6,
        3.2,
        6.4,
        640.0,
    ),
    (
        "Greek yogurt with granola",
        "🥛",
        324.0,
        21.0,
        38.0,
        9.4,
        260.0,
        "bowl",
        1.0,
        4.1,
        17.0,
        3.0,
        95.0,
    ),
    (
        "Avocado toast",
        "🥑",
        366.0,
        10.2,
        36.0,
        20.4,
        190.0,
        "slices",
        2.0,
        9.8,
        3.1,
        3.2,
        480.0,
    ),
    (
        "Banana pancakes",
        "🥞",
        402.0,
        14.0,
        60.0,
        11.6,
        240.0,
        "pancakes",
        3.0,
        4.6,
        19.5,
        3.4,
        410.0,
    ),
    (
        "Croissant and latte",
        "🥐",
        398.0,
        12.8,
        42.0,
        19.8,
        330.0,
        "serving",
        1.0,
        1.9,
        14.8,
        11.2,
        390.0,
    ),
];
const LUNCHES: [Dish; 7] = [
    (
        "Chicken burrito bowl",
        "🌯",
        624.0,
        42.0,
        68.0,
        19.5,
        480.0,
        "bowl",
        1.0,
        12.6,
        5.4,
        5.1,
        980.0,
    ),
    (
        "Lentil soup with bread",
        "🍲",
        466.0,
        23.0,
        74.0,
        8.4,
        460.0,
        "bowl",
        1.0,
        16.2,
        7.8,
        1.4,
        860.0,
    ),
    (
        "Salmon poke bowl",
        "🍣",
        588.0,
        36.4,
        66.0,
        18.2,
        430.0,
        "bowl",
        1.0,
        6.2,
        8.8,
        3.1,
        1040.0,
    ),
    (
        "Turkey sandwich",
        "🥪",
        472.0,
        31.0,
        46.0,
        17.4,
        270.0,
        "sandwich",
        1.0,
        5.2,
        6.4,
        4.2,
        1120.0,
    ),
    (
        "Quinoa salad with feta",
        "🥗",
        438.0,
        16.8,
        48.0,
        19.6,
        340.0,
        "plate",
        1.0,
        8.2,
        6.6,
        5.4,
        610.0,
    ),
    (
        "Chickpea curry with rice",
        "🍛",
        612.0,
        19.2,
        92.0,
        17.8,
        490.0,
        "plate",
        1.0,
        13.4,
        10.2,
        6.8,
        760.0,
    ),
    (
        "Tomato and mozzarella panini",
        "🍅",
        518.0,
        24.4,
        52.0,
        23.0,
        260.0,
        "sandwich",
        1.0,
        4.4,
        6.0,
        10.6,
        940.0,
    ),
];
const DINNERS: [Dish; 7] = [
    (
        "Grilled chicken with vegetables",
        "🍗",
        542.0,
        52.0,
        34.0,
        20.6,
        460.0,
        "plate",
        1.0,
        8.8,
        9.4,
        4.0,
        720.0,
    ),
    (
        "Spaghetti bolognese",
        "🍝",
        684.0,
        36.0,
        82.0,
        22.8,
        480.0,
        "plate",
        1.0,
        7.4,
        11.2,
        7.6,
        890.0,
    ),
    (
        "Beef stir fry with noodles",
        "🍜",
        648.0,
        38.6,
        70.0,
        22.4,
        450.0,
        "bowl",
        1.0,
        6.4,
        9.6,
        5.8,
        1240.0,
    ),
    (
        "Baked cod with potatoes",
        "🐟",
        486.0,
        41.0,
        48.0,
        13.2,
        470.0,
        "plate",
        1.0,
        6.8,
        4.2,
        2.4,
        560.0,
    ),
    (
        "Margherita pizza",
        "🍕",
        762.0,
        31.4,
        94.0,
        27.6,
        320.0,
        "slices",
        3.0,
        5.6,
        9.8,
        12.4,
        1480.0,
    ),
    (
        "Tofu and broccoli with rice",
        "🥦",
        512.0,
        27.8,
        62.0,
        17.0,
        440.0,
        "bowl",
        1.0,
        8.6,
        5.8,
        2.6,
        780.0,
    ),
    (
        "Homemade burger with salad",
        "🍔",
        694.0,
        39.2,
        48.0,
        37.0,
        390.0,
        "burger",
        1.0,
        5.4,
        8.2,
        13.6,
        980.0,
    ),
];
const SNACKS: [Dish; 7] = [
    (
        "Apple", "🍎", 95.0, 0.5, 25.0, 0.3, 182.0, "apple", 1.0, 4.4, 18.9, 0.1, 2.0,
    ),
    (
        "Almonds", "🥜", 174.0, 6.4, 6.5, 15.0, 30.0, "handful", 1.0, 3.8, 1.3, 1.1, 1.0,
    ),
    (
        "Protein bar",
        "🍫",
        212.0,
        20.0,
        21.0,
        7.4,
        60.0,
        "bar",
        1.0,
        6.2,
        3.8,
        3.2,
        190.0,
    ),
    (
        "Cottage cheese with berries",
        "🫐",
        158.0,
        19.4,
        14.0,
        3.2,
        210.0,
        "bowl",
        1.0,
        2.2,
        10.8,
        1.6,
        420.0,
    ),
    (
        "Flat white",
        "☕️",
        118.0,
        7.0,
        9.8,
        5.6,
        220.0,
        "cup",
        1.0,
        0.0,
        9.4,
        3.4,
        95.0,
    ),
    (
        "Hummus with carrots",
        "🥕",
        186.0,
        6.2,
        21.0,
        9.2,
        160.0,
        "serving",
        1.0,
        7.0,
        6.4,
        1.2,
        340.0,
    ),
    (
        "Dark chocolate",
        "🍫",
        170.0,
        2.2,
        13.0,
        12.4,
        30.0,
        "pieces",
        3.0,
        3.2,
        7.2,
        7.0,
        6.0,
    ),
];
/// Library id, sets, reps and kg to start with.
const LIFTS: [&[(&str, usize, i64, f64)]; 3] = [
    &[
        ("Barbell_Bench_Press_-_Medium_Grip", 3, 8, 60.0),
        ("Dumbbell_Shoulder_Press", 3, 10, 16.0),
        ("Triceps_Pushdown", 3, 12, 25.0),
    ],
    &[
        ("Barbell_Squat", 4, 6, 80.0),
        ("Romanian_Deadlift", 3, 8, 70.0),
        ("Standing_Calf_Raises", 3, 15, 40.0),
    ],
    &[
        ("Bent_Over_Barbell_Row", 3, 8, 55.0),
        ("Wide-Grip_Lat_Pulldown", 3, 10, 50.0),
        ("Barbell_Curl", 3, 10, 27.5),
    ],
];

/// The same numbers every time, from 0 up to 1.
struct Dice(u64);
impl Dice {
    fn roll(&mut self) -> f64 {
        self.0 = self
            .0
            .wrapping_mul(6_364_136_223_846_793_005)
            .wrapping_add(1_442_695_040_888_963_407);
        (self.0 >> 40) as f64 / (1_u64 << 24) as f64
    }

    fn pick<T: Copy>(&mut self, list: &[T]) -> T {
        list[(self.roll() * list.len() as f64) as usize % list.len()]
    }
}

fn check(answer: &Value) -> anyhow::Result<()> {
    if answer["ok"] == false {
        anyhow::bail!(
            "{}",
            answer["message"]
                .as_str()
                .unwrap_or("The example diary couldn't be filled.")
        );
    }
    Ok(())
}

fn food(dish: Dish, share: f64) -> Value {
    let (
        name,
        emoji,
        kcal,
        protein,
        carbs,
        fat,
        grams,
        unit,
        amount,
        fiber,
        sugar,
        saturated,
        sodium,
    ) = dish;
    let some = |value: f64| (value * share * 10.0).round() / 10.0;
    json!({
        "name": name, "emoji": emoji, "calories": (kcal * share).round(), "protein": some(protein), "carbs": some(carbs), "fat": some(fat),
        "grams": some(grams), "serving": { "amount": (amount * share * 100.0).round() / 100.0, "unit": unit },
        "nutrients": {
            "fiber": some(fiber), "sugar": some(sugar), "addedSugar": some(sugar * 0.25), "saturatedFat": some(saturated), "sodium": some(sodium),
            "potassium": some(kcal * 1.4), "calcium": some(kcal * 0.38), "iron": some(kcal * 0.006), "magnesium": some(kcal * 0.15),
            "zinc": some(kcal * 0.005), "vitaminC": some(kcal * 0.04), "vitaminA": some(kcal * 0.36), "folate": some(kcal * 0.16),
        },
    })
}

/// Fills an empty diary with 90 days ending today.
pub async fn fill(diary: &dyn Diary) -> anyhow::Result<()> {
    let now = Local::now();
    let today = now.date_naive();
    let mut dice = Dice(42);
    check(
        &diary
            .act("onboard", json!({
                "profile": {
                    "name": "Sam", "sex": "female", "birthday": "1994-05-14", "height_cm": 170, "weight_kg": 74.6, "activity_level": "light",
                    "goal": "lose", "goal_weight_kg": 68, "weekly_change_kg": 0.25, "body_fat_percent": 29.0,
                },
                "units": "metric",
            }))
            .await,
    )?;
    for (key, value) in [
        ("water_tracking", json!(true)),
        ("fasting_tracking", json!(true)),
        ("water_goal_ml", json!(2000)),
    ] {
        check(
            &diary
                .act("set", json!({ "key": key, "value": value }))
                .await,
        )?;
    }
    // Onboarding logged the first weight today; the days below have their own.
    for kind in ["weight", "body_fat"] {
        let list = diary
            .call(
                "list_entries",
                json!({ "kind": kind, "from": "today", "to": "today" }),
            )
            .await;
        for entry in list["entries"].as_array().into_iter().flatten() {
            check(
                &diary
                    .call(
                        "delete_entry",
                        json!({ "kind": kind, "entry_id": entry["entry_id"] }),
                    )
                    .await,
            )?;
        }
    }
    // Early in the day breakfast and lunch are there already, so today is never empty.
    let lunch = NaiveTime::from_hms_opt(13, 30, 0).unwrap_or_default();
    let before = |until: NaiveTime, day: NaiveDate, minute: u32| {
        let time = NaiveTime::from_num_seconds_from_midnight_opt(minute * 60, 0)?;
        (day < today || time <= until).then(|| time.format("%H:%M").to_string())
    };
    let past = |day, minute| before(now.time(), day, minute);
    let eaten = |day, minute| before(now.time().max(lunch), day, minute);
    let minute = |dice: &mut Dice, usual: u32, spread: f64| usual + (dice.roll() * spread) as u32;

    for ago in (0..90).rev() {
        let day = today - Duration::days(ago);
        let date = day.to_string();
        let along = (89 - ago) as f64 / 89.0;
        // A day now and then without food makes it believable; the last three weeks have none.
        if ago < 21 || dice.roll() > 0.06 {
            let share = 0.86 + dice.roll() * 0.24;
            let meals = [
                ("breakfast", &BREAKFASTS[..], 455, 60.0),
                ("lunch", &LUNCHES[..], 745, 60.0),
                ("dinner", &DINNERS[..], 1130, 80.0),
            ];
            for (meal, dishes, usual, spread) in meals {
                let dish = dice.pick(dishes);
                if let Some(time) = eaten(day, minute(&mut dice, usual, spread)) {
                    let args = json!({ "foods": [food(dish, share)], "meal": meal, "date": date, "time": time, "source": dice.pick(&["snapFood", "textInput", "snapFood"]) });
                    check(&diary.act("log_foods", args).await)?;
                }
            }
            for usual in [630, 980] {
                let (dish, wanted) = (dice.pick(&SNACKS), dice.roll() > 0.35);
                if let Some(time) = eaten(day, minute(&mut dice, usual, 40.0)).filter(|_| wanted) {
                    let args = json!({ "foods": [food(dish, 1.0)], "meal": "snack", "date": date, "time": time, "source": "manual" });
                    check(&diary.act("log_foods", args).await)?;
                }
            }
        }
        for usual in [480, 640, 780, 900, 1020, 1180] {
            let (ml, wanted) = (dice.pick(&[250, 350, 500]), dice.roll() > 0.2);
            if let Some(time) = past(day, minute(&mut dice, usual, 60.0)).filter(|_| wanted) {
                check(
                    &diary
                        .call(
                            "log_water",
                            json!({ "amount": ml, "unit": "ml", "date": date, "time": time }),
                        )
                        .await,
                )?;
            }
        }
        let (weighs, noise) = (dice.roll() > 0.3 || ago == 89, (dice.roll() - 0.5) * 0.7);
        if let Some(time) = past(day, 430).filter(|_| weighs) {
            let kg = ((74.6 - 3.1 * along + noise) * 10.0).round() / 10.0;
            check(
                &diary
                    .call(
                        "log_weight",
                        json!({ "value": kg, "unit": "kg", "date": date, "time": time }),
                    )
                    .await,
            )?;
        }
        if let Some(time) = past(day, 435).filter(|_| ago % 14 == 5) {
            let percent = ((29.0 - 2.2 * along) * 10.0).round() / 10.0;
            check(
                &diary
                    .call(
                        "log_body_fat",
                        json!({ "percent": percent, "date": date, "time": time }),
                    )
                    .await,
            )?;
            for (site, start, change) in [
                ("waist", 82.0, 4.5),
                ("hips", 103.0, 2.6),
                ("neck", 33.5, 0.6),
                ("thigh", 59.0, 1.4),
            ] {
                let cm = ((start - change * along) * 10.0_f64).round() / 10.0;
                check(&diary.call("log_measurement", json!({ "site": site, "value": cm, "unit": "cm", "date": date, "time": time })).await)?;
            }
        }
        let evening = past(day, 1100).is_some();
        match ago % 7 {
            turn @ (1 | 3 | 5) if evening && dice.roll() > 0.1 => {
                for (id, sets, reps, kg) in LIFTS[turn as usize / 2] {
                    let kg = ((kg * (1.0 + 0.12 * along)) / 2.5).round() * 2.5;
                    let sets: Vec<Value> = (0..*sets).map(|set| json!({ "reps": reps - i64::from(set == 2 && ago % 2 == 0), "weightKg": kg, "effort": 7 + set / 2 })).collect();
                    check(
                        &diary
                            .act(
                                "workout_add",
                                json!({ "date": date, "catalogId": id, "sets": sets }),
                            )
                            .await,
                    )?;
                }
            }
            0 | 4 if evening && dice.roll() > 0.25 => {
                let activity = dice.pick(&["running", "cycling", "walking"]);
                let minutes = 25 + (dice.roll() * 25.0) as i64;
                check(
                    &diary
                        .call(
                            "log_cardio",
                            json!({ "activity": activity, "minutes": minutes, "date": date }),
                        )
                        .await,
                )?;
            }
            _ => {}
        }
        // An overnight fast twice a week. It is moved to its night after it was made.
        if ago % 7 == 2 || (ago % 7 == 6 && ago > 0) {
            let start = day
                .and_hms_opt(20, 10 + (dice.roll() * 30.0) as u32, 0)
                .unwrap_or_default();
            let end = start + Duration::minutes(870 + (dice.roll() * 180.0) as i64);
            if end < now.naive_local() {
                let fast = diary.call("start_fast", json!({ "goal_hours": 16 })).await;
                check(&fast)?;
                check(&diary.call("end_fast", json!({})).await)?;
                let form = "%Y-%m-%dT%H:%M:%S";
                let args = json!({ "kind": "fast", "entry_id": fast["entry_id"], "startedAt": start.format(form).to_string(), "endedAt": end.format(form).to_string() });
                check(&diary.act("edit_entry", args).await)?;
            }
        }
    }
    // A few favorites, a saved meal, a plan for tomorrow and a workout plan.
    for query in ["oatmeal", "burrito", "salmon"] {
        let found = diary
            .call("search_foods", json!({ "query": query, "limit": 1 }))
            .await;
        if let Some(id) = found["foods"][0]["saved_food_id"].as_str() {
            check(&diary.call("favorite_food", json!({ "entry_id": id })).await)?;
        }
    }
    check(&diary.act("save_meal", json!({ "name": "Post-workout snack", "foods": [food(SNACKS[2], 1.0), food(SNACKS[0], 1.0)] })).await)?;
    let tomorrow = (today + Duration::days(1)).to_string();
    check(&diary.act("log_foods", json!({ "foods": [food(DINNERS[3], 1.0)], "meal": "dinner", "date": tomorrow, "time": "19:00" })).await)?;
    let exercises: Vec<Value> =
        LIFTS[0].iter().map(|(id, _, reps, kg)| json!({ "catalogId": id, "sets": [{ "reps": reps, "weightKg": kg }] })).collect();
    check(
        &diary
            .act(
                "workout_plan",
                json!({ "name": "Push day", "exercises": exercises }),
            )
            .await,
    )
}
