/**
 * /download/mac, /download/windows and /download/linux-*: redirects to the app's file on the newest
 * public computer-v* release, so GitHub counts every download. The repository's
 * "latest" release is the phone apps, so this reads the list of releases.
 */
const RELEASES_URL = "https://github.com/apoorvdarshan/fud-ai/releases";
const RELEASES_API = "https://api.github.com/repos/apoorvdarshan/fud-ai/releases?per_page=100";
const FILES = {
  "/download/mac": "Fud-AI.dmg",
  "/download/windows": "Fud-AI-Setup.exe",
  "/download/linux-x64.AppImage": "Fud-AI-linux-x64.AppImage",
  "/download/linux-x64.deb": "Fud-AI-linux-x64.deb",
  "/download/linux-x64.rpm": "Fud-AI-linux-x64.rpm",
  "/download/linux-arm64.AppImage": "Fud-AI-linux-arm64.AppImage",
  "/download/linux-arm64.deb": "Fud-AI-linux-arm64.deb",
  "/download/linux-arm64.rpm": "Fud-AI-linux-arm64.rpm",
} as const;
// Only a finished version such as computer-v2.2.0, so a tag is also safe in a URL.
const TAG = /^computer-v\d+\.\d+\.\d+$/;

/** Never requested from outside: a key for the Worker's cache has to be a URL. */
const CACHE_KEY = "https://www.fud-ai.app/download/.releases";
const STATE_KEY = "computer-downloads-v1";
const FRESH_SECONDS = 10 * 60;
/** Ask again sooner after a failure, or while a release has no file for one of the systems. */
const RETRY_SECONDS = 60;

type File = typeof FILES[keyof typeof FILES];
/** The tag of the newest release that has each file. */
type Tags = Partial<Record<File, string>>;
type DownloadEnv = Pick<Env, "GITHUB_TOKEN" | "STAR_HISTORY">;

export interface GitHubRelease {
  tag_name: string;
  body?: string | null;
  draft: boolean;
  prerelease: boolean;
  published_at: string | null;
  assets: { name: string; state: string }[];
}

export function isComputerDownload(pathname: string): pathname is keyof typeof FILES {
  return Object.hasOwn(FILES, pathname);
}

export async function handleComputerDownload(
  request: Request,
  env: DownloadEnv,
  { waitUntil }: { waitUntil?: (promise: Promise<unknown>) => void } = {},
): Promise<Response> {
  if (request.method !== "GET" && request.method !== "HEAD") {
    return new Response(null, { status: 405, headers: { Allow: "GET, HEAD" } });
  }
  const { pathname } = new URL(request.url);
  if (!isComputerDownload(pathname)) return new Response(null, { status: 404 });
  const file = FILES[pathname];
  const tag = (await currentTags(env, waitUntil))[file];
  return new Response(null, {
    status: 302,
    headers: {
      Location: tag ? `${RELEASES_URL}/download/${tag}/${file}` : RELEASES_URL,
      "Cache-Control": "no-store",
    },
  });
}

async function currentTags(env: DownloadEnv, waitUntil?: (promise: Promise<unknown>) => void): Promise<Tags> {
  const cached = await caches.default.match(CACHE_KEY).catch(() => undefined);
  if (cached) return cached.json<Tags>();

  let tags: Tags;
  let seconds = RETRY_SECONDS;
  const saving: Promise<unknown>[] = [];
  try {
    tags = await readTags(env.GITHUB_TOKEN);
    if (Object.keys(tags).length === Object.keys(FILES).length) seconds = FRESH_SECONDS;
    if (Object.keys(tags).length) saving.push(rememberTags(env, tags));
  } catch (error) {
    report("computer_downloads_refresh_failed", error);
    tags = await rememberedTags(env);
  }
  saving.push(caches.default.put(CACHE_KEY, Response.json(tags, {
    headers: { "Cache-Control": `public, max-age=${seconds}` },
  })));
  // Neither a slow nor a failed save may hold up a download.
  const saved = Promise.all(saving).catch((error) => report("computer_downloads_save_failed", error));
  if (waitUntil) waitUntil(saved);
  else await saved;
  return tags;
}

/** The public computer-v* releases, newest first. */
export async function computerReleases(
  token: string | undefined,
  fetchImpl: typeof fetch = fetch,
): Promise<GitHubRelease[]> {
  const response = await fetchImpl(RELEASES_API, {
    headers: {
      Accept: "application/vnd.github+json",
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      "User-Agent": "fud-ai-downloads",
      "X-GitHub-Api-Version": "2026-03-10",
    },
    signal: AbortSignal.timeout(5_000),
  });
  if (!response.ok) throw new Error(`GitHub releases request failed with status ${response.status}`);
  return (await response.json<GitHubRelease[]>())
    .filter((release) => TAG.test(release.tag_name) && !release.draft && !release.prerelease)
    .sort((left, right) => (right.published_at ?? "").localeCompare(left.published_at ?? ""));
}

export function hasFile({ assets }: GitHubRelease, file: string): boolean {
  return assets.some(({ name, state }) => name === file && state === "uploaded");
}

async function readTags(token: string | undefined): Promise<Tags> {
  const releases = await computerReleases(token);
  const tags: Tags = {};
  for (const file of Object.values(FILES)) {
    const release = releases.find((one) => hasFile(one, file));
    if (release) tags[file] = release.tag_name;
  }
  return tags;
}

async function rememberTags(env: DownloadEnv, tags: Tags): Promise<void> {
  const value = JSON.stringify(tags);
  if (await env.STAR_HISTORY.get(STATE_KEY) !== value) await env.STAR_HISTORY.put(STATE_KEY, value);
}

async function rememberedTags(env: DownloadEnv): Promise<Tags> {
  try {
    return JSON.parse(await env.STAR_HISTORY.get(STATE_KEY) ?? "{}") as Tags;
  } catch (error) {
    report("computer_downloads_state_failed", error);
    return {};
  }
}

function report(event: string, error: unknown): void {
  console.error(JSON.stringify({ event, error: String(error).slice(0, 300) }));
}
