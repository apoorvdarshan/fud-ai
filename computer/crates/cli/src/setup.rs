//! `fud-ai ai`: the person's own AI.
use std::time::Duration;

use fud_types::{Assistant, Value, json, t};
use tokio::time::{Instant, sleep};

use crate::{
    Context, Done, args, assistant, checked, problem,
    show::list,
    style::{ask, bold, can_ask, dim, left, note, paint, say, spinning, stop_working, working},
};

const LOOK_AGAIN: Duration = Duration::from_millis(500);
const LONGEST_LOOK: Duration = Duration::from_secs(5);

/// The AIs, once everything `matters` says yes to was looked at completely. Slow checks go on in
/// the background, so it asks again for a few seconds.
async fn providers(ai: &dyn Assistant, matters: impl Fn(&Value) -> bool) -> Vec<Value> {
    let looking = complete(async || ai.providers().await, matters);
    spinning(&t!("Looking at the AIs on this computer"), looking).await
}

async fn complete(ask: impl AsyncFn() -> Value, matters: impl Fn(&Value) -> bool) -> Vec<Value> {
    let end = Instant::now() + LONGEST_LOOK;
    loop {
        let answer = ask().await;
        // A plain list, or one inside an answer.
        let all = answer
            .as_array()
            .cloned()
            .unwrap_or_else(|| list(&answer, "providers").to_vec());
        let is_open =
            |provider: &Value| provider["checking"] == true || provider["loadingModels"] == true;
        if Instant::now() >= end
            || !all
                .iter()
                .any(|provider| is_open(provider) && matters(provider))
        {
            return all;
        }
        sleep(LOOK_AGAIN).await;
    }
}

/// The one the person named. Only this one has to be complete.
async fn named(ai: &dyn Assistant, wanted: &str) -> Done<Value> {
    let id = find(&providers(ai, |_| false).await, wanted)?["id"].clone();
    let all = providers(ai, |provider| provider["id"] == id).await;
    all.into_iter()
        .find(|provider| provider["id"] == id)
        .ok_or_else(|| problem(t!("Something went wrong.")))
}

fn text<'a>(value: &'a Value, field: &str) -> &'a str {
    value[field].as_str().unwrap_or_default()
}

pub async fn ai(context: &Context, action: args::Ai) -> Done {
    let ai = assistant()?;
    match action {
        args::Ai::List => show(context, &*ai).await,
        args::Ai::Connect {
            provider,
            model,
            address,
        } => connect(context, &*ai, provider, model, address).await,
        args::Ai::Use { provider, model } => {
            let provider = named(&*ai, &provider).await?;
            let answer = checked(
                ai.choose(json!({ "provider": provider["id"], "model": model }))
                    .await,
            )?;
            done(
                context,
                &answer,
                t!("{} is in use now.", text(&provider, "name")),
            )
        }
        args::Ai::Disconnect { provider } => {
            let provider = named(&*ai, &provider).await?;
            let answer = checked(ai.disconnect(text(&provider, "id")).await)?;
            done(
                context,
                &answer,
                t!(
                    "{} is disconnected, and its key is deleted here.",
                    text(&provider, "name")
                ),
            )
        }
    }
}

fn done(context: &Context, answer: &Value, line: String) -> Done {
    if context.json {
        context.print(answer);
    } else {
        say(line);
    }
    Ok(())
}

/// By id or name, also the start of one when only one fits.
fn find(providers: &[Value], wanted: &str) -> Done<Value> {
    let plain = |text: &str| {
        text.to_lowercase()
            .chars()
            .filter(|letter| letter.is_alphanumeric())
            .collect::<String>()
    };
    let wanted_plain = plain(wanted);
    let names = |provider: &Value| [plain(text(provider, "id")), plain(text(provider, "name"))];
    if let Some(exact) = providers
        .iter()
        .find(|provider| names(provider).contains(&wanted_plain))
    {
        return Ok(exact.clone());
    }
    let near: Vec<&Value> = providers
        .iter()
        .filter(|provider| {
            !wanted_plain.is_empty()
                && names(provider)
                    .iter()
                    .any(|name| name.starts_with(&wanted_plain))
        })
        .collect();
    match near.as_slice() {
        [one] => Ok((*one).clone()),
        [] => Err(problem(t!(
            "Fud AI doesn't know {wanted}. fud-ai ai list shows them all."
        ))),
        many => Err(problem(t!(
            "Which one: {}?",
            many.iter()
                .map(|provider| text(provider, "id"))
                .collect::<Vec<_>>()
                .join(", ")
        ))),
    }
}

