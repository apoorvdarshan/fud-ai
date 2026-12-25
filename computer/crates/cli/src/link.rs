//! Connecting a phone, and choosing the diary.
use std::time::Duration;

use fud_types::{Diary, Value, json, t};

use crate::{
    Context, Done, args, checked,
    food::sure,
    show::{list, moment, whole},
    style::{agrees, ask, bold, can_ask, dim, left, note, say, stop_working, working},
};

impl Context {
    async fn act(&self, name: &str, args: Value) -> Done<Value> {
        checked(self.current.act(name, args).await)
    }
}

pub async fn connect(context: &Context, address: Option<String>) -> Done {
    note(t!(
        "Looking for Fud AI. Keep Settings → Connect to Computer open on your phone."
    ));
    let started = context
        .act("link_start", json!({ "address": address }))
        .await?;
    let code = started["code"].as_str().unwrap_or_default();
    // The code matters, so it is shown whatever the output is.
    note(t!(
        "\nYour phone shows a code. If it is {}, tap Allow.\n",
        bold(code)
    ));
    let linked = context.act("link_finish", json!({})).await?;
    let phone = linked["name"].as_str().unwrap_or("your phone").to_owned();
    if context.json {
        context.print(&linked);
        return Ok(());
    }
    say(t!("Connected to Fud AI on {phone}."));
    if linked["needsChoice"] == true && can_ask() {
        note(t!(
            "\nWhich diary do you want here?\n  1  My phone's diary\n  2  Keep this computer separate"
        ));
        let choice = loop {
            match ask(&dim("1 or 2 [1]:"))?.as_str() {
                "" | "1" => break "phone",
                "2" => break "computer",
                _ => note(t!("Type 1 or 2.")),
            }
        };
        context.act("link_use", json!({ "diary": choice })).await?;
    }
    let status = context.act("link_status", json!({})).await?;
    if status["diary"] == "computer" {
        say(t!(
            "The diary on this computer stays in use. fud-ai link phone changes that."
        ));
        return Ok(());
    }
    say(t!(
        "Its diary is used here now, in the browser, in the terminal and by your AI apps. Nothing is deleted."
    ));
    let count = status["move"]["total"].as_u64().unwrap_or(0);
    if count > 0 && status["move"]["asked"] == false {
        if can_ask()
            && agrees(
                &t!(
                    "\nThis computer's own diary has {count} entries. Look at adding them to your phone?"
                ),
                false,
            )?
        {
            return move_entries(context, false).await;
        }
        if can_ask() {
            context.act("link_move", json!({ "skip": true })).await?;
        }
        say(t!(
            "They stay on this computer. fud-ai link move adds them to your phone later."
        ));
    }
    Ok(())
}

pub async fn link(context: &Context, action: args::Link) -> Done {
    match action {
        args::Link::Status => status(context).await,
        args::Link::Phone { name } => {
            let status = context
                .act("link_use", json!({ "diary": "phone", "phone": name }))
                .await?;
            let name = status["phone"]["name"].as_str().unwrap_or("your phone");
            done(
                context,
                &status,
                t!("The diary of {name} is in use now. The one on this computer is kept."),
            )
        }
        args::Link::Computer => {
            let status = context
                .act("link_use", json!({ "diary": "computer" }))
                .await?;
            done(
                context,
                &status,
                t!("The diary on this computer is in use now. Your phone keeps its own."),
            )
        }
        args::Link::Forget { name } => {
            let status = context.act("link_forget", json!({ "phone": name })).await?;
            done(
                context,
                &status,
                t!(
                    "Removed the phone and the copy of its diary from this computer. The diary on the phone is untouched."
                ),
            )
        }
        args::Link::Move { yes } => move_entries(context, yes).await,
    }
}

fn done(context: &Context, answer: &Value, text: String) -> Done {
    if context.json {
        context.print(answer);
    } else {
        say(text);
    }
    Ok(())
}

