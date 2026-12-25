//! The MCP server: what an AI app starts to use the diary. Same tools, words and answers as the
//! JavaScript program had, plus the diary on this computer.
use std::{path::Path, sync::Arc, time::Duration};

use fud_types::{Diary, DiaryKind, Value, json, t};
use tokio::{
    io::{AsyncBufReadExt, AsyncRead, AsyncWrite, AsyncWriteExt, BufReader},
    sync::mpsc,
    task::JoinSet,
    time::timeout,
};

use crate::{
    current::Current,
    phone::{Event, name_of},
    phone_diary::iso,
    reasons::{self, get_app},
    secure::LinkError,
    tools,
};

const PROTOCOLS: [&str; 4] = ["2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05"];
/// Answers still on their way when the AI app closes get this long.
const LAST_WORDS: Duration = Duration::from_secs(2);

fn instructions(kind: Option<DiaryKind>) -> String {
    const LOGGING: &str = "Work out calories and nutrients yourself, for the portion eaten, and log them with log_meal. Say what you assumed. Read the diary before answering questions about it.";
    const PHONE: &str = "Fud AI has to be open on the phone's screen. If no phone is connected yet, call connect_phone.";
    const ASKS: &str = "Deletes and changes to settings, goals or the profile ask the user on the phone, so tell them to look at it.\nSay something is saved only after the tool says ok. When it says saved_for_later, it isn't in the diary yet: say it will be added when Fud AI is next open on the phone. Don't log it again.";
    const COMPUTER_ASKS: &str = "Before deleting something or changing settings, goals or the profile, say exactly what will change and ask the user. Send confirmed: true only after they said yes.\nSay something is saved only after the tool says ok.";
    match kind {
        Some(DiaryKind::Computer) => format!(
            "These tools use the user's Fud AI calorie diary on this computer: their food, goals, weight, water, fasts, workouts and settings.\n{LOGGING}\n{COMPUTER_ASKS}\nThe user can see the diary in the Fud AI app on this computer, or with fud-ai web or fud-ai tui. choose_diary switches to the diary on their phone."
        ),
        Some(DiaryKind::Phone) => format!(
            "These tools use the real Fud AI calorie tracker on the user's phone: their diary, goals, weight, water, fasts, workouts and settings.\n{PHONE}\n{LOGGING}\n{ASKS}"
        ),
        None => format!(
            "These tools use the user's Fud AI calorie diary: food, goals, weight, water, fasts, workouts and settings. It isn't set up yet. It can be the Fud AI app on their phone (call connect_phone) or a diary on this computer without a phone (call choose_diary). Ask the user which one they want.\n{PHONE}\n{LOGGING}\n{ASKS}\nWith the diary on this computer: {COMPUTER_ASKS}"
        ),
    }
}

fn not_set_up() -> String {
    t!(
        "Fud AI isn't set up yet. Ask the user which diary they want:\n1. The Fud AI app on their phone. {} Once it is on the phone, call connect_phone.\n2. A diary on this computer, without a phone. Call choose_diary with diary: computer, or the user can set it up in the Fud AI app for Mac and Windows (https://www.fud-ai.app/download) or in the browser with fud-ai web.",
        get_app()
    )
}

fn own_tools() -> Vec<Value> {
    let tool = |name: &str,
                description: &str,
                properties: Value,
                required: Value,
                destructive: bool| {
        let mut schema = json!({ "type": "object", "properties": properties });
        if required.is_array() {
            schema["required"] = required;
        }
        json!({
            "name": name, "description": description, "inputSchema": schema,
            "annotations": { "title": tools::titled(name), "readOnlyHint": false, "destructiveHint": destructive, "openWorldHint": false },
        })
    };
    let text = |description: &str| json!({ "type": "string", "description": description });
    let none = Value::Null;
    vec![
        tool(
            "connect_phone",
            "Connect this computer to Fud AI on the user's phone. Needed once for each phone. First ask the user to open Fud AI → Settings → Connect to Computer, turn it on and keep that page open. Returns a code that the phone shows too.",
            json!({ "address": text("Only when the phone wasn't found: the address on the phone's Connect to Computer page") }),
            none.clone(),
            false,
        ),
        tool(
            "finish_connecting",
            "Call right after connect_phone, once you have told the user the code. Waits up to a minute for them to tap Allow on the phone.",
            json!({}),
            none.clone(),
            false,
        ),
        tool(
            "phones",
            "The phones this computer is connected to, and which one is in use. Give use to switch to another phone, or forget to remove one from this computer.",
            json!({ "use": text("Name of the phone to use"), "forget": text("Name of the phone to remove") }),
            none.clone(),
            true,
        ),
        tool(
            "saved_for_later",
            "What was logged while Fud AI wasn't open on the phone and still waits on this computer. It is added by itself when Fud AI is open again. Give remove to drop something before that.",
            json!({ "remove": text("The id of one of them, or all") }),
            none,
            true,
        ),
        tool(
            "choose_diary",
            "Choose which diary Fud AI uses on this computer: the one in the app on the user's phone, or one kept on this computer that works without a phone. Only when the user asked for it. Nothing is deleted or copied.",
            json!({ "diary": { "type": "string", "enum": ["phone", "computer"] } }),
            json!(["diary"]),
            false,
        ),
    ]
}

