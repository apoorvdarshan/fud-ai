import { DurableObject } from "cloudflare:workers";

export const CODE_WORKS_FOR = 10 * 60_000;

/** An open one-time code, found by its keyed hash. The phone's key in it opens only with the code and CODE_SECRET together. */
export interface OpenCode { link: string; blob: ArrayBuffer; expires: number }

export class OneTimeCode extends DurableObject<Env> {
  private get open(): OpenCode | null {
    const code = this.ctx.storage.kv.get<OpenCode>("code");
    return code && code.expires > Date.now() ? code : null;
  }

  /** False when the same code is already open for somebody. */
  async put(code: OpenCode): Promise<boolean> {
    if (this.open) return false;
    this.ctx.storage.kv.put("code", code);
    await this.ctx.storage.setAlarm(code.expires);
    return true;
  }

  look(): OpenCode | null { return this.open; }

  /** Gives the code out once and deletes it. */
  async take(): Promise<OpenCode | null> {
    const code = this.open;
    this.ctx.storage.kv.delete("code");
    await this.drop();
    return code;
  }

  async drop(): Promise<void> {
    await this.ctx.storage.deleteAlarm();
    await this.ctx.storage.deleteAll();
  }

  override alarm(): Promise<void> { return this.drop(); }
}

const FREE_GUESSES = 5;
const FORGET_AFTER = 60 * 60_000;

/**
 * Wrong codes and passwords from one address. It is kept in memory only: an address, even hashed,
 * must not end up in a Durable Object's recovery history. Cloudflare drops the count a minute or two
 * after the last try, which still leaves a guesser a handful of tries at 656 billion codes.
 */
export class Guesses extends DurableObject<Env> {
  private wrong = 0;
  private last = 0;
  private closedUntil = 0;

  /** Seconds to wait, or 0. A try counts as wrong until `takeBack`, so many at once can't slip through. */
  begin(): number {
    const now = Date.now();
    if (now < this.closedUntil) return Math.ceil((this.closedUntil - now) / 1000);
    if (now - this.last > FORGET_AFTER) this.wrong = 0;
    this.last = now;
    this.wrong += 1;
    // 1 minute after the fifth, then 2, 4, 8 … up to an hour.
    if (this.wrong >= FREE_GUESSES) this.closedUntil = now + Math.min(60_000 * 2 ** (this.wrong - FREE_GUESSES), FORGET_AFTER);
    return 0;
  }

  /** The try was right. Earlier wrong ones still count, so a guesser can't clear them with a code of their own. */
  takeBack(): void {
    this.wrong = Math.max(0, this.wrong - 1);
    if (this.wrong < FREE_GUESSES) this.closedUntil = 0;
  }
}
