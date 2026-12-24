// Where this program keeps its files, which only the person's own user can read.
import { chmodSync, mkdirSync, renameSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

export function configFolder() {
  if (process.env.FUD_AI_HOME) return process.env.FUD_AI_HOME;
  const base = process.platform === "win32" ? process.env.APPDATA : process.env.XDG_CONFIG_HOME;
  return join(base || join(homedir(), ".config"), "fud-ai");
}

export function writePrivately(file, text) {
  mkdirSync(configFolder(), { recursive: true, mode: 0o700 });
  const draft = `${file}.${process.pid}.tmp`;
  writeFileSync(draft, text, { mode: 0o600 });
  chmodSync(draft, 0o600);
  renameSync(draft, file);
}