/// The phone asks the person itself. For the computer's diary the AI has to.
fn for_computer(mut tool: Value) -> Value {
    let name = tool["name"].as_str().unwrap_or_default().to_owned();
    let kind = tools::kind(&name);
    if needs_yes(kind) {
        let description = tool["description"].as_str().unwrap_or_default();
        tool["description"] =
            format!("{description} Nothing on this computer asks the user, so you have to: say exactly what will change and wait for their yes.").into();
        tool["inputSchema"]["properties"]["confirmed"] = json!({ "type": "boolean", "description": "true only after the user said yes to exactly this change" });
        match tool["inputSchema"]["required"].as_array_mut() {
            Some(required) => required.push("confirmed".into()),
            None => tool["inputSchema"]["required"] = json!(["confirmed"]),
        }
    }
    let mut hints = tools::shown(&tool);
    hints["description"] = tool["description"].clone();
    hints
}

fn needs_yes(kind: &str) -> bool {
    ["delete", "setting"].contains(&kind)
}

struct Server {
    current: Arc<Current>,
    out: mpsc::UnboundedSender<Value>,
}

/// Text for the AI, and whether something went wrong.
type Said = Result<String, String>;

impl Server {
    fn kind(&self) -> Option<DiaryKind> {
        self.current.is_set_up().then(|| self.current.kind())
    }

    fn tools(&self) -> Vec<Value> {
        let mut all = own_tools();
        if self.kind() == Some(DiaryKind::Computer) {
            // There is no phone screen to show something on.
            all.extend(
                tools::bundled()
                    .into_iter()
                    .filter(|tool| tools::kind(tool["name"].as_str().unwrap_or_default()) != "show")
                    .map(for_computer),
            );
        } else {
            all.extend(self.current.link.tools.list().iter().map(tools::shown));
        }
        all
    }

    async fn answer(&self, method: &str, params: &Value) -> Option<Value> {
        Some(match method {
            "initialize" => {
                let asked = params["protocolVersion"].as_str().unwrap_or_default();
                json!({
                    "protocolVersion": PROTOCOLS.iter().find(|version| **version == asked).unwrap_or(&PROTOCOLS[0]),
                    "capabilities": { "tools": { "listChanged": true } },
                    "serverInfo": { "name": "fud-ai", "title": "Fud AI", "version": tools::VERSION },
                    "instructions": instructions(self.kind()),
                })
            }
            "ping" => json!({}),
            "tools/list" => json!({ "tools": self.tools() }),
            "tools/call" => {
                let args = if params["arguments"].is_object() {
                    params["arguments"].clone()
                } else {
                    json!({})
                };
                self.call(params["name"].as_str().unwrap_or_default(), args)
                    .await
            }
            _ => return None,
        })
    }

    async fn call(&self, name: &str, args: Value) -> Value {
        let own = match name {
            "connect_phone" => Some(self.connect_phone(&args).await),
            "finish_connecting" => Some(self.finish_connecting().await),
            "phones" => Some(self.phones(&args).await),
            "saved_for_later" => Some(self.saved_for_later(&args).await),
            "choose_diary" => Some(self.choose_diary(&args).await),
            _ => None,
        };
        let said = |text: String| json!({ "type": "text", "text": text });
        let bad = |text: String| json!({ "content": [said(text)], "isError": true });
        match own {
            Some(Ok(text)) => return json!({ "content": [said(text)] }),
            Some(Err(text)) => return bad(text),
            None => {}
        }
        let answer = match self.kind() {
            None => return bad(not_set_up()),
            Some(DiaryKind::Phone) => match self.current.link.call(name, args).await {
                Ok(answer) => answer,
                Err(error) => return bad(reasons::explain(&error)),
            },
            Some(DiaryKind::Computer) => match self.on_computer(name, args).await {
                Ok(answer) => answer,
                Err(text) => return bad(text),
            },
        };
        let mut content = vec![said(answer.to_string())];
        content.extend(self.problems().map(said));
        let mut result = json!({ "content": content });
        if answer["ok"] == false {
            result["isError"] = true.into();
        }
        result
    }

