//! The formulas against the examples both phone apps follow (shared/*).
use std::collections::BTreeMap;

use chrono::{NaiveDate, NaiveTime};
use serde_json::{Value, json};

use crate::{
    coach, days,
    files::{self, Mode, Range},
    forecast,
    goals::Macro,
    health,
    maintenance::{self, Day, WeighIn},
    model::{Food, Ingredient, Profile, Water, Weight},
    nutrients, recap, reference,
    store::Data,
    trend,
};

fn shared(path: &str) -> Value {
    let path = format!("{}/../../../shared/{path}", env!("CARGO_MANIFEST_DIR"));
    serde_json::from_str(&std::fs::read_to_string(path).unwrap()).unwrap()
}

fn list(value: &Value) -> &Vec<Value> {
    value
        .as_array()
        .unwrap_or_else(|| panic!("not a list: {value}"))
}

/// Equal, numbers within `slack`, and null the same as nothing.
fn same(found: &Value, wanted: &Value, slack: f64) -> bool {
    match (found, wanted) {
        (Value::Object(a), Value::Object(b)) => a.keys().chain(b.keys()).all(|key| {
            same(
                a.get(key).unwrap_or(&Value::Null),
                b.get(key).unwrap_or(&Value::Null),
                slack,
            )
        }),
        (Value::Array(a), Value::Array(b)) => {
            a.len() == b.len() && a.iter().zip(b).all(|(a, b)| same(a, b, slack))
        }
        (Value::Number(a), Value::Number(b)) => {
            (a.as_f64().unwrap() - b.as_f64().unwrap()).abs() <= slack
        }
        _ => found == wanted,
    }
}

#[track_caller]
fn check(name: &Value, found: &Value, wanted: &Value, slack: f64) {
    assert!(
        same(found, wanted, slack),
        "{name}\nfound  {found}\nwanted {wanted}"
    );
}

fn date(value: &Value) -> NaiveDate {
    days::parse(&value.as_str().unwrap()[..10]).unwrap()
}

/// `2026-08-05T12:30` here.
fn at(value: &Value) -> i64 {
    let (day, time) = value.as_str().unwrap().split_once('T').unwrap();
    days::at(
        days::parse(day).unwrap(),
        NaiveTime::parse_from_str(time, "%H:%M").unwrap(),
    )
}

fn number(value: &Value) -> f64 {
    value.as_f64().unwrap()
}

fn weigh_ins(value: &Value) -> Vec<WeighIn> {
    list(value)
        .iter()
        .map(|row| WeighIn {
            ago: row[0].as_i64().unwrap(),
            kg: number(&row[1]),
        })
        .collect()
}

#[test]
fn maintenance_from_the_logs() {
    let examples = shared("maintenance/examples.json");
    for example in list(&examples["estimates"]) {
        let days: Vec<Day> = list(&example["intake"])
            .iter()
            .filter_map(|row| {
                Some(Day {
                    ago: row[0].as_i64()?,
                    calories: row[1].as_i64()?,
                    complete: true,
                })
            })
            .collect();
        let found = maintenance::estimate(
            &days,
            &weigh_ins(&example["weighIns"]),
            number(&example["formula"]),
        );
        let found = found.map(|it| {
            json!({
                "calories": it.calories, "fromDataAlone": it.from_data_alone, "margin": it.margin, "windowDays": it.window,
                "completeDays": it.complete_days, "weighInDays": it.weigh_in_days, "weeklyChangeKg": it.weekly_kg,
            })
        });
        check(&example["name"], &json!(found), &example["expected"], 1e-9);
    }
    for example in list(&examples["balances"]) {
        let logged: Vec<(NaiveDate, i64)> = list(&example["logged"])
            .iter()
            .map(|row| (date(&row[0]), row[1].as_i64().unwrap()))
            .collect();
        let own = |day: NaiveDate| example["maintenanceByDay"][days::iso(day)].as_i64();
        let found = maintenance::balance(
            &logged,
            example["maintenance"].as_i64().unwrap(),
            own,
            example["goal"].as_str().unwrap(),
            example["currentKg"].as_f64(),
            example["goalKg"].as_f64(),
        );
        let found = json!({
            "points": found.points.iter().map(|(day, total)| json!([days::iso(*day), total])).collect::<Vec<_>>(), "total": found.total,
            "equivalentKg": found.kg, "maintenance": found.maintenance, "remainingToGoal": found.remaining,
        });
        check(&example["name"], &found, &example["expected"], 1e-6);
    }
}

