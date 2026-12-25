//! One AI that can be asked something, whatever it is.
use std::sync::Arc;

use async_trait::async_trait;
use fud_types::Photo;
use reqwest::Client;

use crate::{
    coach::Model,
    error::{Kind, Result},
    programs::{self, Places, Program, Question},
    wire::{self, Deltas, Message, Reply, Request, Target, without_thoughts},
};

#[derive(Clone)]
pub enum Way {
    Service(Target),
    Program(&'static Program, String),
}

pub struct Engine<'a> {
    pub client: &'a Client,
    pub places: &'a Places,
    pub way: Way,
}

impl Engine<'_> {
    pub fn name(&self) -> &'static str {
        match &self.way {
            Way::Service(target) => target.provider.name,
            Way::Program(program, _) => program.name,
        }
    }

    pub fn ids(&self) -> (&'static str, &str) {
        match &self.way {
            Way::Service(target) => (target.provider.id, &target.model),
            Way::Program(program, model) => (program.id, model),
        }
    }
}

#[async_trait]
impl Model for Engine<'_> {
    fn has_tools(&self) -> bool {
        matches!(self.way, Way::Service(_))
    }

    async fn ask(&self, request: &Request, deltas: Option<&Deltas>) -> Result<Reply> {
        let result = match &self.way {
            Way::Service(target) => wire::ask(self.client, target, request, deltas).await,
            Way::Program(program, model) => {
                let (prompt, photos) = one_prompt(&request.messages);
                let question = Question {
                    model,
                    system: &request.system,
                    prompt: &prompt,
                    photos: &photos,
                };
                programs::ask(self.places, program, question, deltas)
                    .await
                    .and_then(|text| {
                        let text = without_thoughts(&text).trim().to_owned();
                        if text.is_empty() {
                            Err(Kind::Unreadable.into())
                        } else {
                            Ok(Reply {
                                text,
                                ..Reply::default()
                            })
                        }
                    })
            }
        };
        result.map_err(|error| error.by(self.name()))
    }
}

/// Programs take one text, so a talk is written out.
fn one_prompt(messages: &[Message]) -> (String, Arc<[Photo]>) {
    let photos = messages.iter().rev().find_map(|message| match message {
        Message::User { photos, .. } if !photos.is_empty() => Some(photos.clone()),
        _ => None,
    });
    let text = match messages {
        [Message::User { text, .. }] => text.clone(),
        _ => {
            let turns = messages.iter().filter_map(|message| match message {
                Message::User { text, .. } => Some(format!("[User]\n{text}")),
                Message::Assistant(text) => Some(format!("[You]\n{text}")),
                Message::Native(_) | Message::Results(_) => None,
            });
            let talk: Vec<String> = turns.collect();
            format!(
                "The conversation so far:\n\n{}\n\nWrite only your next reply to the last message.",
                talk.join("\n\n")
            )
        }
    };
    (text, photos.unwrap_or_default())
}