async fn status(context: &Context) -> Done {
    let status = context.act("link_status", json!({})).await?;
    if context.json {
        context.print(&status);
        return Ok(());
    }
    let phones = list(&status, "phones");
    say(if status["diary"] == "phone" {
        t!(
            "In use: the diary of {}",
            bold(status["phone"]["name"].as_str().unwrap_or("your phone"))
        )
    } else {
        t!("In use: {}", bold(t!("the diary on this computer")))
    });
    if phones.is_empty() {
        say(t!(
            "No phone is connected. Connect one with fud-ai connect."
        ));
        return Ok(());
    }
    for phone in phones {
        let read = moment(&phone["updatedAt"])
            .map_or_else(|| t!("not read yet"), |at| t!("last read {at}"));
        let later = if phone["saveForLater"] == true {
            t!("Save for Later is on")
        } else {
            t!("Save for Later is off")
        };
        say(format!(
            "  {}{}",
            left(phone["name"].as_str().unwrap_or_default(), 22),
            dim(format!("{read} · {later}"))
        ));
        if let Some(count) = phone["waiting"].as_u64().filter(|count| *count > 0) {
            say(format!(
                "  {}{}",
                left("", 22),
                t!("{count} waiting for it")
            ));
        }
    }
    if let Some(count) = status["move"]["total"].as_u64().filter(|count| *count > 0) {
        say(t!(
            "This computer's diary has {count} entries this phone doesn't have from here. fud-ai link move shows what can be added."
        ));
    }
    Ok(())
}

/// "12 foods, 3 weights"
fn counted(counts: &Value) -> String {
    let names = [
        ("food", t!("food"), t!("foods")),
        ("water", t!("water"), t!("waters")),
        ("weight", t!("weight"), t!("weights")),
        ("bodyFat", t!("body fat"), t!("body fats")),
        ("measurements", t!("measurement"), t!("measurements")),
        ("workouts", t!("exercise"), t!("exercises")),
    ];
    let parts = names.iter().filter_map(|(key, one, many)| {
        let count = counts[*key].as_u64().filter(|count| *count > 0)?;
        Some(format!(
            "{} {}",
            whole(count as f64),
            if count == 1 { one } else { many }
        ))
    });
    parts.collect::<Vec<_>>().join(", ")
}

async fn move_entries(context: &Context, yes: bool) -> Done {
    working(&t!("Comparing both diaries"));
    let preview = context.act("link_move", json!({})).await;
    stop_working();
    let preview = preview?;
    if context.json && !yes {
        context.print(&preview);
        return Ok(());
    }
    let count = preview["add"]["total"].as_u64().unwrap_or(0);
    if !context.json {
        if count == 0 {
            say(t!(
                "Your phone has everything from this computer that can be added."
            ));
            return Ok(());
        }
        let phone = preview["phone"].as_str().unwrap_or("your phone");
        say(t!("To {phone}: {}", bold(counted(&preview["add"]))));
        if let Some(known) = preview["alreadyThere"]["total"]
            .as_u64()
            .filter(|known| *known > 0)
        {
            say(t!("Already there: {known}"));
        }
        for line in list(&preview, "stays").iter().filter_map(Value::as_str) {
            say(dim(line));
        }
        if !sure(
            &t!("Add them? Keep Fud AI open on your phone meanwhile."),
            yes,
        )? {
            context.act("link_move", json!({ "skip": true })).await?;
            note(t!("Nothing was added."));
            return Ok(());
        }
    }
    let moving = context.act("link_move", json!({ "confirm": true }));
    tokio::pin!(moving);
    let result = loop {
        tokio::select! {
            result = &mut moving => break result,
            () = tokio::time::sleep(Duration::from_millis(200)) => {
                if let Some(moving) = context.current.moving()
                    && let (Some(done), Some(total)) = (moving["done"].as_u64(), moving["total"].as_u64())
                {
                    working(&t!("Adding {done} of {total}"));
                }
            }
        }
    };
    stop_working();
    let result = result?;
    if context.json {
        context.print(&result);
    } else {
        say(result["message"].as_str().unwrap_or_default());
        for refused in list(&result, "refusedBecause") {
            say(format!(
                "  {} × {}",
                refused["count"],
                refused["reason"].as_str().unwrap_or_default()
            ));
        }
    }
    if result["finished"] == false {
        Err(crate::Problem {
            message: t!("Not everything was added."),
            code: crate::PHONE_AWAY,
        })
    } else {
        Ok(())
    }
}