#[test]
fn the_weight_trend_and_sudden_changes() {
    let examples = shared("weight-trend/examples.json");
    for example in list(&examples["trends"]) {
        let weights = weigh_ins(&example["weighIns"]);
        check(
            &example["name"],
            &json!(trend::smooth(&weights)),
            &example["line"],
            1e-5,
        );
        check(
            &example["name"],
            &json!(trend::weekly(&weights)),
            &example["weeklyChangeKg"],
            1e-5,
        );
    }
    for example in list(&examples["jumps"]) {
        // The app finds the latest weigh-in and the one before it, then the days between them.
        let mut weights = list(&example["weighIns"]).clone();
        weights.sort_by_key(|row| std::cmp::Reverse(row[0].as_i64()));
        let mut data = Data::default();
        let today = NaiveDate::from_ymd_opt(2026, 6, 20).unwrap();
        for (index, row) in weights.iter().enumerate() {
            let day = days::add(today, -row[0].as_i64().unwrap());
            let at = days::at(day, NaiveTime::from_hms_opt(7, index as u32, 0).unwrap());
            data.weights.push(Weight {
                id: index.to_string(),
                at,
                kg: number(&row[1]),
                day,
            });
        }
        let profile = Profile {
            goal: example["goal"].as_str().unwrap().into(),
            ..Profile::default()
        };
        data.settings
            .insert("profile".into(), serde_json::to_value(profile).unwrap());
        // Oldest first, up to yesterday.
        let intake = list(&example["intake"]);
        let days = intake.iter().rev().enumerate().filter_map(|(back, kcal)| {
            Some(Day {
                ago: back as i64 + 1,
                calories: kcal.as_i64()?,
                complete: true,
            })
        });
        let basis = forecast::Basis {
            days: days.collect(),
            weights: maintenance::weigh_ins(&data, today),
            maintenance: number(&example["maintenance"]),
            margin: number(&example["margin"]),
        };
        let found = trend::jump_today(&data, &basis, today).map(|jump| json!({ "changeKg": jump.kg, "days": jump.days, "foodOpposes": jump.food_opposes }));
        check(&example["name"], &json!(found), &example["expected"], 1e-6);
    }
}

#[test]
fn the_weight_forecast() {
    for example in list(&shared("weight-forecast/examples.json")) {
        let mut logged: Vec<Day> = list(&example["intake"])
            .iter()
            .rev()
            .enumerate()
            .filter_map(|(back, kcal)| {
                Some(Day {
                    ago: back as i64 + 1,
                    calories: kcal.as_i64()?,
                    complete: true,
                })
            })
            .collect();
        for (ago, calories) in example["partial"].as_object().into_iter().flatten() {
            logged.push(Day {
                ago: ago.parse().unwrap(),
                calories: calories.as_i64().unwrap(),
                complete: false,
            });
        }
        let weights = weigh_ins(&example["weighIns"]);
        let mut found = forecast::compute(&forecast::Inputs {
            days: &logged,
            weights: &weights,
            maintenance: number(&example["maintenance"]),
            margin: number(&example["margin"]),
            factor: number(&example["activityFactor"]),
            plan: number(&example["plan"]),
            today: number(&example["today"]),
            goal: example["goal"].as_str().unwrap(),
            goal_kg: example["goalKg"].as_f64(),
            pounds: example["unit"] == "lb",
        });
        for key in ["slope", "startDaysAgo"] {
            if example["expected"].get(key).is_none() {
                found.as_object_mut().unwrap().remove(key);
            }
        }
        check(&example["name"], &found, &example["expected"], 1e-5);
    }
}