async fn show(context: &Context, ai: &dyn Assistant) -> Done {
    let (all, status) = (providers(ai, |_| true).await, ai.status().await);
    if context.json {
        context.print(&json!({ "status": status, "providers": all }));
        return Ok(());
    }
    let groups = [
        ("program", t!("Programs on this computer")),
        ("local", t!("Models on this computer")),
        ("key", t!("With a key")),
        ("custom", t!("Your own server")),
    ];
    for (kind, title) in groups {
        let of_kind: Vec<&Value> = all
            .iter()
            .filter(|provider| provider["kind"] == kind && provider["chat"] != false)
            .collect();
        if of_kind.is_empty() {
            continue;
        }
        say(bold(title));
        for provider in of_kind {
            let in_use = status["ready"] == true && status["provider"] == provider["id"];
            let mark = if in_use {
                paint(crate::style::PINK, "●")
            } else {
                " ".into()
            };
            let mut about = text(provider, "status").to_owned();
            if kind == "key" && provider["free"] == true && provider["ready"] != true {
                about += &t!(" · has a free plan");
            }
            say(format!(
                "{mark} {}{}{}",
                left(text(provider, "id"), 18),
                left(text(provider, "name"), 24),
                dim(about)
            ));
        }
        say("");
    }
    say(if status["ready"] == true {
        let name = all
            .iter()
            .find(|provider| provider["id"] == status["provider"])
            .map_or(text(&status, "provider"), |provider| text(provider, "name"));
        t!(
            "In use: {}",
            bold(format!("{name} {}", text(&status, "model")).trim_end())
        )
    } else {
        t!("No AI is in use yet. Connect one with fud-ai ai connect.")
    });
    Ok(())
}

/// Whether this can be connected without typing anything secret.
fn is_here(provider: &Value) -> bool {
    provider["chat"] != false && (provider["ready"] == true || provider["env"].is_string())
}

async fn connect(
    context: &Context,
    ai: &dyn Assistant,
    wanted: Option<String>,
    model: Option<String>,
    address: Option<String>,
) -> Done {
    let provider = match wanted {
        Some(wanted) => named(ai, &wanted).await?,
        None => choose(&providers(ai, |_| true).await)?,
    };
    let (id, name) = (text(&provider, "id"), text(&provider, "name"));
    if provider["kind"] == "program" && provider["installed"] == false {
        return Err(problem(t!(
            "{name} isn't installed. {}",
            text(&provider, "installHint")
        )));
    }
    let mut args = json!({ "provider": id, "model": model, "baseUrl": address });
    let is_own = provider["kind"] == "custom";
    if is_own && args["baseUrl"].is_null() {
        if !can_ask() && provider["baseUrl"].is_null() {
            return Err(problem(t!(
                "Give the address of your server with --address."
            )));
        }
        let usual = provider["baseUrl"].as_str();
        let such_as = usual
            .or(provider["addressHint"].as_str())
            .unwrap_or("http://192.168.1.10:8080/v1");
        if can_ask() {
            let address = ask(&t!("Address, such as {such_as}:"))?;
            if !address.is_empty() {
                args["baseUrl"] = address.into();
            }
        }
    }
    if provider["signIn"] == "browser" && provider["ready"] != true && provider["env"].is_null() {
        args["signIn"] = true.into();
        note(t!("Your browser opens. Sign in to {name} there."));
    } else if provider["needsKey"] == true && provider["ready"] != true && provider["env"].is_null()
    {
        // Never as an argument: the shell would keep it in its history.
        args["key"] = secret(&provider)?.into();
    } else if is_own && can_ask() && provider["ready"] != true && provider["env"].is_null() {
        let key = rpassword::prompt_password(t!("Key, if it needs one (it stays hidden): "))?;
        if !key.trim().is_empty() {
            args["key"] = key.trim().into();
        }
    }
    working(&t!("Checking {name}"));
    let answer = ai.connect(args).await;
    stop_working();
    let answer = checked(answer)?;
    checked(ai.choose(json!({ "provider": id, "model": answer["model"].as_str().map(String::from).or(model) })).await)?;
    done(
        context,
        &answer,
        t!("{name} is connected and in use. Try: fud-ai log 2 eggs and toast"),
    )
}

