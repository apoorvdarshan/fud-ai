//! One turn with a model over HTTP, in the format its service speaks.
use std::{sync::Arc, time::Duration};

use base64::{Engine, prelude::BASE64_STANDARD};
use fud_types::Photo;
use serde_json::{Map, Value, json};
use tokio::sync::mpsc;

use crate::{
    catalog::{ANSWER_TOKENS, Format, Kind as Sort, Provider, THINKING_TOKENS, gemini_thinking},
    error::{AiError, Kind, Result, classify},
    http::{self, GEMINI_WAITS, Sse, WAITS},
    net::{Client, RequestBuilder, Url, header::HeaderValue},
};

/// Which model answers, and how to reach it.
#[derive(Clone)]
pub struct Target {
    pub provider: &'static Provider,
    pub model: String,
    pub base_url: String,
    pub key: Option<String>,
}

#[derive(Clone, Debug, PartialEq)]
pub struct Call {
    pub id: String,
    pub name: String,
    pub args: Value,
}

#[derive(Clone)]
pub enum Message {
    User {
        text: String,
        photos: Arc<[Photo]>,
    },
    Assistant(String),
    /// The model's own turn, given back exactly as it came.
    Native(Vec<Value>),
    Results(Vec<(Call, String)>),
}

#[derive(Clone, Default)]
pub struct Request {
    pub system: String,
    pub messages: Vec<Message>,
    /// `{name, description, parameters}`
    pub tools: Arc<[Value]>,
    /// The answer has to be a JSON object.
    pub json: bool,
    /// Another model can take over, so don't wait long for this one.
    pub more_left: bool,
}

#[derive(Debug, Default)]
pub struct Reply {
    pub text: String,
    pub calls: Vec<Call>,
    pub native: Vec<Value>,
    pub truncated: bool,
    /// It only thought and never answered.
    pub only_thought: bool,
}

/// Text as it is written.
pub type Deltas = mpsc::UnboundedSender<String>;

pub fn user(text: impl Into<String>, photos: Arc<[Photo]>) -> Message {
    Message::User {
        text: text.into(),
        photos,
    }
}

pub async fn ask(
    client: &Client,
    target: &Target,
    request: &Request,
    deltas: Option<&Deltas>,
) -> Result<Reply> {
    let has_photos = request
        .messages
        .iter()
        .any(|message| matches!(message, Message::User { photos, .. } if !photos.is_empty()));
    if has_photos && target.provider.sees(&target.model) == Some(false) {
        return Err(Kind::NoVision.into());
    }
    let reply = turn(client, target, request, deltas, false).await?;
    if !reply.truncated && !reply.only_thought {
        return finished(reply);
    }
    // Once more, asking for less.
    let reply = turn(client, target, request, None, true).await?;
    if reply.truncated || reply.only_thought {
        return Err(Kind::Truncated.into());
    }
    finished(reply)
}

fn finished(reply: Reply) -> Result<Reply> {
    if reply.text.trim().is_empty() && reply.calls.is_empty() {
        Err(Kind::Unreadable.into())
    } else {
        Ok(reply)
    }
}