#[test]
fn calorie_and_macro_goals() {
    let today = NaiveDate::from_ymd_opt(2026, 6, 20).unwrap();
    for example in list(&shared("nutrition-goals/examples.json")) {
        let profile = Profile {
            sex: example["gender"].as_str().unwrap().into(),
            birthday: format!("{}-01-01", 2026 - example["age"].as_i64().unwrap()),
            height_cm: number(&example["heightCm"]),
            weight_kg: number(&example["weightKg"]),
            activity: example["activityLevel"].as_str().unwrap().into(),
            goal: example["goal"].as_str().unwrap().into(),
            body_fat: example["bodyFatPercentage"].as_f64(),
            weekly_change_kg: example["weeklyChangeKg"].as_f64(),
            custom_calories: example["customCalories"].as_i64(),
            custom_protein: example["customProtein"].as_i64(),
            custom_carbs: example["customCarbs"].as_i64(),
            custom_fat: example["customFat"].as_i64(),
            ..Profile::default()
        };
        let of = |read: &dyn Fn(Macro) -> i64| {
            (read(Macro::Protein), read(Macro::Carbs), read(Macro::Fat))
        };
        let (formula, grams) = (
            of(&|one| profile.formula_grams(one, today)),
            of(&|one| profile.grams(one, today)),
        );
        let found = json!({
            "bmr": profile.bmr(today), "tdee": profile.tdee(today), "adjustment": profile.adjustment(), "calories": profile.daily_calories(today),
            "protein": formula.0, "carbs": formula.1, "fat": formula.2, "effectiveProtein": grams.0, "effectiveCarbs": grams.1, "effectiveFat": grams.2,
        });
        for (key, value) in found.as_object().unwrap() {
            check(&json!([example["name"], key]), value, &example[key], 1e-6);
        }
    }
}

fn eaten(value: &Value) -> Vec<Food> {
    let food = |entry: &Value| {
        let read = |key: &str| entry[key].as_f64().unwrap_or(0.0);
        let rest =
            entry.as_object().unwrap().iter().filter(|(key, _)| {
                !["calories", "protein", "carbs", "fat"].contains(&key.as_str())
            });
        Food {
            calories: read("calories") as i64,
            protein: read("protein"),
            carbs: read("carbs"),
            fat: read("fat"),
            nutrients: rest
                .filter_map(|(key, value)| Some((key.clone(), value.as_f64()?)))
                .collect(),
            ..Food::default()
        }
    };
    list(value).iter().map(food).collect()
}

fn components(parts: &health::Parts) -> Value {
    health::PARTS
        .iter()
        .zip(parts)
        .filter_map(|(part, score)| Some((part.0.to_string(), json!(score.as_ref()?))))
        .collect()
}

