// What the AI logged while Fud AI wasn't open on the phone. Each one is a file, so every AI app on
// this computer sees the same list. The phone skips a key it has already saved, so sending twice is safe.
import { mkdirSync, readdirSync, readFileSync, rmSync } from "node:fs";
import { join } from "node:path";
import { configFolder, writePrivately } from "./files.mjs";

const two = (number) => String(number).padStart(2, "0");

/** The arguments with the day and time they were given, for the tools that take them. */
export function dated(args, properties = {}, now = new Date()) {
  const day = `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`;
  const isToday = (args.date ?? day) === day;
  return {
    ...args,
    ...(properties.date && args.date == null && { date: day }),
    ...(properties.time && args.time == null && isToday && { time: `${two(now.getHours())}:${two(now.getMinutes())}` }),
  };
}

export class LaterList {
  #folder = join(configFolder(), "later");

  /** Oldest first: { file, key, phone, name, arguments, savedAt, problem? }. */
  all(phone) {
    let files;
    try { files = readdirSync(this.#folder).filter((file) => file.endsWith(".json")).sort(); } catch { return []; }
    return files.flatMap((file) => {
      try { return [{ ...JSON.parse(readFileSync(join(this.#folder, file), "utf8")), file }]; } catch { return []; }
    }).filter((item) => !phone || item.phone === phone);
  }

  waiting(phone) {
    return this.all(phone).filter((item) => !item.problem);
  }

  add(item) {
    mkdirSync(this.#folder, { recursive: true, mode: 0o700 });
    const savedAt = Date.now();
    this.#write({ ...item, savedAt, file: `${savedAt}-${item.key}.json` });
  }

  /** The phone said no. It is kept until someone has been told. */
  fail(item, problem) {
    this.#write({ ...item, problem });
  }

  remove({ file }) {
    rmSync(join(this.#folder, file), { force: true });
  }

  #write({ file, ...item }) {
    writePrivately(join(this.#folder, file), JSON.stringify(item));
  }
}