async fn turn(
    client: &Client,
    target: &Target,
    request: &Request,
    deltas: Option<&Deltas>,
    compact: bool,
) -> Result<Reply> {
    let stream = deltas.is_some();
    let responses = matches!(target.provider.id, "openai" | "gmi")
        && !request.tools.is_empty()
        && target.provider.needs_responses_for_tools(&target.model);
    let base = &target.base_url;
    let (url, body) = match target.provider.format {
        Format::Gemini => {
            let method = if stream {
                "streamGenerateContent?alt=sse"
            } else {
                "generateContent"
            };
            (
                format!("{base}/models/{}:{method}", target.model),
                gemini_body(target, request, compact),
            )
        }
        Format::Anthropic => (
            format!("{base}/messages"),
            anthropic_body(target, request, compact, stream),
        ),
        Format::OpenAi if responses => (
            format!("{base}/responses"),
            responses_body(target, request, compact, stream),
        ),
        Format::OpenAi => (
            format!("{base}/chat/completions"),
            chat_body(target, request, compact, stream),
        ),
        Format::Speech => return Err(Kind::Generic.into()),
    };
    let url = Url::parse(&url).map_err(|_| Kind::Address)?;
    let body = serde_json::to_vec(&body).map_err(|_| Kind::Generic)?;
    if target
        .provider
        .request_limit()
        .is_some_and(|limit| body.len() > limit)
    {
        return Err(Kind::TooLarge.into());
    }
    let slow = matches!(target.provider.kind, Sort::Local | Sort::Custom);
    let sent = signed(client.post(url), target)
        .header("content-type", "application/json")
        // Local models can take minutes before the first word.
        .timeout(Duration::from_secs(if slow { 600 } else { 180 }))
        .body(body);
    let waits: &[u64] = if target.provider.format == Format::Gemini {
        &GEMINI_WAITS
    } else {
        &WAITS
    };
    let response = http::send(sent, request.more_left, waits).await?;

    let mut whole = if stream && http::is_stream(&response) {
        let mut events = Sse::new(response);
        let mut gathered = Gathered::default();
        while let Some(event) = events.next().await? {
            if let Some(error) = event_error(&event) {
                return Err(error);
            }
            let text = match target.provider.format {
                Format::Gemini => gathered.gemini(event),
                Format::Anthropic => gathered.anthropic(event),
                _ if responses => gathered.responses(event),
                _ => gathered.chat(event),
            };
            if let (Some(text), Some(deltas)) = (text, deltas) {
                let _ = deltas.send(text);
            }
        }
        gathered.whole
    } else {
        http::read_json(response).await?
    };
    if let Some(error) = event_error(&whole) {
        return Err(error);
    }
    match target.provider.format {
        Format::Gemini => read_gemini(&mut whole),
        Format::Anthropic => read_anthropic(&mut whole),
        _ if responses => read_responses(&mut whole),
        _ => read_chat(&mut whole),
    }
}

/// The service's own way to send the key, and who is asking.
pub fn signed(request: RequestBuilder, target: &Target) -> RequestBuilder {
    let request = match target.provider.id {
        "openrouter" => request
            .header("HTTP-Referer", "https://github.com/apoorvdarshan/fud-ai")
            .header("X-Title", "Fud AI"),
        _ => request,
    };
    let Some(key) = &target.key else {
        return request;
    };
    let (name, value) = match target.provider.format {
        Format::Gemini => ("x-goog-api-key", key.clone()),
        Format::Anthropic => ("x-api-key", key.clone()),
        _ if target.provider.id == "deepgram" => ("authorization", format!("Token {key}")),
        _ if target.provider.id == "assemblyai" => ("authorization", key.clone()),
        _ if target.provider.id == "elevenlabs" => ("xi-api-key", key.clone()),
        _ => ("authorization", format!("Bearer {key}")),
    };
    let request = if target.provider.format == Format::Anthropic {
        let request = request.header("anthropic-version", "2023-06-01");
        // Claude refuses browsers without it. The key is the person's own and stays with them.
        if cfg!(target_family = "wasm") {
            request.header("anthropic-dangerous-direct-browser-access", "true")
        } else {
            request
        }
    } else {
        request
    };
    match HeaderValue::from_str(&value) {
        Ok(mut value) => {
            value.set_sensitive(true);
            request.header(name, value)
        }
        // The service will say that the key is missing.
        Err(_) => request,
    }
}

fn data_url(photo: &Photo) -> String {
    format!(
        "data:{};base64,{}",
        photo.mime,
        BASE64_STANDARD.encode(&photo.data)
    )
}

