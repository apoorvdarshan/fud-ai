import { DurableObject } from "cloudflare:workers";
import { Refusal, readChange, sameCall } from "./changes";
import { changed, foodEntries, nutritionTotals, waterHistory, type Answer } from "./answers";
import { Box, UnreadableError, hex, sha256 } from "./crypto";
import { DAYS_KEPT, addDays, utcDay } from "./days";
import { demoDays, demoState } from "./demo";
import { Diary, readDay, readState, type Change, type Day, type State } from "./diary";
import { log } from "./log";
import { revokeSignIns } from "./oauth";

export const HOUR = 3_600_000;
export const DAY = 24 * HOUR;
const UNUSED_FOR = DAY;
const SILENT_FOR = 60 * DAY;
const REPEAT_WITHIN = 60_000;
const OPS_IN_AN_ANSWER = 50;
const MOST_WAITING = 500;
/** A day is a few kilobytes. This only stops somebody from using a link as storage. */
const MOST_STORED = 20_000_000;

export type Platform = "ios" | "android";
export type ReadTool = "get_food_entries" | "get_nutrition_totals" | "get_water_history";
export type Tool = ReadTool | Change["name"];

/** What a link's Durable Object keeps in readable form. No food, no key and no token. */
interface Record {
  link: string;
  token: string;
  platform: Platform | "demo";
  created: number;
  synced?: number;
  connected?: number;
  /** ChatGPT was connected at some point, even if it isn't now. */
  joined?: true;
  used?: number;
  /** The last number given to a change. */
  seq: number;
  /** The open one-time code, by its keyed hash. */
  code?: string;
  /** The day the sample diary was made for, and the time zone of whoever signed in to it last. */
  demo?: string;
  zone?: string;
}

export interface SyncBody { days: { day: string; blob: ArrayBuffer }[]; state?: ArrayBuffer; applied?: number }
export type SyncResult = { ops: { seq: number; blob: ArrayBuffer }[]; connected: boolean };
export type Problem = { problem: "unknown_link" | "bad_applied" | "too_large" };
export type CallResult = { gone: true } | { refused: string } | Answer;

/**
 * One link: the encrypted copy of one phone's diary and the changes waiting for that phone.
 * The key is never stored here. It comes with a call and is gone when the call has its answer.
 */
export class Link extends DurableObject<Env> {
  private readonly sql = this.ctx.storage.sql;
  private last: Promise<unknown> = Promise.resolve();

  /** Everything that writes takes its turn, because encrypting in between lets other calls in. */
  private inTurn<T>(work: () => Promise<T> | T): Promise<T> {
    const result = this.last.then(work);
    this.last = result.catch(() => undefined);
    return result;
  }

  private get record(): Record | undefined { return this.ctx.storage.kv.get<Record>("link"); }
  private save(record: Record): void { this.ctx.storage.kv.put("link", record); }

  /** The link's record when the token is the right one. */
  private async signedIn(token: string): Promise<Record | null> {
    const hash = await sha256(token);
    const record = this.record;
    if (!record || record.platform === "demo") return null;
    const kept = Uint8Array.from(record.token.match(/../g) ?? [], (byte) => parseInt(byte, 16));
    return kept.byteLength === hash.byteLength && crypto.subtle.timingSafeEqual(kept, hash) ? record : null;
  }

  private begin(record: Record): void {
    this.sql.exec("CREATE TABLE days (day TEXT PRIMARY KEY, blob BLOB NOT NULL) WITHOUT ROWID");
    this.sql.exec("CREATE TABLE ops (seq INTEGER PRIMARY KEY, blob BLOB NOT NULL)");
    this.sql.exec("CREATE TABLE recent (call TEXT PRIMARY KEY, at INTEGER NOT NULL, blob BLOB NOT NULL) WITHOUT ROWID");
    this.save(record);
  }

  // MARK: For the phone

  async create(link: string, token: string, platform: Platform): Promise<void> {
    const hash = hex(await sha256(token));
    await this.inTurn(async () => {
      if (this.record) throw new Error("taken");
      this.ctx.storage.transactionSync(() => this.begin({ link, token: hash, platform, created: Date.now(), seq: 0 }));
      await this.plan();
    });
  }

