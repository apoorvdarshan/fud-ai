//! The web app's server behind the window, and the MCP server.
use std::{sync::Arc, time::Duration};

use fud_link::Current;
use fud_types::{config_folder, t};
use fud_web::Running;
use tokio::runtime::{Builder, Runtime};

/// Its own, next to the one of `fud-ai web`. The page's look is remembered for this address.
const PORT: u16 = 4897;

pub struct Server {
    pub runtime: Runtime,
    pub running: Running,
    current: Arc<Current>,
}

impl Server {
    pub fn start() -> anyhow::Result<Self> {
        let folder = config_folder();
        let runtime = Builder::new_multi_thread()
            .worker_threads(2)
            .max_blocking_threads(6)
            .thread_keep_alive(Duration::from_secs(3))
            .enable_all()
            .build()?;
        let (current, running) = runtime.block_on(async {
            let current = Current::open(&folder);
            // Said before there is a window, which could only wait for it.
            if let Err(answer) = current.diary() {
                anyhow::bail!("{}", answer["message"].as_str().unwrap_or_default());
            }
            let ai = fud_assistant::open(&folder).map_err(|error| {
                anyhow::anyhow!(t!("The AI settings couldn't be opened: {error:#}"))
            })?;
            // Every start has a new link, so there is nobody to remember in a file.
            let start = |port| fud_web::start(current.clone(), ai.clone(), Some(port), None);
            let running = match start(PORT).await {
                Ok(running) => running,
                Err(_) => start(0).await?,
            };
            anyhow::Ok((current, running))
        })?;
        Ok(Self {
            runtime,
            running,
            current,
        })
    }

    /// Keeps what was read from the phone, and ends what is still running, such as an AI program.
    pub fn stop(self) {
        {
            let _inside = self.runtime.enter();
            if let Some(phone) = self.current.phone() {
                phone.keep();
            }
        }
        self.runtime.shutdown_timeout(Duration::from_millis(300));
    }
}

/// The MCP server on stdin and stdout, until the AI app closes them. Gives the exit code.
pub fn mcp() -> i32 {
    let done = Builder::new_current_thread()
        .max_blocking_threads(6)
        .enable_all()
        .build()
        .map_err(anyhow::Error::from)
        .and_then(|runtime| {
            let done = runtime.block_on(fud_link::mcp::run(&config_folder()));
            // Reading stdin can't be stopped, so nobody waits for it.
            runtime.shutdown_background();
            done
        });
    match done {
        Ok(()) => 0,
        Err(error) => {
            eprintln!("{error:#}");
            1
        }
    }
}
