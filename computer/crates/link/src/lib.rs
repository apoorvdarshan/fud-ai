//! Connects Fud AI on the computer to the phone, and the MCP server. See CONTRACT.md.
mod acts;
mod copy;
mod current;
pub mod discover;
pub mod files;
pub mod later;
mod ledger;
pub mod mcp;
mod mover;
mod nutrients;
pub mod phone;
mod phone_diary;
mod ranges;
pub mod reasons;
pub mod secure;
pub mod tools;
mod views;

pub use current::{Current, open_current};
pub use phone_diary::PhoneDiary;
