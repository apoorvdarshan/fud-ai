//! What can go wrong with an AI request, in words for the person. The answer of a provider is
//! never shown or logged, because it can repeat parts of a key.
use fud_types::{Value, fail, t};

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    NoKey,
    BadKey,
    NoCredit,
    DailyQuota,
    Quota,
    RateLimit,
    Overloaded,
    Offline,
    Connection,
    Timeout,
    ModelGone,
    NoVision,
    TooLarge,
    Photo,
    Truncated,
    Unreadable,
    NotInstalled,
    SignedOut,
    Address,
    Stopped,
    Generic,
}

#[derive(Clone, Debug, PartialEq, Eq)]
pub struct AiError {
    pub kind: Kind,
    /// Who failed, such as "Groq".
    pub provider: Option<String>,
    /// When a limit ends, as the provider wrote it.
    pub until: Option<String>,
    /// The model refused the tools it was offered.
    pub no_tools: bool,
}

pub type Result<T> = std::result::Result<T, AiError>;

impl From<Kind> for AiError {
    fn from(kind: Kind) -> Self {
        AiError {
            kind,
            provider: None,
            until: None,
            no_tools: false,
        }
    }
}

impl AiError {
    pub fn by(mut self, name: &str) -> Self {
        self.provider.get_or_insert_with(|| name.to_owned());
        self
    }

    /// A reason that says nothing about what to do.
    pub fn is_vague(&self) -> bool {
        matches!(self.kind, Kind::Generic | Kind::Unreadable)
    }

    pub fn code(&self) -> &'static str {
        match self.kind {
            Kind::NoKey => "no_key",
            Kind::BadKey => "bad_key",
            Kind::NoCredit => "no_credit",
            Kind::DailyQuota => "daily_quota",
            Kind::Quota => "quota",
            Kind::RateLimit => "rate_limit",
            Kind::Overloaded => "overloaded",
            Kind::Offline => "offline",
            Kind::Connection => "connection",
            Kind::Timeout => "timeout",
            Kind::ModelGone => "model_gone",
            Kind::NoVision => "no_vision",
            Kind::TooLarge => "too_large",
            Kind::Photo => "photo",
            Kind::Truncated => "truncated",
            Kind::Unreadable => "unreadable",
            Kind::NotInstalled => "not_installed",
            Kind::SignedOut => "signed_out",
            Kind::Address => "bad_address",
            Kind::Stopped => "stopped",
            Kind::Generic => "failed",
        }
    }

    pub fn message(&self) -> String {
        let who = self.provider.clone().unwrap_or_else(|| t!("The AI"));
        match self.kind {
            Kind::NoKey => t!("{who} needs a key. Add it in the AI settings."),
            Kind::BadKey => t!("{who} didn't accept the key. Check it and paste it again."),
            Kind::NoCredit => {
                t!("Your {who} account is out of credit. Top it up or use another AI.")
            }
            Kind::DailyQuota => {
                t!("Today's free use of {who} is used up. Try again tomorrow or use another AI.")
            }
            Kind::Quota => match &self.until {
                Some(until) => t!(
                    "You've reached the limit of {who}. Try again at {until}, or use another AI."
                ),
                None => t!("You've reached the limit of {who}. Try again later or use another AI."),
            },
            Kind::RateLimit => {
                t!("Too many requests to {who} right now. Wait a minute and try again.")
            }
            Kind::Overloaded => t!("{who} is very busy right now. Try again in a minute."),
            Kind::Offline => t!("You seem to be offline. Check your connection and try again."),
            Kind::Connection => t!(
                "Couldn't reach {who}. Check your connection, or that it's running if it's on this computer."
            ),
            Kind::Timeout => t!("{who} took too long to answer. Try again."),
            Kind::ModelGone => {
                t!("This {who} model isn't available. Choose another one in the AI settings.")
            }
            Kind::NoVision => {
                t!("This AI can't look at photos. Describe the food, or choose a model that can.")
            }
            Kind::TooLarge => t!("That was too much for {who}. Try fewer or smaller photos."),
            Kind::Photo => t!("That photo couldn't be read. Try a JPEG or PNG."),
            Kind::Truncated => {
                t!("The answer of {who} was cut off. Try a shorter text or another model.")
            }
            Kind::Unreadable => t!("Couldn't understand the answer of {who}. Try again."),
            Kind::NotInstalled => t!("{who} isn't installed on this computer."),
            Kind::SignedOut => t!("{who} isn't signed in. Sign in to it and try again."),
            Kind::Address => {
                t!("That address doesn't work. It should look like http://localhost:8080/v1.")
            }
            Kind::Stopped => t!("Stopped."),
            Kind::Generic => t!("{who} couldn't answer. Try again or use another AI."),
        }
    }

    pub fn to_value(&self) -> Value {
        fail(self.code(), self.message())
    }
}