fn secret(provider: &Value) -> Done<String> {
    let name = text(provider, "name");
    if !can_ask() {
        // Piped in: `fud-ai ai connect gemini < key.txt`.
        let mut key = String::new();
        std::io::stdin().read_line(&mut key)?;
        let key = key.trim().to_owned();
        return if key.is_empty() {
            Err(problem(t!(
                "Pipe the key in, or run this in a terminal to type it."
            )))
        } else {
            Ok(key)
        };
    }
    if let Some(link) = provider["keyUrl"].as_str() {
        note(t!("Get a key for {name}: {link}"));
    }
    let key = rpassword::prompt_password(t!("Paste the key (it stays hidden): "))?;
    if key.trim().is_empty() {
        Err(problem(t!("Nothing was connected.")))
    } else {
        Ok(key.trim().into())
    }
}

/// First what is here already, then the ones that need a key.
fn choose(all: &[Value]) -> Done<Value> {
    if !can_ask() {
        return Err(problem(t!(
            "Say which AI, such as fud-ai ai connect gemini. fud-ai ai list shows them all."
        )));
    }
    let mut choices: Vec<&Value> = all.iter().filter(|provider| is_here(provider)).collect();
    choices.extend(all.iter().filter(|provider| {
        !is_here(provider) && provider["kind"] == "key" && provider["chat"] != false
    }));
    choices.extend(
        all.iter()
            .filter(|provider| !is_here(provider) && provider["kind"] == "custom"),
    );
    for (number, provider) in choices.iter().enumerate() {
        let about = if is_here(provider) {
            text(provider, "status").to_owned()
        } else if provider["free"] == true {
            t!("Needs a key, has a free plan")
        } else if provider["kind"] == "custom" {
            t!("At your own address")
        } else {
            t!("Needs a key")
        };
        note(format!(
            "{} {}{}",
            crate::style::right(&(number + 1).to_string(), 3),
            left(text(provider, "name"), 28),
            dim(about)
        ));
    }
    loop {
        let answer = ask(&t!("Which one? Number or name:"))?;
        if answer.is_empty() {
            return Err(problem(t!("Nothing was connected.")));
        }
        if let Some(provider) = answer
            .parse::<usize>()
            .ok()
            .and_then(|number| choices.get(number.checked_sub(1)?))
        {
            return Ok((*provider).clone());
        }
        match find(all, &answer) {
            Ok(provider) => return Ok(provider),
            Err(error) => note(error.message),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test(start_paused = true)]
    async fn the_list_waits_until_it_is_complete() {
        let asked = std::cell::Cell::new(0);
        let ask = async || {
            asked.set(asked.get() + 1);
            json!({ "ok": true, "providers": [{ "id": "codex", "checking": asked.get() < 3 }, { "id": "never", "loadingModels": true }] })
        };
        complete(&ask, |_| false).await;
        assert_eq!(asked.take(), 1);
        assert_eq!(
            complete(&ask, |provider| provider["id"] == "codex").await[0]["checking"],
            false
        );
        assert_eq!(asked.take(), 3);
        let started = Instant::now();
        complete(&ask, |_| true).await;
        assert!(
            (5..7).contains(&started.elapsed().as_secs()),
            "it doesn't wait for ever"
        );
    }

    #[test]
    fn an_ai_is_found_by_what_people_type() {
        let all = [
            json!({ "id": "claude-code", "name": "Claude Code" }),
            json!({ "id": "anthropic", "name": "Claude" }),
            json!({ "id": "gemini", "name": "Google Gemini" }),
            json!({ "id": "gemini-cli", "name": "Gemini CLI" }),
        ];
        for (typed, id) in [
            ("claude", "anthropic"),
            ("Claude Code", "claude-code"),
            ("gemini", "gemini"),
            ("GeminiCLI", "gemini-cli"),
            ("anth", "anthropic"),
        ] {
            assert_eq!(find(&all, typed).unwrap()["id"], id, "{typed}");
        }
        assert!(
            find(&all, "gem")
                .unwrap_err()
                .message
                .contains("gemini, gemini-cli")
        );
        assert!(find(&all, "").is_err());
    }
}