  sync(token: string, body: SyncBody): Promise<SyncResult | Problem> {
    return this.inTurn(async () => {
      const record = await this.signedIn(token);
      if (!record) return { problem: "unknown_link" };
      if (body.applied !== undefined && body.applied > record.seq) return { problem: "bad_applied" };
      const now = Date.now(), first = addDays(utcDay(now), -DAYS_KEPT);
      const days = body.days.filter(({ day }) => day >= first);
      const incoming = days.reduce((sum, { blob }) => sum + blob.byteLength, body.state?.byteLength ?? 0);
      if (this.sql.databaseSize + incoming > MOST_STORED) return { problem: "too_large" };
      this.ctx.storage.transactionSync(() => {
        for (const { day, blob } of days) this.sql.exec("INSERT INTO days (day, blob) VALUES (?, ?) ON CONFLICT (day) DO UPDATE SET blob = excluded.blob", day, blob);
        if (body.state) this.ctx.storage.kv.put("state", body.state);
        if (body.applied !== undefined) this.sql.exec("DELETE FROM ops WHERE seq <= ?", body.applied);
        this.save({ ...record, synced: now });
        this.tidy(now);
      });
      await this.plan();
      return { ops: this.waiting(OPS_IN_AN_ANSWER), connected: record.connected !== undefined };
    });
  }

  async allows(token: string): Promise<boolean> { return await this.signedIn(token) !== null; }

  /** Makes this the link's open code and returns the one before it. */
  setCode(token: string, code: string): Promise<{ before?: string } | Problem> {
    return this.inTurn(async () => {
      const record = await this.signedIn(token);
      if (!record) return { problem: "unknown_link" };
      this.save({ ...record, code });
      return { before: record.code };
    });
  }

  async status(token: string): Promise<{ link: string; connected?: number; used?: number } | Problem> {
    const record = await this.signedIn(token);
    return record ? { link: record.link, connected: record.connected, used: record.used } : { problem: "unknown_link" };
  }

  /** ChatGPT has no sign-in left for this link. */
  disconnected(since: number): Promise<void> {
    return this.inTurn(() => {
      const record = this.record;
      if (record?.connected === since) this.save({ ...record, connected: undefined });
    });
  }

  /** Deletes everything. False when the token is wrong; true also when there was nothing. */
  remove(token: string): Promise<boolean> {
    return this.inTurn(async () => {
      if (!this.record) return true;
      if (!await this.signedIn(token)) return false;
      await this.erase();
      return true;
    });
  }

  // MARK: For the sign-in page and the tools

  exists(): boolean { return this.record !== undefined; }

  /** Uses up the link's open code. */
  redeem(code: string): Promise<boolean> {
    return this.inTurn(() => {
      const record = this.record;
      if (!record || record.code !== code) return false;
      this.save({ ...record, code: undefined });
      return true;
    });
  }

  connected(): Promise<void> {
    return this.inTurn(async () => {
      const record = this.record;
      if (!record) return;
      this.save({ ...record, connected: Date.now(), joined: true });
      await this.plan();
    });
  }

  /** The sample diary for people who review the plugin. No phone sends it, so it is made here. */
  openDemo(link: string, key: string, zone?: string): Promise<void> {
    return this.inTurn(async () => {
      if (!this.record) this.ctx.storage.transactionSync(() => this.begin({ link, token: "", platform: "demo", created: Date.now(), seq: 0 }));
      if (zone) this.save({ ...this.record!, zone });
      await this.refreshDemo(await Box.open(key, link), Date.now());
    });
  }

  async call(key: string, tool: Tool, args: unknown): Promise<CallResult> {
    try {
      const record = this.record;
      if (!record) return { gone: true };
      const box = await Box.open(key, record.link), now = Date.now();
      if (record.platform === "demo") await this.inTurn(() => this.refreshDemo(box, now));
      switch (tool) {
        case "get_food_entries": return await this.answer(box, now, (diary) => foodEntries(args, diary));
        case "get_nutrition_totals": return await this.answer(box, now, (diary) => nutritionTotals(args, diary));
        case "get_water_history": return await this.answer(box, now, (diary) => waterHistory(args, diary));
        default: return await this.inTurn(() => this.change(box, now, tool, args));
      }
    } catch (error) {
      if (error instanceof Refusal) return { refused: error.message };
      if (error instanceof UnreadableError) return { refused: "The copy of the diary can't be read. In Fud AI, open Settings → Connect to ChatGPT, turn it off and on, and connect ChatGPT again." };
      throw error;
    }
  }