#[test]
fn diet_quality_and_health_age() {
    let vectors = shared("health-insights/vectors.json");
    for example in list(&vectors["dietQualityDays"]) {
        let (wanted, found) = (
            &example["expected"],
            health::score_day(&eaten(&example["entries"])),
        );
        match found {
            Ok((score, parts)) => {
                assert_eq!(wanted["scored"], true, "{}", example["name"]);
                check(&example["name"], &json!(score), &wanted["score"], 1e-6);
                check(
                    &example["name"],
                    &components(&parts),
                    &wanted["components"],
                    1e-6,
                );
            }
            Err(reason) => {
                assert_eq!(wanted["scored"], false, "{}", example["name"]);
                assert_eq!(wanted["reason"], reason, "{}", example["name"]);
            }
        }
    }
    for example in list(&vectors["dietQualityPeriods"]) {
        let scores: Vec<_> = list(&example["days"])
            .iter()
            .filter_map(|day| health::score_day(&eaten(day)).ok())
            .collect();
        let least = example["minimumDays"].as_u64().unwrap_or(3) as usize;
        let (found, wanted) = (health::score_period(&scores, least), &example["expected"]);
        let found = json!({
            "available": found.score.is_some(), "scoredDays": found.scored, "score": found.score, "rounded": found.rounded(), "grade": found.grade(),
            "components": components(&found.parts), "lowest": found.lowest.map(|index| health::PARTS[index].0),
        });
        for (key, value) in wanted.as_object().unwrap() {
            let found = found
                .get(key)
                .unwrap_or_else(|| panic!("{key} of {wanted}"));
            let is_nothing =
                value.is_null() && found.as_object().is_some_and(serde_json::Map::is_empty);
            if !is_nothing {
                check(&json!([example["name"], key]), found, value, 1e-6);
            }
        }
    }
    let mut keys = std::collections::BTreeSet::new();
    for example in list(&vectors["healthAge"]) {
        let input = &example["input"];
        keys.extend(input.as_object().unwrap().keys().cloned());
        let read = |key: &str| input[key].as_f64();
        let body = health::Body {
            age: input["ageYears"].as_i64().unwrap(),
            sex: input["sex"].as_str().unwrap().into(),
            height_cm: read("heightCm").unwrap_or(0.0),
            weight_kg: read("weightKg").unwrap_or(0.0),
            activity: input["activityLevel"].as_str().unwrap_or_default().into(),
            body_fat: read("bodyFatFraction"),
            workout_minutes: read("workoutMinutesPerWeek"),
            steps: read("stepsPerDay"),
            diet: read("dietQualityScore"),
            water: read("waterGoalRatio"),
            start_kg: read("startWeightKg"),
            trains_elsewhere: input["trainsOutsideApp"] == true,
        };
        let wanted = &example["expected"];
        match health::health_age(&body) {
            Err(reason) => assert_eq!(
                (&wanted["available"], &wanted["reason"]),
                (&json!(false), &json!(reason)),
                "{}",
                example["name"]
            ),
            Ok(age) => {
                let factor = |name: &str| json!({ "years": age[format!("{name}Years")], "source": age[format!("{name}Source")], "used": age[format!("{name}Used")] });
                let found = json!({
                    "available": true, "healthAge": age["healthAge"], "wholeYears": age["wholeYears"], "difference": age["difference"], "bmi": age["bmi"],
                    "totalYears": age["totalYears"], "sinceStartYears": age["sinceStartYears"],
                    "factors": { "weight": factor("weight"), "activity": factor("activity"), "diet": factor("diet"), "water": factor("water") },
                });
                check(&example["name"], &found, wanted, 1e-9);
            }
        }
    }
    let known = [
        "ageYears",
        "sex",
        "heightCm",
        "weightKg",
        "activityLevel",
        "bodyFatFraction",
        "workoutMinutesPerWeek",
        "stepsPerDay",
        "dietQualityScore",
        "waterGoalRatio",
        "startWeightKg",
        "trainsOutsideApp",
    ];
    assert!(
        keys.iter().all(|key| known.contains(&key.as_str())),
        "{keys:?}"
    );
}

