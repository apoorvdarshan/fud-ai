import { readFileSync } from "node:fs";
import { DatabaseSync } from "node:sqlite";
import { describe, expect, it } from "vitest";
import { cleanupHostedFailures, reportHostedFailure, type HostedFailure } from "../hosted-ai-alerts";
import { BASE, USER_ID, call, captureLogs, createHarness } from "./hosted-ai-harness";

const LOCATION: HostedFailure = { area: "/generate", country: "HK", reason: "gemini 400 status=FAILED_PRECONDITION" };
const DAY = new Date("2026-12-27T10:00:00Z");

function setup(discordStatus = 200) {
  const db = new DatabaseSync(":memory:");
  db.exec(readFileSync("migrations/0010_hosted_ai_failures.sql", "utf8"));
  const prepare = (sql: string) => ({
    bind: (...values: string[]) => ({
      first: async () => db.prepare(sql).get(...values) ?? null,
      run: async () => db.prepare(sql).run(...values),
    }),
  });
  const env = { CHALLENGE_DB: { prepare }, DISCORD_BOT_TOKEN: "bot", DISCORD_MODERATION_LOG_CHANNEL_ID: "42" };
  const sent: Array<{ url: string; body: { content: string; allowed_mentions: unknown } }> = [];
  const fetchImpl = (async (url: string, init: RequestInit) => {
    sent.push({ url, body: JSON.parse(init.body as string) });
    return new Response("{}", { status: discordStatus });
  }) as unknown as typeof fetch;
  const report = (failure = LOCATION, at = DAY) => reportHostedFailure(env as never, failure, at, fetchImpl);
  return { db, env, sent, report };
}

describe("hosted AI failure alerts", () => {
  it("writes to the private channel at the second failure, then only as it grows", async () => {
    const { sent, report } = setup();
    await report();
    expect(sent).toHaveLength(0);
    for (let n = 2; n <= 12; n += 1) await report();
    expect(sent.map((s) => s.body.content.match(/(\d+) times/)?.[1])).toEqual(["2", "10"]);
    expect(sent[0].url).toContain("/channels/42/messages");
    expect(sent[0].body.content).toContain("Food scans");
    expect(sent[0].body.content).toContain("Hong Kong");
  });

  it("counts each country, feature, error and day on its own, and ignores request ids", async () => {
    const { sent, report } = setup();
    await report();
    await report({ ...LOCATION, country: "ID" });
    await report({ ...LOCATION, area: "/gemini" });
    await report(LOCATION, new Date("2026-12-28T10:00:00Z"));
    expect(sent).toHaveLength(0);
    await report({ area: "/transcribe", country: "US", reason: "deepgram 500 request_id=a1" });
    await report({ area: "/transcribe", country: "US", reason: "deepgram 500 request_id=b2" });
    expect(sent).toHaveLength(1);
  });

  it("never throws when Discord or the database is down", async () => {
    const logs = captureLogs();
    const { report, db } = setup(500);
    await report();
    await report();
    db.close();
    await report();
    logs.restore();
    expect(logs.lines.filter((l) => l.includes("failure_alert_error"))).toHaveLength(2);
  });

  it("forgets counts after 30 days", async () => {
    const { db, env, report } = setup();
    await report(LOCATION, new Date("2026-11-01T00:00:00Z"));
    await report();
    await cleanupHostedFailures(env.CHALLENGE_DB as never, DAY);
    expect(db.prepare("SELECT day FROM hosted_ai_failures").all()).toEqual([{ day: "2026-12-27" }]);
  });

  it("reports provider failures without who or what, and not refused requests", async () => {
    const harness = createHarness();
    const reported: HostedFailure[] = [];
    harness.deps.reportFailure = (failure) => reported.push(failure);
    const post = (body: unknown) =>
      call(harness, new Request(`${BASE}/generate`, {
        method: "POST",
        headers: { "X-Fud-User-Id": USER_ID, "Content-Type": "application/json" },
        body: JSON.stringify(body),
      }));
    const logs = captureLogs();
    expect((await post({})).status).toBe(400);
    expect(reported).toHaveLength(0);
    harness.gemini = { status: 400, body: { error: { status: "FAILED_PRECONDITION", message: "two eggs" } } };
    await post({ prompt: "two eggs" });
    logs.restore();
    expect(reported).toEqual([{ area: "/generate", country: "unknown", reason: "gemini 400 status=FAILED_PRECONDITION" }]);
  });
});