    async fn on_computer(&self, name: &str, mut args: Value) -> Result<Value, String> {
        let is_known = tools::known(name).is_some_and(|tool| tool["kind"] != "show");
        if !is_known {
            return Err(t!("The diary on this computer has no {name}."));
        }
        let is_confirmed = args
            .as_object_mut()
            .and_then(|args| args.shift_remove("confirmed"))
            == Some(Value::Bool(true));
        if needs_yes(tools::kind(name)) && !is_confirmed {
            return Err(t!(
                "Nothing was changed. Tell the user exactly what {name} will change, ask them, and call it again with confirmed: true only after they said yes."
            ));
        }
        Ok(self.current.call(name, args).await)
    }

    /// Told once: things the phone turned down when it was open again.
    fn problems(&self) -> Option<String> {
        let later = &self.current.link.later;
        let failed: Vec<_> = later
            .all()
            .into_iter()
            .filter(|item| item.problem().is_some())
            .collect();
        let lines: Vec<String> = failed
            .iter()
            .map(|item| {
                later.remove(item);
                format!(
                    "{} {}: {}",
                    item.text("name"),
                    item.saved["arguments"],
                    item.problem().unwrap_or_default()
                )
            })
            .collect();
        (!lines.is_empty()).then(|| {
            t!(
                "Tell the user: this was saved for later, but Fud AI couldn't add it.\n{}",
                lines.join("\n")
            )
        })
    }

    async fn connect_phone(&self, args: &Value) -> Said {
        let code = self
            .current
            .link
            .pair(args["address"].as_str())
            .await
            .map_err(|error| reasons::explain(&error))?;
        let shown = format!(
            "{} {}",
            code.get(..3).unwrap_or_default(),
            code.get(3..).unwrap_or_default()
        );
        Ok(t!(
            "Fud AI on the phone is asking to allow this computer. Tell the user: check that the phone shows {shown}, then tap Allow. If the code is different, tap Don't Allow. Then call finish_connecting."
        ))
    }

    async fn finish_connecting(&self) -> Said {
        let answer = self.current.act("link_finish", json!({})).await;
        if answer["ok"] == false {
            let error = LinkError::because(
                answer["error"].as_str().unwrap_or("failed"),
                answer["message"].as_str().unwrap_or_default(),
            );
            return Err(reasons::explain(&error));
        }
        let mut text = t!(
            "Connected to Fud AI on {}. The user can leave the Connect to Computer page, but Fud AI has to stay open on screen while you use it.",
            answer["name"].as_str().unwrap_or("the phone")
        );
        if self.current.kind() == DiaryKind::Computer {
            text += &t!(
                " The diary on this computer is still the one in use. Ask the user whether to use the phone's instead, and call choose_diary if so."
            );
        } else if answer["move"]["asked"] == false
            && let Some(count) = answer["move"]["total"].as_u64().filter(|count| *count > 0)
        {
            text += &t!(
                " The phone's diary is in use now. The diary on this computer has {count} entries of its own and is kept. The user can add them to the phone with the command fud-ai link move."
            );
        }
        Ok(text)
    }

    async fn phones(&self, args: &Value) -> Said {
        let named = |field: &str| args[field].as_str().filter(|name| !name.trim().is_empty());
        for (field, action) in [("forget", "link_forget"), ("use", "link_use")] {
            if let Some(name) = named(field) {
                let answer = self.current.act(action, json!({ "phone": name })).await;
                if answer["ok"] == false {
                    return Err(t!(
                        "Something went wrong: {}",
                        answer["message"].as_str().unwrap_or_default()
                    ));
                }
            }
        }
        let link = &self.current.link;
        let known = link.book.all();
        let Some(first) = known.first() else {
            return Ok(if self.current.is_set_up() {
                t!("No phone is connected. The diary on this computer is in use.")
            } else {
                not_set_up()
            });
        };
        let list = known.iter().map(name_of).collect::<Vec<_>>().join(", ");
        let mut text = match link.connect().await {
            Ok(phone) => t!("Using {}. Connected phones: {list}.", name_of(&phone)),
            Err(error) => t!(
                "Connected phones: {list}. {} is the one in use, and it can't be reached now. {}",
                name_of(first),
                reasons::explain(&error)
            ),
        };
        if self.current.kind() == DiaryKind::Computer {
            text += &t!(
                " But the user chose the diary on this computer, so the tools use that one. choose_diary changes it."
            );
        }
        Ok(text)
    }

