/**
 * Hourly check for a new version of Fud AI on the computer. Posts once in
 * #announcements when it can really be downloaded: the GitHub release has the
 * app for Mac and Windows, and npm has the same version. The releases of the
 * phone apps are skipped, because they are made before the stores approve them.
 */

import { computerReleases, hasFile, type GitHubRelease } from "./computer-downloads";
import { postAnnouncement } from "./discord-announce";

const NPM_URL = "https://registry.npmjs.org/fud-ai/latest";
const STATE_KEY = "computer-announcements-v1";
const MAX_LENGTH = 2000;

export type ComputerAnnounceEnv = {
  DISCORD_BOT_TOKEN?: string;
  GITHUB_TOKEN?: string;
  STAR_HISTORY: {
    get(key: string): Promise<string | null>;
    put(key: string, value: string): Promise<unknown>;
  };
};

/** The Discord message, within Discord's limit. */
export function computerAnnouncementText(version: string, body: string): string {
  // The commands are above the notes already.
  const notes = body.replace(/\r/g, "").split(/\n{2,}/)
    .filter((part) => !part.includes("npm install -g fud-ai"))
    .join("\n\n").trim();
  const text = [
    `Fud AI ${version} for the computer is out.`,
    "Mac, Windows and Linux: https://www.fud-ai.app/download\nTerminal: `npm install -g fud-ai@latest` or `brew upgrade fud-ai`",
    ...(notes ? [`What's new:\n${notes}`] : []),
  ].join("\n\n");
  return text.length <= MAX_LENGTH ? text : `${text.slice(0, MAX_LENGTH - 1).trimEnd()}…`;
}

const versionOf = (release: GitHubRelease): string => release.tag_name.replace("computer-v", "");

async function npmVersion(fetchImpl: typeof fetch): Promise<string> {
  const response = await fetchImpl(NPM_URL, {
    headers: { "User-Agent": "fud-ai-computer-announce" },
    signal: AbortSignal.timeout(5_000),
  });
  if (!response.ok) throw new Error(`npm_latest_failed_${response.status}`);
  return (await response.json<{ version?: string }>()).version ?? "";
}

export async function announceComputerRelease(
  env: ComputerAnnounceEnv,
  fetchImpl: typeof fetch = fetch,
): Promise<void> {
  const token = (env.DISCORD_BOT_TOKEN || "").trim();
  if (!token) return;

  const [newest] = await computerReleases(env.GITHUB_TOKEN, fetchImpl);
  if (!newest) return;
  const version = versionOf(newest);
  const previous = await env.STAR_HISTORY.get(STATE_KEY);
  if (previous === version) return;
  // The first run only remembers what is out already.
  if (!previous) {
    await env.STAR_HISTORY.put(STATE_KEY, version);
    return;
  }
  // Not everything is there yet: the next hour looks again.
  if (!hasFile(newest, "Fud-AI.dmg") || !hasFile(newest, "Fud-AI-Setup.exe")) return;
  if (await npmVersion(fetchImpl) !== version) return;

  await postAnnouncement(token, computerAnnouncementText(version, newest.body ?? ""), fetchImpl);
  await env.STAR_HISTORY.put(STATE_KEY, version);
}