const COMPACT_JSON: &str = "IMPORTANT: The previous response did not contain a complete answer. Return only the requested compact JSON object, with no reasoning, explanation, or markdown. Keep the complete response under 2048 tokens.";
const COMPACT_TEXT: &str = "IMPORTANT: The previous response was cut off. Answer in a few short sentences, with no reasoning.";

/// The messages, with a request to be brief on the second try.
fn messages(request: &Request, compact: bool) -> Vec<Message> {
    let mut messages = request.messages.clone();
    if compact {
        let more = if request.json {
            COMPACT_JSON
        } else {
            COMPACT_TEXT
        };
        match messages.last_mut() {
            Some(Message::User { text, .. }) => *text = format!("{text}\n\n{more}"),
            _ => messages.push(user(more, Arc::default())),
        }
    }
    messages
}

fn put(body: &mut Value, more: impl IntoIterator<Item = (&'static str, Value)>) {
    for (key, value) in more {
        body[key] = value;
    }
}

// MARK: OpenAI-compatible

fn chat_body(target: &Target, request: &Request, compact: bool, stream: bool) -> Value {
    let mut list = Vec::new();
    if !request.system.is_empty() {
        list.push(json!({ "role": "system", "content": request.system }));
    }
    for message in messages(request, compact) {
        match message {
            Message::User { text, photos } if photos.is_empty() => list.push(json!({ "role": "user", "content": text })),
            Message::User { text, photos } => {
                let mut content: Vec<Value> =
                    photos.iter().map(|photo| json!({ "type": "image_url", "image_url": { "url": data_url(photo) } })).collect();
                content.push(json!({ "type": "text", "text": text }));
                list.push(json!({ "role": "user", "content": content }));
            }
            Message::Assistant(text) => list.push(json!({ "role": "assistant", "content": text })),
            Message::Native(items) => list.extend(items),
            Message::Results(results) => list.extend(
                results.into_iter().map(|(call, result)| json!({ "role": "tool", "tool_call_id": call.id, "content": result })),
            ),
        }
    }
    let provider = target.provider;
    let mut body = json!({ "model": target.model, "messages": list });
    body[provider.token_limit_key(&target.model)] = provider.token_limit(&target.model).into();
    if stream {
        body["stream"] = true.into();
    }
    if !request.tools.is_empty() {
        body["tools"] = request
            .tools
            .iter()
            .map(|tool| json!({ "type": "function", "function": tool }))
            .collect();
        body["tool_choice"] = "auto".into();
    }
    put(
        &mut body,
        provider.extra_body(
            &target.model,
            &target.base_url,
            !request.tools.is_empty(),
            compact,
            request.json,
        ),
    );
    body
}

fn read_chat(whole: &mut Value) -> Result<Reply> {
    let mut choice = whole["choices"]
        .as_array_mut()
        .filter(|choices| !choices.is_empty())
        .map(|choices| choices.swap_remove(0))
        .ok_or(Kind::Unreadable)?;
    if choice["finish_reason"] == "error" {
        return Err(Kind::Generic.into());
    }
    let mut message = choice["message"].take();
    let text =
        match &message["content"] {
            Value::String(text) => without_thoughts(text).to_owned(),
            Value::Array(parts) => join(parts.iter().filter(|part| {
                matches!(part["type"].as_str(), None | Some("text" | "output_text"))
            })),
            _ => String::new(),
        };
    let calls: Vec<Call> = message["tool_calls"]
        .as_array()
        .into_iter()
        .flatten()
        .enumerate()
        .filter_map(|(at, call)| {
            Some(Call {
                id: call["id"]
                    .as_str()
                    .filter(|id| !id.is_empty())
                    .map_or_else(|| format!("call_{at}"), str::to_owned),
                name: call["function"]["name"].as_str()?.to_owned(),
                args: arguments(&call["function"]["arguments"]),
            })
        })
        .collect();
    // The ids have to match the results sent back.
    for (at, call) in calls.iter().enumerate() {
        if message["tool_calls"][at]["id"]
            .as_str()
            .is_none_or(str::is_empty)
        {
            message["tool_calls"][at]["id"] = call.id.as_str().into();
        }
    }
    if message["role"].is_null() {
        message["role"] = "assistant".into();
    }
    let thought = ["reasoning", "reasoning_content", "reasoning_details"]
        .iter()
        .any(|key| match &message[key] {
            Value::String(text) => !text.is_empty(),
            Value::Array(list) => !list.is_empty(),
            _ => false,
        });
    Ok(Reply {
        truncated: choice["finish_reason"] == "length",
        only_thought: text.trim().is_empty() && calls.is_empty() && thought,
        text,
        calls,
        native: vec![message],
    })
}

/// Arguments come as text or, from some servers, as an object. `null` is unreadable.
fn arguments(value: &Value) -> Value {
    match value {
        Value::String(text) if text.trim().is_empty() => json!({}),
        Value::String(text) => serde_json::from_str(text)
            .ok()
            .filter(Value::is_object)
            .unwrap_or_default(),
        Value::Object(_) => value.clone(),
        _ => json!({}),
    }
}

/// Local servers can leave a model's thoughts in the text.
pub fn without_thoughts(text: &str) -> &str {
    match text.trim_start().strip_prefix("<think>") {
        Some(rest) => rest
            .split_once("</think>")
            .map_or("", |(_, answer)| answer)
            .trim_start(),
        None => text,
    }
}

fn join<'a>(parts: impl Iterator<Item = &'a Value>) -> String {
    parts
        .filter_map(|part| part["text"].as_str())
        .filter(|text| !text.trim().is_empty())
        .collect::<Vec<_>>()
        .join("\n")
}

