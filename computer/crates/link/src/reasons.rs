//! What to tell people, or the AI that talks to them, when something doesn't work.
use fud_types::t;

use crate::secure::LinkError;

pub const GUIDE: &str = "https://www.fud-ai.app/guides/connect-computer";
pub const APP_STORE: &str = "https://apps.apple.com/app/id6758935726";
pub const GOOGLE_PLAY: &str =
    "https://play.google.com/store/apps/details?id=com.apoorvdarshan.calorietracker";
const OPEN_APP: &str = "Ask the user to open Fud AI on their phone and keep it on screen, with Settings → Connect to Computer turned on. The phone has to be on the same Wi-Fi as this computer, or Tailscale has to be on for both, with Also Use Tailscale turned on on that page. Then try again. Save for Later on that page makes this computer keep what is logged while the phone is away.";

/// The phone is locked, away or shows another app, or it left in the middle of an answer.
pub const AWAY: [&str; 5] = [
    "not_found",
    "unreachable",
    "blocked",
    "disconnected",
    "timeout",
];

pub fn get_app() -> String {
    t!(
        "It needs the free Fud AI app, 9.3.0 or newer, on an iPhone ({APP_STORE}) or Android phone ({GOOGLE_PLAY})."
    )
}

/// For an AI that talks to the person.
pub fn explain(error: &LinkError) -> String {
    let reason = match error.code.as_str() {
        "not_paired" => t!(
            "No phone is connected yet. {} Once it is on the phone, call connect_phone.",
            get_app()
        ),
        "not_found" => t!(
            "Fud AI wasn't found. {} {OPEN_APP} If it still isn't found, use the address shown on that page with connect_phone.",
            get_app()
        ),
        "blocked" => t!(
            "This Mac doesn't let the app you run in use the local network, so the phone can't be reached. Ask the user to open System Settings → Privacy & Security → Local Network, turn on the app this runs in (such as Claude, Codex, OpenCode or the terminal), quit and reopen that app, and try again."
        ),
        "unreachable" => t!("Fud AI didn't answer. {OPEN_APP}"),
        "disconnected" => t!("The phone closed the connection. {OPEN_APP}"),
        "not_pairing" => t!(
            "Fud AI was found, but its Connect to Computer page isn't open. Ask the user to open Fud AI → Settings → Connect to Computer and keep that page open, then try again."
        ),
        "busy" => t!(
            "The phone is already asking about another computer. Ask the user to answer that first."
        ),
        "unknown_computer" => {
            t!("The phone no longer knows this computer. Call connect_phone to connect it again.")
        }
        "version" => {
            t!("This program and the Fud AI app are different versions. Update both: {GUIDE}")
        }
        "declined" => t!("The user chose Don't Allow on the phone."),
        "timeout" => {
            t!("The phone didn't answer in time. Ask the user to look at Fud AI on their phone.")
        }
        "not_started" => t!("Call connect_phone first."),
        "bad_address" => t!(
            "That isn't an address. Use the one on the phone's Connect to Computer page, such as 192.168.1.20."
        ),
        "bad_message" => {
            t!("The connection wasn't safe or didn't make sense, so it was closed. Try again.")
        }
        _ => t!("Something went wrong: {error}"),
    };
    if error.sent && error.code != "declined" {
        t!("{reason} The change may have been made already, so check before repeating it.")
    } else {
        reason
    }
}

/// For the person, in the web app, the terminal app and the commands.
pub fn tell(error: &LinkError) -> String {
    let reason = match error.code.as_str() {
        "not_paired" => t!("No phone is connected yet."),
        "not_found" | "unreachable" | "disconnected" => t!(
            "Your phone can't be reached. Open Fud AI on it and keep it on screen, on the same Wi-Fi as this computer or with Tailscale on for both."
        ),
        "blocked" => t!(
            "This Mac doesn't let this app use the local network. Open System Settings → Privacy & Security → Local Network, turn on the app Fud AI runs in, such as your terminal, then quit and reopen it."
        ),
        "not_pairing" => t!(
            "Open Settings → Connect to Computer in Fud AI on your phone, turn it on and keep that page open. Then try again."
        ),
        "busy" => t!("Your phone is already asking about another computer. Answer that first."),
        "unknown_computer" => t!("Your phone no longer knows this computer. Connect it again."),
        "version" => {
            t!("This program and the Fud AI app are different versions. Update both: {GUIDE}")
        }
        "declined" => t!("You chose Don't Allow on the phone. Nothing changed."),
        "timeout" => t!("Your phone didn't answer in time. Look at Fud AI on it."),
        "not_started" => t!("Start connecting your phone first."),
        "bad_address" => t!(
            "That isn't an address. Use the one on the phone's Connect to Computer page, such as 192.168.1.20."
        ),
        "bad_message" => {
            t!("The connection wasn't safe or didn't make sense, so it was closed. Try again.")
        }
        _ => t!("Something went wrong: {error}"),
    };
    if error.sent && error.code != "declined" {
        t!("{reason} The change may have been saved already, so check before repeating it.")
    } else {
        reason
    }
}
