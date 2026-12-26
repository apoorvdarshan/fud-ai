/**
 * Tells the maintainer, in a private Discord channel, that hosted AI keeps failing.
 *
 * Only a daily count per feature, country and error code is kept. No user id, hash, prompt,
 * photo or answer is stored or sent, so an alert says that something is broken, not for whom.
 */

/** A message goes out when a day's count reaches one of these, so an outage can't flood the channel. */
const ALERT_AT: readonly number[] = [2, 10, 50, 250, 1000];
const KEEP_DAYS = 30;
const MAINTAINER_DISCORD_ID = "823100527675965480";

export interface HostedFailure {
  /** The API route that failed: `/generate`, `/gemini`, `/transcribe`, `/live` or `/quota`. */
  area: string;
  /** Two-letter code from Cloudflare, or `unknown`. */
  country: string;
  /** A short machine reason that is already safe to log. */
  reason: string;
}

const AREA_NAMES: Record<string, string> = {
  "/generate": "Food scans and typed meals",
  "/gemini": "Coach",
  "/transcribe": "Voice typing",
  "/live": "Voice assistant",
  "/quota": "Plan and scans left",
};

type AlertEnv = Pick<Env, "CHALLENGE_DB" | "DISCORD_BOT_TOKEN" | "DISCORD_MODERATION_LOG_CHANNEL_ID">;

/** Never throws: an alert that can't be sent must not affect the request it is about. */
export async function reportHostedFailure(
  env: AlertEnv,
  failure: HostedFailure,
  now: Date = new Date(),
  fetchImpl: typeof fetch = fetch
): Promise<void> {
  try {
    // A request id would make every failure look like a new one.
    const reason = failure.reason.replace(/\s*request_id=\S+/g, "").slice(0, 120) || "unknown";
    const row = await env.CHALLENGE_DB.prepare(
      `INSERT INTO hosted_ai_failures (day, area, country, reason) VALUES (?, ?, ?, ?)
       ON CONFLICT (day, area, country, reason) DO UPDATE SET failures = failures + 1
       RETURNING failures`
    )
      .bind(now.toISOString().slice(0, 10), failure.area, failure.country, reason)
      .first<{ failures: number }>();
    if (!row || !ALERT_AT.includes(row.failures) || !env.DISCORD_BOT_TOKEN) return;

    const response = await fetchImpl(
      `https://discord.com/api/v10/channels/${env.DISCORD_MODERATION_LOG_CHANNEL_ID}/messages`,
      {
        method: "POST",
        signal: AbortSignal.timeout(10_000),
        headers: {
          Authorization: `Bot ${env.DISCORD_BOT_TOKEN}`,
          "Content-Type": "application/json",
          "User-Agent": "fud-ai-hosted-ai-alerts",
        },
        body: JSON.stringify({
          content: alertText({ ...failure, reason }, row.failures),
          allowed_mentions: { users: [MAINTAINER_DISCORD_ID] },
        }),
      }
    );
    if (!response.ok) throw new Error(`discord_status_${response.status}`);
  } catch (error) {
    console.error(
      JSON.stringify({
        event: "failure_alert_error",
        message: error instanceof Error ? error.message.slice(0, 200) : typeof error,
      })
    );
  }
}

export function alertText(failure: HostedFailure, failures: number): string {
  return [
    `<@${MAINTAINER_DISCORD_ID}> **Paid AI is failing**`,
    `What: ${AREA_NAMES[failure.area] ?? "Hosted AI"}`,
    `Where: ${countryName(failure.country)}`,
    `How often: ${failures} times today`,
    `Error: \`${failure.reason.replace(/`/g, "")}\``,
  ].join("\n");
}

function countryName(code: string): string {
  if (!/^[A-Z]{2}$/.test(code)) return "unknown";
  return new Intl.DisplayNames(["en"], { type: "region" }).of(code) ?? code;
}

export async function cleanupHostedFailures(db: D1Database, now: Date = new Date()): Promise<void> {
  const oldest = new Date(now.getTime() - KEEP_DAYS * 86_400_000).toISOString().slice(0, 10);
  await db.prepare("DELETE FROM hosted_ai_failures WHERE day < ?").bind(oldest).run();
}