// MARK: OpenAI Responses

fn responses_body(target: &Target, request: &Request, compact: bool, stream: bool) -> Value {
    let mut input = Vec::new();
    for message in messages(request, compact) {
        match message {
            Message::User { text, photos } => {
                let mut content = vec![json!({ "type": "input_text", "text": text })];
                content.extend(photos.iter().map(|photo| json!({ "type": "input_image", "detail": "auto", "image_url": data_url(photo) })));
                input.push(json!({ "role": "user", "content": content }));
            }
            Message::Assistant(text) => input.push(json!({ "role": "assistant", "content": text })),
            Message::Native(items) => input.extend(items),
            Message::Results(results) => input.extend(
                results.into_iter().map(|(call, result)| json!({ "type": "function_call_output", "call_id": call.id, "output": result })),
            ),
        }
    }
    let tools: Vec<Value> = request
        .tools
        .iter()
        .map(|tool| {
            let mut tool = tool.clone();
            tool["type"] = "function".into();
            tool["strict"] = false.into();
            tool
        })
        .collect();
    json!({
        "model": target.model, "instructions": request.system, "input": input, "tools": tools, "tool_choice": "auto",
        "max_output_tokens": ANSWER_TOKENS + THINKING_TOKENS, "reasoning": { "effort": "low" }, "store": false,
        "include": ["reasoning.encrypted_content"], "stream": stream,
    })
}

fn read_responses(whole: &mut Value) -> Result<Reply> {
    let truncated = whole["status"] == "incomplete";
    let Value::Array(items) = whole["output"].take() else {
        return Err(Kind::Unreadable.into());
    };
    let mut reply = Reply {
        truncated,
        ..Reply::default()
    };
    for item in &items {
        match item["type"].as_str() {
            Some("function_call") => reply.calls.push(Call {
                id: item["call_id"].as_str().ok_or(Kind::Unreadable)?.to_owned(),
                name: item["name"].as_str().ok_or(Kind::Unreadable)?.to_owned(),
                args: arguments(&item["arguments"]),
            }),
            Some("message") => {
                reply.text += &join(
                    item["content"]
                        .as_array()
                        .into_iter()
                        .flatten()
                        .filter(|part| part["type"] == "output_text"),
                )
            }
            _ => {}
        }
    }
    reply.native = items;
    Ok(reply)
}