#[test]
fn nutrients_and_their_goals() {
    let examples = shared("nutrients/examples.json");
    for example in list(&examples["nutrients"]) {
        let nutrient = nutrients::find(example["storageKey"].as_str().unwrap()).unwrap();
        let goal = nutrient.goal.as_ref().unwrap();
        let found = json!({
            "storageKey": nutrient.key, "jsonKey": nutrient.json, "exportKey": nutrient.export_key(), "name": nutrient.label, "unit": nutrient.unit,
            "defaultGoal": goal.default, "storedGoal": (goal.default * goal.scale).round(), "goalScale": goal.scale, "min": goal.low, "max": goal.high,
            "step": goal.step, "upperLimit": example["upperLimit"], "estimated": example["estimated"],
        });
        check(&example["storageKey"], &found, example, 1e-9);
    }
    for row in list(&examples["goals"]) {
        let scale = nutrients::find(row[0].as_str().unwrap())
            .unwrap()
            .goal
            .as_ref()
            .unwrap()
            .scale;
        check(&row[0], &json!(number(&row[1]) / scale), &row[2], 1e-9);
    }
    for json in list(&examples["estimable"]) {
        assert!(
            nutrients::find_json(json.as_str().unwrap()).is_some(),
            "{json}"
        );
    }
}

#[test]
fn the_reference_foods() {
    let examples = shared("reference-foods/examples.json");
    let all = reference::all();
    assert_eq!(all.len(), 7448);
    for example in list(&examples["matches"])
        .iter()
        .filter(|example| !example["fdcId"].is_null())
    {
        let id = example["fdcId"].to_string();
        let (_, name) = all.iter().find(|row| row.0 == id).unwrap();
        assert_eq!(&example["description"], name);
        // Looking it up by its full name finds it.
        assert!(
            reference::search(name, 5)
                .iter()
                .any(|found| found.id == id),
            "{name}"
        );
    }
    let rice = reference::food("168878").unwrap();
    assert_eq!((rice.calories, rice.grams), (130, Some(100.0)));
    assert!(rice.amount("thiamin").is_some_and(|amount| amount > 0.0));
}

#[test]
fn the_weekly_recap() {
    let examples = shared("weekly-recap/examples.json");
    for row in list(&examples["weekStarts"]) {
        let found = recap::week_start(date(&row[0]), row[1].as_i64().unwrap(), row[2] == "monday");
        assert_eq!(found, date(&row[3]), "{row}");
    }
    for example in list(&examples["recaps"]) {
        let rows = |key: &str| example[key].as_array().cloned().unwrap_or_default();
        let mut weights = rows("weights");
        weights.sort_by_key(|row| row[0].as_str().unwrap().to_string());
        let diary = recap::Diary {
            foods: rows("foods")
                .iter()
                .map(|row| (date(&row[0]), row[1].as_i64().unwrap(), number(&row[2])))
                .collect(),
            workouts: rows("workouts")
                .iter()
                .map(|row| (date(&row[0]), row[1].as_i64()))
                .collect(),
            weights: weights
                .iter()
                .map(|row| (date(&row[0]), number(&row[1])))
                .collect(),
            calorie_goal: example["calorieGoal"].as_i64().unwrap(),
            protein_goal: example["proteinGoal"].as_i64().unwrap(),
        };
        let start = recap::week_start(
            date(&example["now"]),
            0,
            example["weekStartsOn"] == "monday",
        );
        let weeks = [
            recap::week(&diary, start),
            recap::week(&diary, days::add(start, -7)),
        ];
        let row = |week: &recap::Week| {
            json!({
                "loggedDays": week.logged, "calorieTargetDays": week.on_target, "proteinGoalDays": week.protein, "averageCalories": week.average,
                "workouts": week.workouts, "burn": week.burn, "weighIns": week.weigh_ins, "weightChangeKg": week.change, "streak": week.streak,
            })
        };
        let code = |highlight: &recap::Highlight| match highlight {
            recap::Highlight::EveryDay => "loggedEveryDay".to_string(),
            recap::Highlight::Streak(days) => format!("loggingStreak {days}"),
            recap::Highlight::Workouts(more) => format!("moreWorkouts {more}"),
            recap::Highlight::OnTarget(more) => format!("moreCalorieTargetDays {more}"),
            recap::Highlight::Protein(more) => format!("moreProteinGoalDays {more}"),
            recap::Highlight::Average => "averageCaloriesOnTarget".into(),
            recap::Highlight::Logged(more) => format!("moreLoggedDays {more}"),
        };
        let good: Vec<String> = recap::highlights(&weeks[0], &weeks[1], diary.calorie_goal)
            .iter()
            .map(code)
            .collect();
        let found = json!({
            "weekStart": days::iso(start), "weekEnd": days::iso(days::add(start, 6)), "current": row(&weeks[0]), "previous": row(&weeks[1]), "highlights": good,
        });
        check(&example["name"], &found, &example["expected"], 1e-6);
    }
}

