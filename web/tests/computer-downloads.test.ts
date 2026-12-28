import { afterEach, beforeEach, expect, it, vi } from "vitest";
import worker, { canonicalRedirect } from "../worker";

const releases = "https://github.com/apoorvdarshan/fud-ai/releases";
const mac = "Fud-AI.dmg";
const windows = "Fud-AI-Setup.exe";
const linux = ["x64", "arm64"].flatMap((cpu) => ["AppImage", "deb", "rpm"].map((kind) => `Fud-AI-linux-${cpu}.${kind}`));

const release = (tag_name: string, files: string[], day: number, more = {}) => ({
  tag_name, draft: false, prerelease: false, published_at: `2027-01-${String(day).padStart(2, "0")}T00:00:00Z`,
  assets: files.map((name) => ({ name, state: "uploaded" })), ...more,
});

let stored: string | null;
let cached: Response | undefined;
const put = vi.fn(async (_key: string, value: string) => { stored = value; });
const env = {
  GITHUB_TOKEN: "test-only-github-token",
  STAR_HISTORY: { get: async () => stored, put },
} as unknown as Env;
const fetchMock = vi.fn();
const cachePut = vi.fn(async (_key: string, response: Response) => { cached = response; });

beforeEach(() => {
  stored = null;
  cached = undefined;
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("caches", { default: { match: async () => cached?.clone(), put: cachePut } });
  vi.spyOn(console, "error").mockImplementation(() => {});
});
afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); fetchMock.mockReset(); put.mockClear(); cachePut.mockClear(); });

const open = (system: string, method = "GET") =>
  worker.fetch(new Request(`https://www.fud-ai.app/download/${system}`, { method }), env);
const location = async (system: string) => (await open(system)).headers.get("Location");
const cacheAge = () => cachePut.mock.calls.at(-1)?.[1].headers.get("Cache-Control");

it("redirects to the files of the newest computer release, not the phone apps' latest one", async () => {
  fetchMock.mockResolvedValue(Response.json([
    release("ios-v9.4.0", [], 9),
    release("android-v9.4.0", ["fudai-v9.4.0.apk", mac], 8),
    release("computer-v2.2.0", [mac, windows], 2),
    release("computer-v2.10.0", [mac, windows, ...linux], 5),
    release("computer-v2.0.0", ["fud-ai-macos-arm64.tar.gz"], 1),
  ]));
  const response = await open("mac");
  expect(response.status).toBe(302);
  expect(response.headers.get("Location")).toBe(`${releases}/download/computer-v2.10.0/${mac}`);
  expect(response.headers.get("Cache-Control")).toBe("no-store");
  expect(await location("windows")).toBe(`${releases}/download/computer-v2.10.0/${windows}`);
  for (const file of linux) {
    expect(await location(file.replace("Fud-AI-", ""))).toBe(`${releases}/download/computer-v2.10.0/${file}`);
  }

  expect(fetchMock).toHaveBeenCalledOnce();
  const [url, options] = fetchMock.mock.calls[0]!;
  expect(url).not.toContain("test-only-github-token");
  expect(options.headers.Authorization).toBe("Bearer test-only-github-token");
  expect(cacheAge()).toBe("public, max-age=600");
});

it("skips drafts, pre-releases, unfinished uploads and releases without the file", async () => {
  fetchMock.mockResolvedValue(Response.json([
    release("computer-v2.6.0", [mac, windows], 9, { draft: true, published_at: null }),
    release("computer-v2.5.0", [mac, windows], 8, { prerelease: true }),
    release("computer-v2.4.0-rc.1", [mac, windows], 7),
    release("computer-v2.3.0", [mac], 6, { assets: [{ name: mac, state: "uploaded" }, { name: windows, state: "starter" }] }),
    release("computer-v2.2.0", [mac, windows], 5),
  ]));
  expect(await location("mac")).toBe(`${releases}/download/computer-v2.3.0/${mac}`);
  expect(await location("windows")).toBe(`${releases}/download/computer-v2.2.0/${windows}`);
});

it("keeps the last good answer when GitHub fails or limits us, and asks again soon", async () => {
  fetchMock.mockResolvedValueOnce(Response.json([release("computer-v2.2.0", [mac, windows], 1)]));
  await open("mac");
  for (const failure of [
    () => fetchMock.mockResolvedValueOnce(new Response("rate limited", { status: 403 })),
    () => fetchMock.mockRejectedValueOnce(new Error("timeout")),
    () => fetchMock.mockResolvedValueOnce(new Response("<html>")),
  ]) {
    cached = undefined;
    failure();
    expect(await location("windows")).toBe(`${releases}/download/computer-v2.2.0/${windows}`);
    expect(cacheAge()).toBe("public, max-age=60");
  }
  expect(put).toHaveBeenCalledOnce();
});

it("opens the list of releases when no file is known", async () => {
  fetchMock.mockResolvedValueOnce(Response.json([release("computer-v2.1.0", ["fud-ai-macos-arm64.tar.gz"], 1)]));
  expect(await location("mac")).toBe(releases);
  expect(cacheAge()).toBe("public, max-age=60");
  expect(put).not.toHaveBeenCalled();
  cached = undefined;
  fetchMock.mockResolvedValueOnce(new Response(null, { status: 500 }));
  expect(await location("windows")).toBe(releases);
});

it("still redirects when nothing can be saved", async () => {
  put.mockRejectedValueOnce(new Error("KV is down"));
  cachePut.mockRejectedValueOnce(new Error("no cache"));
  fetchMock.mockResolvedValue(Response.json([release("computer-v2.2.0", [mac, windows], 1)]));
  expect(await location("mac")).toBe(`${releases}/download/computer-v2.2.0/${mac}`);
});

it("answers only page loads, on the canonical host, for the files there are", async () => {
  expect((await open("mac", "POST")).status).toBe(405);
  fetchMock.mockResolvedValue(Response.json([]));
  expect((await open("mac", "HEAD")).status).toBe(302);

  const moved = canonicalRedirect(new Request("https://fud-ai.app/download/mac/"));
  expect(moved?.status).toBe(301);
  expect(moved?.headers.get("Location")).toBe("https://www.fud-ai.app/download/mac");

  const assets = vi.fn(async (_request: Request) => new Response("page"));
  for (const path of ["/download", "/download/linux", "/download/constructor", "/downloads/fud-ai.mcpb"]) {
    await worker.fetch(new Request(`https://www.fud-ai.app${path}`), { ASSETS: { fetch: assets } } as unknown as Env);
    expect(new URL(assets.mock.calls.at(-1)![0].url).pathname).toBe(path);
  }
});