// MARK: Anthropic

fn anthropic_body(target: &Target, request: &Request, compact: bool, stream: bool) -> Value {
    let mut list = Vec::new();
    for message in messages(request, compact) {
        match message {
            Message::User { text, photos } => {
                let mut content: Vec<Value> = photos.iter().map(|photo| json!({ "type": "image", "source": {
                    "type": "base64", "media_type": photo.mime, "data": BASE64_STANDARD.encode(&photo.data) } })).collect();
                content.push(json!({ "type": "text", "text": text }));
                list.push(json!({ "role": "user", "content": content }));
            }
            Message::Assistant(text) => list.push(json!({ "role": "assistant", "content": text })),
            Message::Native(content) => {
                list.push(json!({ "role": "assistant", "content": content }))
            }
            Message::Results(results) => {
                let content: Vec<Value> =
                    results.into_iter().map(|(call, result)| json!({ "type": "tool_result", "tool_use_id": call.id, "content": result })).collect();
                list.push(json!({ "role": "user", "content": content }));
            }
        }
    }
    let mut body = json!({ "model": target.model, "max_tokens": target.provider.token_limit(&target.model), "messages": list });
    if stream {
        body["stream"] = true.into();
    }
    if !request.system.is_empty() {
        body["system"] = request.system.as_str().into();
    }
    if !request.tools.is_empty() {
        body["tools"] = request.tools.iter().map(|tool| json!({
            "name": tool["name"], "description": tool["description"], "input_schema": tool["parameters"] })).collect();
    }
    if let Some(effort) = target.provider.anthropic_effort(&target.model) {
        body["output_config"] = effort;
    }
    body
}

fn read_anthropic(whole: &mut Value) -> Result<Reply> {
    let Value::Array(content) = whole["content"].take() else {
        return Err(Kind::Unreadable.into());
    };
    let calls = content
        .iter()
        .filter(|block| block["type"] == "tool_use")
        .filter_map(|block| {
            Some(Call {
                id: block["id"].as_str()?.to_owned(),
                name: block["name"].as_str()?.to_owned(),
                args: if block["input"].is_object() {
                    block["input"].clone()
                } else {
                    json!({})
                },
            })
        })
        .collect();
    let text = join(content.iter().filter(|block| block["type"] == "text"));
    Ok(Reply {
        text,
        calls,
        native: content,
        truncated: whole["stop_reason"] == "max_tokens",
        only_thought: false,
    })
}

// MARK: Gemini

fn gemini_body(target: &Target, request: &Request, compact: bool) -> Value {
    let mut contents = Vec::new();
    for message in messages(request, compact) {
        let (role, parts) = match message {
            Message::User { text, photos } => {
                let mut parts: Vec<Value> = photos
                    .iter()
                    .map(|photo| {
                        json!({ "inlineData": {
                    "mimeType": photo.mime, "data": BASE64_STANDARD.encode(&photo.data) } })
                    })
                    .collect();
                parts.push(json!({ "text": text }));
                ("user", parts)
            }
            Message::Assistant(text) => ("model", vec![json!({ "text": text })]),
            Message::Native(parts) => ("model", parts),
            Message::Results(results) => (
                "user",
                results
                    .into_iter()
                    .map(|(call, result)| {
                        let content =
                            serde_json::from_str(&result).unwrap_or(Value::String(result));
                        let mut response =
                            json!({ "name": call.name, "response": { "content": content } });
                        if !call.id.is_empty() {
                            response["id"] = call.id.into();
                        }
                        json!({ "functionResponse": response })
                    })
                    .collect(),
            ),
        };
        contents.push(json!({ "role": role, "parts": parts }));
    }
    let level = gemini_thinking(&target.model);
    let mut config = Map::new();
    let room = if level.is_some_and(|level| level != "minimal") {
        THINKING_TOKENS
    } else {
        0
    };
    config.insert("maxOutputTokens".into(), (ANSWER_TOKENS + room).into());
    if request.json {
        config.insert("responseMimeType".into(), "application/json".into());
    }
    if let Some(level) = level {
        config.insert("thinkingConfig".into(), json!({ "thinkingLevel": level }));
    }
    let mut body = json!({ "contents": contents, "generationConfig": config });
    if !request.system.is_empty() {
        body["systemInstruction"] = json!({ "parts": [{ "text": request.system }] });
    }
    if !request.tools.is_empty() {
        // Gemini refuses an object without properties.
        let tools: Vec<Value> = request
            .tools
            .iter()
            .map(|tool| {
                let mut tool = tool.clone();
                if tool["parameters"]["properties"]
                    .as_object()
                    .is_none_or(Map::is_empty)
                    && let Some(tool) = tool.as_object_mut()
                {
                    tool.shift_remove("parameters");
                }
                tool
            })
            .collect();
        body["tools"] = json!([{ "functionDeclarations": tools }]);
    }
    body
}

