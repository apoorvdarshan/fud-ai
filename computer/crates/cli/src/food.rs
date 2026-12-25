//! `fud-ai log`: the AI estimates, the person looks, then it is saved.
use std::path::Path;

use chrono::{Local, NaiveDate};
use fud_types::{AiEvent, Assistant, Diary, FoodRequest, Photo, Value, json, t};
use tokio::sync::mpsc;

use crate::{
    Context, Done, args, assistant, checked, problem,
    show::{self, Units, list},
    style::{agrees, ask, bold, can_ask, dim, note, say, stop_working, working},
};

const LARGEST_PHOTO: u64 = 30 * 1024 * 1024;

fn photo(file: &Path) -> Done<Photo> {
    let unreadable = |error| problem(t!("{} couldn't be read: {error}", file.display()));
    if std::fs::metadata(file).map_err(unreadable)?.len() > LARGEST_PHOTO {
        return Err(problem(t!("{} is larger than 30 MB.", file.display())));
    }
    let ending = file
        .extension()
        .map(|ending| ending.to_string_lossy().to_lowercase())
        .unwrap_or_default();
    let mime = match ending.as_str() {
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "webp" => "image/webp",
        "gif" => "image/gif",
        "bmp" => "image/bmp",
        _ => {
            return Err(problem(t!(
                "{} isn't a photo Fud AI can read. Use a JPEG, PNG or WebP.",
                file.display()
            )));
        }
    };
    Ok(Photo {
        data: std::fs::read(file).map_err(unreadable)?,
        mime: mime.into(),
    })
}

async fn estimate(ai: &dyn Assistant, request: FoodRequest) -> Done<Value> {
    let (send, mut events) = mpsc::channel(16);
    working(&t!("Estimating"));
    let telling = tokio::spawn(async move {
        while let Some(event) = events.recv().await {
            if let AiEvent::Progress { text } = event {
                working(&text);
            }
        }
    });
    let answer = ai.analyze_food(request, Some(send)).await;
    let _ = telling.await;
    stop_working();
    checked(answer)
}

pub async fn log(context: &Context, log: args::Log) -> Done {
    let ai = assistant()?;
    if ai.status().await["ready"] != true {
        return Err(problem(t!(
            "Connect your AI first with fud-ai ai connect. It can be a free key, or a program such as Claude Code that is already on this computer."
        )));
    }
    let text = log.text.join(" ");
    let photos = log
        .photo
        .iter()
        .map(|file| photo(file))
        .collect::<Done<Vec<_>>>()?;
    let meal = log.meal.map(args::word);
    let request = |text: &str| FoodRequest {
        text: Some(text.trim().to_owned()).filter(|text| !text.is_empty()),
        photos: photos.clone(),
        kind: "auto".into(),
        context: json!({ "meal": meal }),
    };
    let mut answer = estimate(&*ai, request(&text)).await?;
    let units = Units::of(&if context.json {
        Value::Null
    } else {
        context.current.view("state", json!({})).await
    });

    if context.json && !log.yes {
        answer["saved"] = false.into();
        context.print(&answer);
        return Ok(());
    }
    let mut said = text;
    loop {
        if list(&answer, "foods").is_empty() {
            let question = answer["question"].as_str().map_or_else(
                || t!("The AI found no food in this. Describe it another way."),
                String::from,
            );
            return Err(problem(question));
        }
        if !context.json {
            say(show::foods(list(&answer, "foods"), &units));
            if let Some(question) = answer["question"]
                .as_str()
                .filter(|question| !question.is_empty())
            {
                say(format!("  {question}"));
            }
        }
        if log.yes {
            break;
        }
        if !can_ask() {
            return Err(problem(t!(
                "Nothing was saved. Add --yes to save without being asked."
            )));
        }
        let wanted = ask(&t!(
            "{} {}",
            bold("Save?"),
            dim("Enter saves, n cancels, or write what to change:")
        ))?;
        match wanted.to_lowercase().as_str() {
            "" | "y" | "yes" => break,
            "n" | "no" => {
                note(t!("Nothing was saved."));
                return Ok(());
            }
            _ => {}
        }
        if let [food] = list(&answer, "foods") {
            working(&t!("Changing it"));
            let changed = ai.refine_food(food.clone(), &wanted).await;
            stop_working();
            match checked(changed) {
                Ok(changed) => {
                    let food = if changed["food"].is_object() {
                        changed["food"].clone()
                    } else {
                        changed
                    };
                    answer = json!({ "foods": [food] });
                }
                Err(error) => note(error.message),
            }
        } else {
            said = format!("{said}\n{wanted}");
            match estimate(&*ai, request(&said)).await {
                Ok(changed) => answer = changed,
                Err(error) => note(error.message),
            }
        }
    }
    save(context, &answer, &log, &photos, meal, &units).await
}

async fn save(
    context: &Context,
    estimate: &Value,
    log: &args::Log,
    photos: &[Photo],
    meal: Option<String>,
    units: &Units,
) -> Done {
    let foods = list(estimate, "foods");
    let mut args = json!({ "foods": foods, "source": if photos.is_empty() { "textInput" } else { "snapFood" } });
    if let Some(meal) = meal {
        args["meal"] = meal.into();
    }
    if let Some(date) = log.date {
        args["date"] = date.to_string().into();
    }
    if let Some(time) = &log.time {
        args["time"] = time.as_str().into();
    }
    if let Some(photo) = photos.first() {
        let saved = context.current.add_photo(photo.clone()).await;
        if let Some(id) = saved["id"].as_str().or(saved["photo"].as_str()) {
            args["photo"] = id.into();
        }
    }
    let answer = checked(context.current.act("log_foods", args).await)?;
    if context.json {
        context.print(&json!({ "saved": true, "foods": foods, "answer": answer }));
        return Ok(());
    }
    let what = match foods {
        [food] => food["name"].as_str().unwrap_or_default().to_owned(),
        foods => t!("{} foods", foods.len()),
    };
    say(crate::commands::saved(&answer, &what));
    if answer["saved_for_later"] != true {
        let today: NaiveDate = Local::now().date_naive();
        let home = context
            .current
            .view(
                "home",
                json!({ "date": log.date.unwrap_or(today).to_string() }),
            )
            .await;
        if let (Some(eaten), Some(goal)) = (
            home["calories"]["eaten"].as_f64(),
            home["calories"]["goal"].as_f64(),
        ) {
            say(dim(t!(
                "{} of {} {} that day.",
                units.energy(eaten),
                units.energy(goal),
                units.energy_unit()
            )));
        }
    }
    Ok(())
}

/// Used by other commands that change something.
pub fn sure(question: &str, yes: bool) -> Done<bool> {
    if yes {
        return Ok(true);
    }
    if !can_ask() {
        return Err(problem(t!(
            "Nothing changed. Add --yes to do it without being asked."
        )));
    }
    agrees(question, false)
}