fn has(text: &str, markers: &[&str]) -> bool {
    markers.iter().any(|marker| text.contains(marker))
}

/// The kind of a failed HTTP answer; the rules of the phone (`AIErrorKind.classify`).
pub fn classify(status: u16, raw: &str) -> AiError {
    let text = raw.to_lowercase();
    let kind = if has(&text, &["key limit exceeded"]) {
        if text.contains("daily") {
            Kind::DailyQuota
        } else {
            Kind::Quota
        }
    } else if has(
        &text,
        &[
            "insufficient credit",
            "credit balance is too low",
            "out of credits",
            "insufficient balance",
            "billing_hard_limit_reached",
        ],
    ) || status == 402
    {
        Kind::NoCredit
    } else if status == 401
        || status == 403
        || (status == 400
            && has(
                &text,
                &[
                    "api key not valid",
                    "incorrect api key",
                    "invalid api key",
                    "api_key_invalid",
                    "api key expired",
                    "api_key_expired",
                ],
            ))
    {
        Kind::BadKey
    } else if has(&text, &["quota", "limit", "resource_exhausted"])
        && has(&text, &["daily", "per day", "per_day", "perday"])
    {
        Kind::DailyQuota
    } else if has(
        &text,
        &[
            "quota exceeded",
            "quota_exceeded",
            "exceeded your current quota",
            "insufficient_quota",
        ],
    ) {
        Kind::Quota
    } else if (400..=422).contains(&status) && refuses_photos(&text) {
        Kind::NoVision
    } else if status == 413
        || has(
            &text,
            &[
                "request too large",
                "request_too_large",
                "payload too large",
            ],
        )
    {
        Kind::TooLarge
    } else if status == 404
        || (status == 400
            && has(
                &text,
                &[
                    "model_not_found",
                    "model not found",
                    "does not exist",
                    "decommissioned",
                    "not a valid model",
                ],
            ))
    {
        Kind::ModelGone
    } else if status == 429 {
        Kind::RateLimit
    } else if matches!(status, 503 | 529) {
        Kind::Overloaded
    } else if matches!(status, 408 | 504) {
        Kind::Timeout
    } else {
        Kind::Generic
    };
    let mut error = AiError::from(kind);
    error.no_tools = matches!(status, 400 | 404 | 422 | 500)
        && text.contains("tool")
        && has(
            &text,
            &[
                "not support",
                "unsupported",
                "no endpoints found",
                "--jinja",
                "enable-auto-tool-choice",
            ],
        );
    error
}

fn refuses_photos(text: &str) -> bool {
    has(text, &["image", "vision", "multimodal", "mmproj"])
        && has(
            text,
            &[
                "not support",
                "unsupported",
                "unknown variant",
                "does not accept",
                "only text",
                "text-only",
                "text only",
                "no endpoints found",
                "not a multimodal",
            ],
        )
}