fn read_gemini(whole: &mut Value) -> Result<Reply> {
    let candidate = &mut whole["candidates"][0];
    let truncated = candidate["finishReason"] == "MAX_TOKENS";
    let parts = match candidate["content"]["parts"].take() {
        Value::Array(parts) => parts,
        _ if truncated => Vec::new(),
        _ => return Err(Kind::Unreadable.into()),
    };
    let text: String = parts
        .iter()
        .filter(|part| part["thought"] != true)
        .filter_map(|part| part["text"].as_str())
        .collect();
    let calls = parts
        .iter()
        .filter_map(|part| part.get("functionCall"))
        .filter_map(|call| {
            Some(Call {
                id: call["id"].as_str().unwrap_or_default().to_owned(),
                name: call["name"].as_str()?.to_owned(),
                args: if call["args"].is_object() {
                    call["args"].clone()
                } else {
                    json!({})
                },
            })
        })
        .collect();
    Ok(Reply {
        text: text.trim().to_owned(),
        calls,
        native: parts,
        truncated,
        only_thought: false,
    })
}

// MARK: Streams

/// An error inside an answer that started well.
fn event_error(event: &Value) -> Option<AiError> {
    let error = match event {
        Value::Object(map)
            if map
                .get("type")
                .is_some_and(|kind| kind == "response.failed") =>
        {
            &event["response"]["error"]
        }
        Value::Object(map) => map.get("error")?,
        _ => return None,
    };
    if error.is_null() {
        return None;
    }
    let code = error["code"]
        .as_u64()
        .or_else(|| error["code"].as_str()?.parse().ok());
    let status = match error["type"].as_str() {
        Some("overloaded_error") => 529,
        Some("rate_limit_error") => 429,
        _ => code
            .and_then(|code| u16::try_from(code).ok())
            .unwrap_or(500),
    };
    Some(classify(status, &error.to_string()))
}

/// Puts a stream together to the answer a request without streaming gets.
#[derive(Default)]
struct Gathered {
    whole: Value,
    /// Of an OpenAI-compatible stream, how much of the text was already passed on.
    sent: usize,
}

