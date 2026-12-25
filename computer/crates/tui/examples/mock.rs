//! The terminal app with a made-up diary: `cargo run -p fud-tui --example mock [new|phone|away] [folder]`.
//! Nothing touches your own files; without a folder everything is gone afterwards.
#[path = "support/mod.rs"]
mod support;

#[tokio::main]
async fn main() -> anyhow::Result<()> {
    let kind = match std::env::args().nth(1).as_deref() {
        Some("new") => support::Kind::New,
        Some("phone") => support::Kind::Phone,
        Some("away") => support::Kind::PhoneAway,
        _ => support::Kind::Computer,
    };
    let own = tempfile::tempdir()?;
    let folder = std::env::args()
        .nth(2)
        .or_else(|| std::env::var("FUD_AI_HOME").ok())
        .map_or_else(|| own.path().to_path_buf(), Into::into);
    let (diary, ai) = support::open(&folder, kind).await?;
    fud_tui::run(diary, ai).await
}