#[test]
fn what_coach_looks_up() {
    let examples = shared("coach-data/examples.json");
    let today = date(&examples["today"]);
    for example in list(&examples["ranges"]) {
        let found = coach::Days::new(example, today);
        check(
            &example["about"],
            &json!([days::iso(found.from), days::iso(found.to)]),
            &example["result"],
            0.0,
        );
    }
    for example in list(&examples["answers"]) {
        let (input, range) = (&example["input"], coach::Days::new(example, today));
        let mut wanted = example["answer"].clone();
        let found = match example["tool"].as_str().unwrap() {
            "get_nutrition_totals" => coach::nutrition(input, &range),
            "get_water_history" => coach::water(input, &range),
            "get_body_measurements" => {
                coach::measurements(input, (!example["from"].is_null()).then_some(&range))
            }
            "get_saved_foods" => coach::saved_foods(input),
            "get_insights" => {
                wanted.as_object_mut().unwrap().remove("challenge");
                coach::insights(input)
            }
            // A computer has no steps or watch.
            "get_steps" | "get_health_workouts" => continue,
            other => panic!("{other}"),
        };
        check(&example["about"], &found, &wanted, 1e-9);
    }
}

// Diary files

fn file_food(row: &Value) -> Food {
    let mut amounts = nutrients::Amounts::new();
    for (name, amount) in row["nutrients"].as_object().into_iter().flatten() {
        amounts.insert(files::key_of(name).unwrap().into(), number(amount));
    }
    for (key, amount) in row["supplemental"].as_object().into_iter().flatten() {
        amounts.insert(key.clone(), number(amount));
    }
    for label in row["label"].as_array().into_iter().flatten() {
        amounts.insert(
            format!(
                "label.{}.{}",
                label[2].as_str().unwrap(),
                label[0].as_str().unwrap()
            ),
            number(&label[1]),
        );
    }
    for json in row["estimated"].as_array().into_iter().flatten() {
        amounts.insert(format!("estimated.{}", json.as_str().unwrap()), 1.0);
    }
    let read = |key: &str| row[key].as_f64().unwrap_or(0.0);
    Food {
        id: row["id"].as_str().unwrap().to_uppercase(),
        at: at(&row["at"]),
        day: date(&row["at"]),
        meal: row["meal"].as_str().unwrap().into(),
        name: row["name"].as_str().unwrap().into(),
        source: if row["manual"] == true {
            "manual"
        } else {
            "textInput"
        }
        .into(),
        grams: row["grams"].as_f64(),
        calories: row["kcal"].as_i64().unwrap(),
        protein: read("protein"),
        carbs: read("carbs"),
        fat: read("fat"),
        nutrients: amounts,
        note: row["note"].as_str().map(String::from),
        ingredients: row["ingredients"]
            .as_array()
            .into_iter()
            .flatten()
            .map(|one| Ingredient {
                name: one[0].as_str().unwrap().into(),
                grams: number(&one[1]),
                calories: one[2].as_i64().unwrap(),
                protein: number(&one[3]),
                carbs: number(&one[4]),
                fat: number(&one[5]),
                emoji: None,
            })
            .collect(),
        ..Food::default()
    }
}