/// The kind of what a program printed when it failed.
pub fn classify_program(raw: &str) -> AiError {
    let text = raw.to_lowercase().replace('’', "'");
    let kind = if has(
        &text,
        &[
            "usage limit",
            "hit your limit",
            "limit reached",
            "weekly limit",
            "5-hour limit",
            "quota",
            "out of extra usage",
            "premium request",
        ],
    ) {
        Kind::Quota
    } else if has(
        &text,
        &[
            "credit balance",
            "insufficient credit",
            "out of credits",
            "insufficient balance",
            "payment required",
        ],
    ) {
        Kind::NoCredit
    } else if has(
        &text,
        &[
            "not logged in",
            "not signed in",
            "please log in",
            "please login",
            "please run /login",
            "log in again",
            "login required",
            "sign in",
            "unauthorized",
            "not authenticated",
            "authentication",
            "invalid api key",
            "no api key",
            "401",
            "no authentication",
        ],
    ) {
        Kind::SignedOut
    } else if has(&text, &["rate limit", "too many requests", "429"]) {
        Kind::RateLimit
    } else if has(&text, &["overloaded", "529", "503"]) {
        Kind::Overloaded
    } else if refuses_photos(&text) {
        Kind::NoVision
    } else if text.contains("model")
        && has(
            &text,
            &[
                "not found",
                "not exist",
                "unknown",
                "invalid",
                "unavailable",
                "not supported",
                "no access",
                "not available",
            ],
        )
    {
        Kind::ModelGone
    } else if has(
        &text,
        &[
            "enotfound",
            "getaddrinfo",
            "network error",
            "could not resolve",
            "dns error",
            "connection error",
            "unable to connect",
        ],
    ) {
        Kind::Offline
    } else {
        Kind::Generic
    };
    let mut error = AiError::from(kind);
    if kind == Kind::Quota {
        error.until = until(raw);
    }
    error
}

/// "Dec 27th, 2026 10:00 AM" out of "try again at Dec 27th, 2026 10:00 AM."
fn until(raw: &str) -> Option<String> {
    let start = ["try again at ", "resets at ", "reset at ", "resets "]
        .iter()
        .find_map(|marker| raw.find(marker).map(|at| at + marker.len()))?;
    let allowed = |c: char| c.is_ascii_alphanumeric() || " ,:-/()+_".contains(c);
    let text: String = raw[start..]
        .chars()
        .take_while(|c| allowed(*c))
        .take(48)
        .collect();
    let text = text.trim();
    (text.chars().any(|c| c.is_ascii_digit())).then(|| text.to_owned())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn http_answers() {
        let kind = |status, raw| classify(status, raw).kind;
        assert_eq!(kind(401, ""), Kind::BadKey);
        assert_eq!(
            kind(400, "API key not valid. Please pass a valid API key."),
            Kind::BadKey
        );
        assert_eq!(kind(402, ""), Kind::NoCredit);
        assert_eq!(kind(400, "Your credit balance is too low"), Kind::NoCredit);
        assert_eq!(
            kind(
                429,
                "Quota exceeded: GenerateRequestsPerDayPerProjectPerModel"
            ),
            Kind::DailyQuota
        );
        assert_eq!(kind(429, "You exceeded your current quota"), Kind::Quota);
        assert_eq!(kind(429, ""), Kind::RateLimit);
        assert_eq!(
            kind(403, "Key limit exceeded (daily limit)"),
            Kind::DailyQuota
        );
        assert_eq!(kind(404, ""), Kind::ModelGone);
        assert_eq!(
            kind(400, "Incorrect API key provided. You can obtain"),
            Kind::BadKey
        );
        assert_eq!(
            kind(404, "No endpoints found that support image input"),
            Kind::NoVision
        );
        assert_eq!(kind(503, ""), Kind::Overloaded);
        assert_eq!(kind(500, ""), Kind::Generic);
        assert!(
            classify(
                400,
                "registry.ollama.ai/library/gemma does not support tools"
            )
            .no_tools
        );
    }

    #[test]
    fn program_output() {
        let limit = classify_program(
            "You’ve hit your usage limit. Visit https://x to purchase more credits or try again at Dec 27th, 2026 10:00 AM.",
        );
        assert_eq!(limit.kind, Kind::Quota);
        assert_eq!(limit.until.as_deref(), Some("Dec 27th, 2026 10:00 AM"));
        assert_eq!(
            classify_program("Invalid API key · Please run /login").kind,
            Kind::SignedOut
        );
        assert_eq!(classify_program("boom").kind, Kind::Generic);
    }

    #[test]
    fn messages_never_repeat_the_answer() {
        let error = classify(401, "Incorrect API key provided: sk-secret").by("OpenAI");
        assert!(!error.message().contains("sk-secret"));
        assert!(error.message().contains("OpenAI"));
    }
}