    async fn saved_for_later(&self, args: &Value) -> Said {
        let answer = self.current.act("link_later", args.clone()).await;
        if answer["ok"] == false {
            return Err(t!(
                "Something went wrong: {}",
                answer["message"].as_str().unwrap_or_default()
            ));
        }
        let link = &self.current.link;
        let phones = link.book.all();
        let rows = link.later.all().into_iter().map(|item| {
            let mut row = json!({ "id": item.text("key"), "tool": item.text("name"), "arguments": item.saved["arguments"] });
            if let Some(phone) = phones.iter().find(|phone| phone["id"] == item.saved["phone"]) {
                row["phone"] = name_of(phone).into();
            }
            row["saved_at"] = item.saved["savedAt"].as_i64().map(iso).into();
            if let Some(problem) = item.problem() {
                row["not_added"] = problem.into();
            }
            row
        });
        Ok(Value::Array(rows.collect()).to_string())
    }

    async fn choose_diary(&self, args: &Value) -> Said {
        let diary = args["diary"].as_str().unwrap_or_default();
        let answer = self
            .current
            .act("link_use", json!({ "diary": diary }))
            .await;
        if answer["error"] == "not_paired" {
            return Err(reasons::explain(&LinkError::new("not_paired")));
        }
        if answer["ok"] == false {
            return Err(answer["message"].as_str().unwrap_or_default().into());
        }
        if diary == "phone" {
            return Ok(t!(
                "The diary on the user's phone is in use now. The one on this computer is kept."
            ));
        }
        let state = self.current.view("state", json!({})).await;
        if state["ok"] == false {
            return Err(state["message"].as_str().unwrap_or_default().into());
        }
        let next = if state["onboarded"] == false {
            t!(
                " It is new, so its goals aren't theirs yet: the user can set them in the Fud AI app on this computer or with fud-ai web, or you can ask for sex, birthday, height, weight, activity and goal and save them with update_profile and log_weight."
            )
        } else {
            String::new()
        };
        Ok(t!(
            "The diary on this computer is in use now, in every app here.{next}"
        ))
    }
}

/// Answers until the AI app closes its side.
pub async fn serve(
    current: Arc<Current>,
    input: impl AsyncRead + Unpin,
    output: impl AsyncWrite + Unpin + Send + 'static,
) -> anyhow::Result<()> {
    let (out, mut lines) = mpsc::unbounded_channel::<Value>();
    let writing = tokio::spawn(async move {
        let mut output = output;
        while let Some(message) = lines.recv().await {
            let mut line = message.to_string();
            line.push('\n');
            if output.write_all(line.as_bytes()).await.is_err() || output.flush().await.is_err() {
                return;
            }
        }
    });
    let server = Arc::new(Server {
        current: current.clone(),
        out: out.clone(),
    });
    let telling = tokio::spawn(tell_new_tools(server.clone()));
    let mut running = JoinSet::new();
    let mut input = BufReader::new(input).split(b'\n');
    // Finished ones are cleared away as new messages come.
    while let Some(line) = input.next_segment().await? {
        while running.try_join_next().is_some() {}
        if line.iter().all(u8::is_ascii_whitespace) {
            continue;
        }
        let Ok(message) = serde_json::from_slice::<Value>(&line) else {
            let _ = out.send(json!({ "jsonrpc": "2.0", "id": null, "error": { "code": -32700, "message": "Parse error" } }));
            continue;
        };
        // Notifications and answers need none.
        let (Some(id), Some(method)) = (
            message.get("id").cloned(),
            message["method"].as_str().map(String::from),
        ) else {
            continue;
        };
        let server = server.clone();
        running.spawn(async move {
            let mut reply = json!({ "jsonrpc": "2.0", "id": id });
            match server.answer(&method, &message["params"]).await {
                Some(result) => reply["result"] = result,
                None => reply["error"] = json!({ "code": -32601, "message": "Method not found" }),
            }
            let _ = server.out.send(reply);
        });
    }
    let _ = timeout(LAST_WORDS, async {
        while running.join_next().await.is_some() {}
    })
    .await;
    running.shutdown().await;
    telling.abort();
    let _ = telling.await;
    drop((server, out));
    let _ = timeout(LAST_WORDS, writing).await;
    Ok(())
}

async fn tell_new_tools(server: Arc<Server>) {
    let (mut events, mut changes) = (server.current.link.events(), server.current.changes());
    let mut kind = server.kind();
    loop {
        let has_new_tools = tokio::select! {
            event = events.recv() => matches!(event, Ok(Event::Tools)) && server.kind() != Some(DiaryKind::Computer),
            _ = changes.recv() => {
                let before = std::mem::replace(&mut kind, server.kind());
                (before == Some(DiaryKind::Computer)) != (kind == Some(DiaryKind::Computer))
            }
        };
        if has_new_tools {
            let _ = server
                .out
                .send(json!({ "jsonrpc": "2.0", "method": "notifications/tools/list_changed" }));
        }
    }
}

/// Over standard input and output.
pub async fn run(folder: &Path) -> anyhow::Result<()> {
    let current = Current::open(folder);
    serve(current, tokio::io::stdin(), tokio::io::stdout()).await
}
