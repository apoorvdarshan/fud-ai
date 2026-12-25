//! The local web app: a small server for this computer only, with the page inside it.
//! See CONTRACT.md for the routes and `public/ui.js` for the page's parts.
mod api;
mod files;
mod guard;
mod sessions;

use std::{
    io::ErrorKind,
    net::{Ipv4Addr, SocketAddr},
    path::PathBuf,
    sync::Arc,
};

use anyhow::Context;
use axum::{Router, middleware};
use fud_types::{Assistant, Diary, config_folder, t};
use sessions::Sessions;
use tokio::net::TcpListener;

/// The port that is tried first, so an installed app and bookmarks keep working.
pub const DEFAULT_PORT: u16 = 4877;

#[derive(Clone, Copy, Debug)]
pub struct Options {
    /// `None` takes 4877, or the next free one. A port that was asked for is used or it fails.
    pub port: Option<u16>,
    pub open_browser: bool,
}

impl Default for Options {
    fn default() -> Self {
        Self {
            port: None,
            open_browser: true,
        }
    }
}

#[derive(Clone)]
pub(crate) struct App {
    pub diary: Arc<dyn Diary>,
    pub ai: Arc<dyn Assistant>,
    pub sessions: Arc<Sessions>,
    pub port: u16,
}

/// Runs the web app until Ctrl+C.
pub async fn serve(
    diary: Arc<dyn Diary>,
    ai: Arc<dyn Assistant>,
    options: Options,
) -> anyhow::Result<()> {
    let running = start(
        diary,
        ai,
        options.port,
        Some(config_folder().join("web-sessions.json")),
    )
    .await?;
    println!("{}", t!("Fud AI is open at {}", running.address()));
    println!("{}", t!("This link works once, on this computer only:"));
    println!("  {}", running.link);
    println!("{}", t!("Press Ctrl+C to stop."));
    if options.open_browser && open::that_detached(&running.link).is_err() {
        println!(
            "{}",
            t!("Couldn't open your browser. Open the link above yourself.")
        );
    }
    tokio::select! {
        result = running.task => result?,
        result = tokio::signal::ctrl_c() => Ok(result?),
    }
}

/// A server that is running in the background.
pub struct Running {
    pub port: u16,
    /// Opens the app and signs this browser in. It works once.
    pub link: String,
    pub task: tokio::task::JoinHandle<anyhow::Result<()>>,
}

impl Running {
    pub fn address(&self) -> String {
        format!("http://127.0.0.1:{}", self.port)
    }
}

/// Starts the server and gives its link. `sessions` is where browsers that were let in are remembered.
pub async fn start(
    diary: Arc<dyn Diary>,
    ai: Arc<dyn Assistant>,
    port: Option<u16>,
    sessions: Option<PathBuf>,
) -> anyhow::Result<Running> {
    let listener = listen(port).await?;
    let port = listener.local_addr()?.port();
    let sessions = Arc::new(Sessions::open(sessions));
    let link = format!("http://127.0.0.1:{port}/#k={}", sessions.new_key());
    let app = router(App {
        diary,
        ai,
        sessions,
        port,
    });
    let task = tokio::spawn(async move {
        axum::serve(listener, app)
            .await
            .context("the web server stopped")
    });
    Ok(Running { port, link, task })
}

async fn listen(port: Option<u16>) -> anyhow::Result<TcpListener> {
    let bind = |port| TcpListener::bind(SocketAddr::from((Ipv4Addr::LOCALHOST, port)));
    if let Some(port) = port {
        return bind(port)
            .await
            .with_context(|| t!("Port {port} can't be used. Try another one with --port."));
    }
    for port in DEFAULT_PORT..DEFAULT_PORT + 20 {
        match bind(port).await {
            Err(error)
                if matches!(
                    error.kind(),
                    ErrorKind::AddrInUse | ErrorKind::PermissionDenied
                ) => {}
            result => return Ok(result?),
        }
    }
    Ok(bind(0).await?)
}

pub(crate) fn router(app: App) -> Router {
    Router::new()
        .nest("/api", api::router(app.clone()))
        .fallback(files::file)
        .layer(middleware::from_fn_with_state(app.clone(), guard::check))
        .with_state(app)
}

#[cfg(test)]
mod tests;