impl Gathered {
    fn chat(&mut self, mut event: Value) -> Option<String> {
        if self.whole.is_null() {
            self.whole =
                json!({ "choices": [{ "message": { "role": "assistant", "content": "" } }] });
        }
        let new = event["choices"].as_array_mut()?.first_mut()?.take();
        let choice = &mut self.whole["choices"][0];
        if new["finish_reason"].is_string() {
            choice["finish_reason"] = new["finish_reason"].clone();
        }
        let message = &mut choice["message"];
        // A server that ignores `stream` in all but its format sends the whole message.
        let delta = if new["delta"].is_object() {
            &new["delta"]
        } else {
            &new["message"]
        };
        for (key, value) in delta.as_object()? {
            match (key.as_str(), value) {
                ("tool_calls", Value::Array(calls)) => {
                    calls.iter().for_each(|call| add_call(message, call))
                }
                ("role", _) | (_, Value::Null) => {}
                (_, Value::String(text)) => match &mut message[key] {
                    Value::String(all) => all.push_str(text),
                    slot => *slot = value.clone(),
                },
                (_, Value::Array(list)) => match &mut message[key] {
                    Value::Array(all) => all.extend(list.iter().cloned()),
                    slot => *slot = value.clone(),
                },
                _ => message[key] = value.clone(),
            }
        }
        let text = message["content"].as_str()?;
        // The start decides whether these are thoughts.
        if text.len() < 7 && "<think>".starts_with(text.trim_start()) {
            return None;
        }
        let text = without_thoughts(text);
        let fresh = text.get(self.sent..)?.to_owned();
        self.sent = text.len();
        (!fresh.is_empty()).then_some(fresh)
    }

    fn responses(&mut self, mut event: Value) -> Option<String> {
        match event["type"].as_str()? {
            "response.output_text.delta" => event["delta"].as_str().map(str::to_owned),
            "response.completed" | "response.incomplete" => {
                self.whole = event["response"].take();
                None
            }
            _ => None,
        }
    }

    fn anthropic(&mut self, mut event: Value) -> Option<String> {
        if self.whole.is_null() {
            self.whole = json!({ "content": [] });
        }
        let blocks = self.whole["content"].as_array_mut()?;
        match event["type"].as_str()? {
            "content_block_start" => {
                blocks.push(event["content_block"].take());
                None
            }
            "content_block_delta" => {
                let block = blocks.last_mut()?;
                let delta = &event["delta"];
                let (from, to) = match delta["type"].as_str()? {
                    "text_delta" => ("text", "text"),
                    "thinking_delta" => ("thinking", "thinking"),
                    "signature_delta" => ("signature", "signature"),
                    "input_json_delta" => ("partial_json", "partial"),
                    _ => return None,
                };
                let text = delta[from].as_str()?;
                match &mut block[to] {
                    Value::String(all) => all.push_str(text),
                    slot => *slot = text.into(),
                }
                (to == "text").then(|| text.to_owned())
            }
            "content_block_stop" => {
                let block = blocks.last_mut()?.as_object_mut()?;
                if let Some(Value::String(input)) = block.shift_remove("partial") {
                    block.insert("input".into(), arguments(&input.into()));
                }
                None
            }
            "message_delta" => {
                self.whole["stop_reason"] = event["delta"]["stop_reason"].take();
                None
            }
            _ => None,
        }
    }

    fn gemini(&mut self, mut event: Value) -> Option<String> {
        if self.whole.is_null() {
            self.whole = json!({ "candidates": [{ "content": { "parts": [] } }] });
        }
        let new = &mut event["candidates"][0];
        if new["finishReason"].is_string() {
            self.whole["candidates"][0]["finishReason"] = new["finishReason"].take();
        }
        let Value::Array(parts) = new["content"]["parts"].take() else {
            return None;
        };
        let text: String = parts
            .iter()
            .filter(|part| part["thought"] != true)
            .filter_map(|part| part["text"].as_str())
            .collect();
        self.whole["candidates"][0]["content"]["parts"]
            .as_array_mut()?
            .extend(parts);
        (!text.is_empty()).then_some(text)
    }
}

