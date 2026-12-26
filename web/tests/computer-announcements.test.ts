import { describe, expect, it, vi } from "vitest";
import { announceComputerRelease, computerAnnouncementText } from "../computer-announcements";

const FILES = ["Fud-AI.dmg", "Fud-AI-Setup.exe"];
const release = (tag: string, published: string, files = FILES, extra = {}) => ({
  tag_name: tag, draft: false, prerelease: false, published_at: published, body: "• New app",
  assets: files.map((name) => ({ name, state: "uploaded" })), ...extra,
});

function world(stored: string | null, releases: unknown[], npm = "2.2.0", discord = 200) {
  const saved: string[] = [];
  const posts: string[] = [];
  const fetchImpl = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const { hostname } = new URL(String(input));
    if (hostname === "api.github.com") return Response.json(releases);
    if (hostname === "registry.npmjs.org") return Response.json({ version: npm });
    if (hostname !== "discord.com") throw new Error(`unexpected ${hostname}`);
    if (discord === 200) posts.push((JSON.parse(String(init?.body)) as { content: string }).content);
    return new Response("{}", { status: discord });
  }) as unknown as typeof fetch;
  const env = {
    DISCORD_BOT_TOKEN: "bot-token",
    STAR_HISTORY: { get: async () => stored, put: async (_key: string, value: string) => { saved.push(value); } },
  };
  return { saved, posts, run: () => announceComputerRelease(env, fetchImpl) };
}

describe("computer announcements", () => {
  it("posts a new version once and remembers it", async () => {
    const now = world("2.1.0", [
      release("android-v9.4.0", "2026-12-27T00:00:00Z"),
      release("computer-v2.2.0", "2026-12-26T00:00:00Z"),
      release("computer-v2.1.0", "2026-12-25T00:00:00Z", []),
    ]);
    await now.run();
    expect(now.posts).toHaveLength(1);
    expect(now.posts[0]).toContain("Fud AI 2.2.0 for the computer is out.");
    expect(now.posts[0]).toContain("https://www.fud-ai.app/download");
    expect(now.saved).toEqual(["2.2.0"]);
    const again = world("2.2.0", [release("computer-v2.2.0", "2026-12-26T00:00:00Z")]);
    await again.run();
    expect(again.posts).toEqual([]);
  });

  it("only remembers what is out on the first run", async () => {
    const now = world(null, [release("computer-v2.1.0", "2026-12-25T00:00:00Z", [])]);
    await now.run();
    expect(now.posts).toEqual([]);
    expect(now.saved).toEqual(["2.1.0"]);
  });

  it.each([
    ["a file is missing", world("2.1.0", [release("computer-v2.2.0", "2026-12-26T00:00:00Z", ["Fud-AI.dmg"])])],
    ["npm doesn't have it", world("2.1.0", [release("computer-v2.2.0", "2026-12-26T00:00:00Z")], "2.1.0")],
    ["it is a draft", world("2.1.0", [release("computer-v2.2.0", "2026-12-26T00:00:00Z", FILES, { draft: true })])],
    ["only a phone app is new", world("2.1.0", [release("ios-v9.4.0", "2026-12-27T00:00:00Z")])],
  ])("waits while %s", async (_why, now) => {
    await now.run();
    expect(now.posts).toEqual([]);
    expect(now.saved).toEqual([]);
  });

  it("tries again after Discord fails", async () => {
    const now = world("2.1.0", [release("computer-v2.2.0", "2026-12-26T00:00:00Z")], "2.2.0", 500);
    await expect(now.run()).rejects.toThrow("discord_announce_failed_500");
    expect(now.saved).toEqual([]);
  });

  it("leaves out the commands and fits Discord's limit", () => {
    const text = computerAnnouncementText("2.2.0", "• One\n\n`npm install -g fud-ai@latest` gets it.");
    expect(text.match(/npm install/g)).toHaveLength(1);
    expect(text.endsWith("What's new:\n• One")).toBe(true);
    expect(computerAnnouncementText("2.2.0", "x".repeat(5000))).toHaveLength(2000);
    expect(computerAnnouncementText("2.2.0", "")).not.toContain("What's new");
  });
});