  private async answer(box: Box, now: number, work: (diary: Diary) => Answer): Promise<CallResult> {
    const diary = await this.diary(box, now);
    if (!diary) return { gone: true };
    const answer = work(diary), record = this.record;
    if (!record) return { gone: true };
    this.markUsed(record, now);
    return this.withAge(answer, record, now);
  }

  private async change(box: Box, now: number, tool: Change["name"], args: unknown): Promise<CallResult> {
    const diary = await this.diary(box, now);
    const record = this.record;
    if (!diary || !record) return { gone: true };
    if (!diary.state.writes) throw new Refusal("Changes from ChatGPT are turned off, so nothing was changed. They can be turned on in Fud AI: Settings → Connect to ChatGPT → Let ChatGPT Make Changes.");
    const logs = tool === "log_meal" || tool === "log_water";
    const call = logs ? await box.fingerprint(`${tool} ${sameCall(args)}`) : "";
    this.sql.exec("DELETE FROM recent WHERE at <= ?", now - REPEAT_WITHIN);
    const [before] = logs ? this.sql.exec<{ blob: ArrayBuffer }>("SELECT blob FROM recent WHERE call = ?", call).toArray() : [];
    if (before) {
      const data = await box.read("recent", before.blob) as Answer["data"];
      return { text: "This was already logged a moment ago, so it wasn't logged again.", data: { ...data, already_logged: true } };
    }
    if (this.sql.exec<{ n: number }>("SELECT COUNT(*) AS n FROM ops").one().n >= MOST_WAITING) {
      throw new Refusal("Too many changes are waiting for the phone. Open Fud AI on the phone, then try again.");
    }
    const change = readChange(tool, args, diary, now);
    const target = change.name === "delete_food_entry" || change.name === "update_food_entry" ? diary.find(change.arguments.entry_id) : null;
    const touched = diary.apply(change);
    const answer = this.withAge(changed(change, diary, target), record, now);
    if (record.platform !== "demo") answer.text += " It reaches the phone when Fud AI next syncs.";

    const seq = record.seq + 1;
    // The sample diary has no phone to make the change, so its days are changed right here.
    const days = record.platform === "demo" ? await Promise.all([...touched].map(async (day) => ({ day, blob: await box.seal(`day:${day}`, diary.day(day)) }))) : [];
    const op = record.platform === "demo" ? null : await box.seal(`op:${seq}`, change);
    const memory = logs ? await box.seal("recent", answer.data) : null;
    this.ctx.storage.transactionSync(() => {
      for (const { day, blob } of days) this.sql.exec("INSERT OR REPLACE INTO days (day, blob) VALUES (?, ?)", day, blob);
      if (op) this.sql.exec("INSERT INTO ops (seq, blob) VALUES (?, ?)", seq, op);
      if (memory) this.sql.exec("INSERT OR REPLACE INTO recent (call, at, blob) VALUES (?, ?, ?)", call, now, memory);
      // After a change or a delete, logging the same food again is a new wish.
      else this.sql.exec("DELETE FROM recent");
      this.save({ ...record, seq: op ? seq : record.seq, used: now });
    });
    return answer;
  }