fn example_diary(examples: &Value) -> Data {
    let mut data = Data {
        foods: list(&examples["foods"]).iter().map(file_food).collect(),
        ..Data::default()
    };
    data.foods.sort_by_key(|food| food.at);
    for row in list(&examples["water"]) {
        data.water.push(Water {
            id: row[0].as_str().unwrap().to_uppercase(),
            at: at(&row[1]),
            ml: row[2].as_i64().unwrap(),
            day: date(&row[1]),
        });
    }
    data.water.sort_by_key(|water| water.at);
    for row in list(&examples["weights"]) {
        data.weights.push(Weight {
            id: row[0].as_str().unwrap().to_uppercase(),
            at: at(&row[1]),
            kg: number(&row[2]),
            day: date(&row[1]),
        });
    }
    let goal = |key: &str| examples["goals"][key].as_i64();
    let profile = Profile {
        custom_calories: goal("calories"),
        custom_protein: goal("protein_g"),
        custom_carbs: goal("carbs_g"),
        custom_fat: goal("fat_g"),
        ..Profile::default()
    };
    data.settings
        .insert("profile".into(), serde_json::to_value(profile).unwrap());
    data
}

#[test]
fn exported_diary_files() {
    let examples = shared("diary-files/examples.json");
    let data = example_diary(&examples);
    let write = |format: &str| {
        let args =
            json!({ "format": format, "from": examples["range"][0], "to": examples["range"][1] });
        let Ok(answer) = files::export(&data, &args, &chrono::Local::now()) else {
            panic!("{format} wasn't exported")
        };
        answer["text"].as_str().unwrap().to_string()
    };
    let file = write("json");
    check(
        &json!("export"),
        &serde_json::from_str(&file).unwrap(),
        &examples["exports"]["ios"],
        1e-9,
    );
    let (csv, markdown) = (write("csv"), write("md"));
    for row in list(&examples["csvRows"]) {
        assert!(
            csv.contains(row.as_str().unwrap()),
            "{row}\nis not in\n{csv}"
        );
    }
    for row in list(&examples["markdownRows"]) {
        assert!(
            markdown.contains(row.as_str().unwrap()),
            "{row}\nis not in\n{markdown}"
        );
    }
    let width = csv.lines().next().unwrap().split(',').count();
    assert!(
        csv.lines()
            .filter(|line| line.contains(",water"))
            .all(|line| line.split(',').count() == width)
    );

    // Reading the file and writing it again gives the same entries, for the file of either phone.
    for file in [file, examples["exports"]["android"].to_string()] {
        let read = files::read(&file, &chrono::Local).unwrap();
        let mut again = Data {
            foods: read.foods,
            water: read.water.unwrap(),
            settings: data.settings.clone(),
            ..Data::default()
        };
        again.foods.sort_by_key(|food| food.at);
        again.water.sort_by_key(|water| water.at);
        let args = json!({ "from": examples["range"][0], "to": examples["range"][1] });
        let Ok(written) = files::export(&again, &args, &chrono::Local::now()) else {
            panic!("not exported")
        };
        let written: Value = serde_json::from_str(written["text"].as_str().unwrap()).unwrap();
        let entries = |file: &Value| -> Vec<Value> {
            list(&file["days"])
                .iter()
                .map(|day| json!([day["date"], day["meals"], day["water_entries"]]))
                .collect()
        };
        check(
            &json!("again"),
            &json!(entries(&written)),
            &json!(entries(&examples["exports"]["ios"])),
            1e-9,
        );
    }
}