/// Tool calls arrive in pieces that belong together by index or, without one, by order.
fn add_call(message: &mut Value, piece: &Value) {
    if !message["tool_calls"].is_array() {
        message["tool_calls"] = json!([]);
    }
    let Some(calls) = message["tool_calls"].as_array_mut() else {
        return;
    };
    let new_id = piece["id"].as_str().is_some_and(|id| !id.is_empty());
    let known = match piece["index"].as_u64() {
        Some(index) => calls.iter().position(|call| call["index"] == index),
        None if new_id => None,
        None => calls.len().checked_sub(1),
    };
    let Some(call) = known.map(|at| &mut calls[at]) else {
        calls.push(piece.clone());
        return;
    };
    for (key, value) in piece["function"].as_object().into_iter().flatten() {
        match (&mut call["function"][key], value) {
            (Value::String(all), Value::String(text)) if key == "arguments" => all.push_str(text),
            (slot @ Value::Null, value) => *slot = value.clone(),
            _ => {}
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn gather(
        events: &[Value],
        step: fn(&mut Gathered, Value) -> Option<String>,
    ) -> (Value, String) {
        let mut gathered = Gathered::default();
        let text = events
            .iter()
            .filter_map(|event| step(&mut gathered, event.clone()))
            .collect();
        (gathered.whole, text)
    }

    #[test]
    fn tool_calls_in_pieces() {
        let events = [
            json!({ "choices": [{ "delta": { "role": "assistant", "content": null, "tool_calls": [{ "index": 0, "id": "a", "type": "function", "function": { "name": "get_steps", "arguments": "" } }] } }] }),
            json!({ "choices": [{ "delta": { "tool_calls": [{ "index": 0, "function": { "arguments": "{\"from\":" } }] } }] }),
            json!({ "choices": [{ "delta": { "tool_calls": [{ "index": 0, "function": { "arguments": "\"x\"}" } }] }, "finish_reason": "tool_calls" }] }),
        ];
        let (mut whole, _) = gather(&events, Gathered::chat);
        let reply = read_chat(&mut whole).unwrap();
        assert_eq!(
            reply.calls,
            [Call {
                id: "a".into(),
                name: "get_steps".into(),
                args: json!({ "from": "x" })
            }]
        );
    }

    #[test]
    fn thoughts_stay_out_of_the_text() {
        let events = ["<thi", "nk>hm", "m</think>\n", "Hello", " you"]
            .map(|text| json!({ "choices": [{ "delta": { "content": text } }] }));
        let (mut whole, text) = gather(&events, Gathered::chat);
        assert_eq!(text, "Hello you");
        assert_eq!(read_chat(&mut whole).unwrap().text, "Hello you");
    }

    #[test]
    fn claude_and_gemini_streams() {
        let events = [
            json!({ "type": "message_start", "message": {} }),
            json!({ "type": "content_block_start", "index": 0, "content_block": { "type": "text", "text": "" } }),
            json!({ "type": "content_block_delta", "index": 0, "delta": { "type": "text_delta", "text": "Hi" } }),
            json!({ "type": "content_block_stop", "index": 0 }),
            json!({ "type": "content_block_start", "index": 1, "content_block": { "type": "tool_use", "id": "t", "name": "n", "input": {} } }),
            json!({ "type": "content_block_delta", "index": 1, "delta": { "type": "input_json_delta", "partial_json": "{\"a\":1}" } }),
            json!({ "type": "content_block_stop", "index": 1 }),
            json!({ "type": "message_delta", "delta": { "stop_reason": "tool_use" } }),
        ];
        let (mut whole, text) = gather(&events, Gathered::anthropic);
        let reply = read_anthropic(&mut whole).unwrap();
        assert_eq!(
            (text.as_str(), &reply.calls[0].args),
            ("Hi", &json!({ "a": 1 }))
        );
        assert_eq!(
            reply.native[1],
            json!({ "type": "tool_use", "id": "t", "name": "n", "input": { "a": 1 } })
        );

        let events = [
            json!({ "candidates": [{ "content": { "parts": [{ "text": "thinking", "thought": true }, { "text": "Hel" }] } }] }),
            json!({ "candidates": [{ "content": { "parts": [{ "text": "lo", "thoughtSignature": "s" }] }, "finishReason": "STOP" }] }),
        ];
        let (mut whole, text) = gather(&events, Gathered::gemini);
        assert_eq!(text, "Hello");
        assert_eq!(read_gemini(&mut whole).unwrap().text, "Hello");
    }
}