  /** The copy, with the waiting changes on top. Null when the link is gone. */
  private async diary(box: Box, now: number): Promise<Diary | null> {
    const record = this.record;
    if (!record) return null;
    const stored = this.ctx.storage.kv.get<ArrayBuffer>("state");
    if (!stored) throw new Refusal("Nothing has been copied from the phone yet. Open Fud AI on the phone for a moment, with internet, then try again.");
    // Read everything before the first pause, so it belongs together.
    const days = this.sql.exec<{ day: string; blob: ArrayBuffer }>("SELECT day, blob FROM days").toArray();
    const ops = this.waiting(MOST_WAITING);
    const [state, read, changes] = await Promise.all([
      box.read("state", stored).then(readState),
      Promise.all(days.map(async ({ day, blob }): Promise<[string, Day]> => [day, readDay(await box.read(`day:${day}`, blob))])),
      Promise.all(ops.map(async ({ seq, blob }) => await box.read(`op:${seq}`, blob) as Change)),
    ]);
    const diary = new Diary(state as State, new Map(read), now);
    for (const change of changes) diary.apply(change);
    return diary;
  }

  private waiting(limit: number) {
    return this.sql.exec<{ seq: number; blob: ArrayBuffer }>("SELECT seq, blob FROM ops ORDER BY seq LIMIT ?", limit).toArray();
  }

  /** Says when the phone last sent something, if that was over a day ago. */
  private withAge(answer: Answer, record: Record, now: number): Answer {
    if (!record.synced || now - record.synced <= DAY) return answer;
    const at = `${new Date(record.synced).toISOString().slice(0, 16)}Z`;
    return {
      text: `${answer.text} The phone last synced ${at}, so newer entries are missing. Opening Fud AI on the phone brings them.`,
      data: { ...answer.data, phone_last_synced: at },
    };
  }

  /** Once a minute is often enough to show when ChatGPT last used the link. */
  private markUsed(record: Record, now: number): void {
    if (now - (record.used ?? 0) > 60_000) this.save({ ...record, used: now });
  }

  // MARK: The sample diary

  private async refreshDemo(box: Box, now: number): Promise<void> {
    const record = this.record;
    if (!record) return;
    const state = demoState(record.zone), { today } = new Diary(state, new Map(), now).moment;
    const stored = this.ctx.storage.kv.get<ArrayBuffer>("state");
    const before = stored && await box.read("state", stored).then(readState, () => null);
    if (record.demo === today && before?.time_zone === state.time_zone) return;
    const days = await Promise.all([...demoDays(today)].map(async ([day, contents]) => ({ day, blob: await box.seal(`day:${day}`, contents) })));
    const sealed = await box.seal("state", state);
    this.ctx.storage.transactionSync(() => {
      this.sql.exec("DELETE FROM days");
      this.sql.exec("DELETE FROM recent");
      for (const { day, blob } of days) this.sql.exec("INSERT INTO days (day, blob) VALUES (?, ?)", day, blob);
      this.ctx.storage.kv.put("state", sealed.buffer);
      this.save({ ...record, demo: today });
    });
  }

  // MARK: Deleting

  private tidy(now: number): void {
    this.sql.exec("DELETE FROM days WHERE day < ?", addDays(utcDay(now), -DAYS_KEPT));
    this.sql.exec("DELETE FROM recent WHERE at <= ?", now - REPEAT_WITHIN);
  }

  /** When the whole link goes. */
  private ends(record: Record): number {
    const silent = (record.synced ?? record.created) + SILENT_FOR;
    return record.joined ? silent : Math.min(silent, record.created + UNUSED_FOR);
  }

  private async plan(): Promise<void> {
    const record = this.record;
    if (!record || record.platform === "demo") return;
    const oldest = this.sql.exec<{ day: string | null }>("SELECT MIN(day) AS day FROM days").one().day;
    const next = Math.min(this.ends(record), oldest ? Date.parse(`${addDays(oldest, DAYS_KEPT + 1)}T00:00:00Z`) : Infinity);
    if (await this.ctx.storage.getAlarm() !== next) await this.ctx.storage.setAlarm(next);
  }

  override alarm(): Promise<void> {
    return this.inTurn(async () => {
      const record = this.record, now = Date.now();
      if (!record || record.platform === "demo") return;
      if (now >= this.ends(record)) {
        await this.erase();
        await revokeSignIns(this.env, record.link);
        log({ event: "link_expired" });
        return;
      }
      this.tidy(now);
      await this.plan();
    });
  }

  private async erase(): Promise<void> {
    const code = this.record?.code;
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
    if (code) await this.env.CODES.getByName(code).drop();
  }
}