#[test]
fn imported_diary_files() {
    let examples = shared("diary-files/examples.json");
    for example in list(&examples["imports"]) {
        let mut text = examples["file"].as_str().unwrap().to_string();
        for edit in list(&example["edits"]) {
            let old = edit[0].as_str().unwrap();
            assert!(text.contains(old), "{}: {old}", example["name"]);
            text = text.replace(old, edit[1].as_str().unwrap());
        }
        let zone: chrono_tz::Tz = example["zone"].as_str().unwrap().parse().unwrap();
        let found = files::read(&text.replace('\'', "\""), &zone);
        let instant = |at: i64| {
            chrono::DateTime::from_timestamp_millis(at)
                .unwrap()
                .to_rfc3339_opts(chrono::SecondsFormat::Secs, true)
        };
        let found = found.ok().map(|file| {
            let foods = file.foods.iter().map(|food| json!([food.name, food.calories, food.meal, instant(food.at), food.source == "manual"]));
            json!({
                "range": [days::iso(file.range.from), days::iso(file.range.to)], "entries": foods.collect::<Vec<_>>(),
                "water": file.water.map(|water| water.iter().map(|one| json!([one.ml, instant(one.at)])).collect::<Vec<_>>()),
            })
        });
        check(&example["name"], &json!(found), &example["expected"], 0.0);
    }
}

#[test]
fn imports_into_a_diary() {
    let examples = shared("diary-files/examples.json");
    // The examples name entries with letters.
    let mode = |example: &Value| {
        if example["mode"] == "replace" {
            Mode::Replace
        } else {
            Mode::Add
        }
    };
    let range = |example: &Value| Range {
        from: date(&example["range"][0]),
        to: date(&example["range"][1]),
    };
    for example in list(&examples["merges"]) {
        let food = |row: &Value| Food {
            id: row[0].as_str().unwrap().into(),
            name: row[1].as_str().unwrap().into(),
            at: at(&row[2]),
            day: date(&row[2]),
            meal: row[3].as_str().unwrap().into(),
            ..Food::default()
        };
        let existing: Vec<Food> = list(&example["existing"])
            .iter()
            .map(|row| Food {
                photos: vec![row[0].as_str().unwrap().into()],
                ..food(row)
            })
            .collect();
        let imported: Vec<Food> = list(&example["imported"]).iter().map(food).collect();
        let plan = files::plan_foods(&existing, imported, &range(example), mode(example));
        let mut after: BTreeMap<String, Food> = existing
            .iter()
            .map(|food| (food.id.clone(), food.clone()))
            .collect();
        after.retain(|id, _| !plan.remove.contains(id));
        after.extend(plan.put.into_iter().map(|food| (food.id.clone(), food)));
        let found = after.values().map(|food| {
            let id = if food.id.len() == 1 {
                food.id.as_str()
            } else {
                "new"
            };
            json!([id, food.name, food.photos.first()]).to_string()
        });
        let (mut found, mut wanted): (Vec<String>, Vec<String>) = (
            found.collect(),
            list(&example["expected"])
                .iter()
                .map(Value::to_string)
                .collect(),
        );
        found.sort();
        wanted.sort();
        assert_eq!(found, wanted, "{}", example["name"]);
    }
    for example in list(&examples["waterMerges"]) {
        let water = |row: &Value| Water {
            id: row[0].as_str().unwrap().into(),
            at: at(&row[1]),
            ml: row[2].as_i64().unwrap(),
            day: date(&row[1]),
        };
        let existing: Vec<Water> = list(&example["existing"]).iter().map(water).collect();
        let imported = (example["inFile"] == true)
            .then(|| list(&example["imported"]).iter().map(water).collect());
        let plan = files::plan_water(&existing, imported, &range(example), mode(example));
        let mut after: BTreeMap<String, Water> = existing
            .iter()
            .map(|one| (one.id.clone(), one.clone()))
            .collect();
        after.retain(|id, _| !plan.remove.contains(id));
        after.extend(plan.put.into_iter().map(|one| (one.id.clone(), one)));
        let found = after.values().map(|one| {
            json!([
                if one.id.len() == 1 {
                    one.id.as_str()
                } else {
                    "new"
                },
                one.ml
            ])
            .to_string()
        });
        let (mut found, mut wanted): (Vec<String>, Vec<String>) = (
            found.collect(),
            list(&example["expected"])
                .iter()
                .map(Value::to_string)
                .collect(),
        );
        found.sort();
        wanted.sort();
        assert_eq!(found, wanted, "{}", example["name"]);
    }
}
