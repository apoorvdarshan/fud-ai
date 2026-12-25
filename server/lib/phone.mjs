// The phones this computer may use, and the open connection to one of them.
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { connect } from "node:net";
import { hostname } from "node:os";
import { join } from "node:path";
import { DEFAULT_PORT, findPhones, findTailscalePhones, isBlocked, isTailscale } from "./discover.mjs";
import { configFolder, writePrivately } from "./files.mjs";
import { dated, LaterList } from "./later.mjs";
import { LinkError, startPairing, startSession, Wire } from "./secure.mjs";

/** A little longer than the phone waits for the person to answer. */
const CALL_TIMEOUT = 55_000;
/** How often to look for the phone while something waits for it. */
const LOOK_EVERY = 5000;
/** After a call, this long it also looks whether the person turned on Save for Later meanwhile. */
const ASK_AGAIN = 600_000;
/** A connection nobody used for this long is closed. The phone takes only a few at a time. */
const IDLE = 120_000;
/** The phone is locked, away or shows another app, or it left in the middle of an answer. */
const AWAY = ["not_found", "unreachable", "blocked", "disconnected", "timeout"];

export class PhoneBook {
  #file = join(configFolder(), "phones.json");

  /** Most recently used first. */
  all() {
    try {
      const phones = JSON.parse(readFileSync(this.#file, "utf8")).phones;
      return Array.isArray(phones) ? phones : [];
    } catch {
      return [];
    }
  }

  putFirst(phone) {
    this.#save([phone, ...this.all().filter((other) => other.id !== phone.id)]);
  }

  /** Keeps its place in the list. */
  update(phone) {
    const phones = this.all();
    const known = phones.find(({ id }) => id === phone.id);
    if (known && JSON.stringify(known) !== JSON.stringify(phone)) this.#save(phones.map((other) => (other === known ? phone : other)));
  }

  remove(id) {
    this.#save(this.all().filter((phone) => phone.id !== id));
  }

  #save(phones) {
    writePrivately(this.#file, JSON.stringify({ phones }, null, 2));
  }
}

/** "192.168.1.20" or "192.168.1.20:47820". */
export function parseAddress(text) {
  const match = /^\s*([A-Za-z0-9.-]+?)(?::(\d{1,5}))?\s*$/.exec(text ?? "");
  const port = Number(match?.[2] ?? DEFAULT_PORT);
  if (!match || port < 1 || port > 65535) throw new LinkError("bad_address");
  return { host: match[1], port };
}

function openWire({ host, port }) {
  return new Promise((resolve, reject) => {
    const socket = connect({ host, port });
    // Tailscale may first have to find a way between two networks.
    const timer = setTimeout(() => socket.destroy(new Error("No answer")), isTailscale(host) ? 5000 : 3000);
    const fail = (error) => (clearTimeout(timer), reject(new LinkError("unreachable", error.message)));
    socket.once("error", fail);
    socket.once("connect", () => {
      clearTimeout(timer);
      socket.off("error", fail);
      resolve(new Wire(socket));
    });
  });
}

/** The reason to give when no phone answered. */
const noPhone = async (error) =>
  ["not_found", "unreachable"].includes(error.code) && await isBlocked() ? new LinkError("blocked") : error;

/** Phones on this network first, then those in the person's Tailscale network. */
const findEverywhere = async () => (await Promise.all([findPhones(), findTailscalePhones()])).flat();

export class PhoneLink {
  book = new PhoneBook();
  later = new LaterList();
  /** Called with the phone's tools after each new connection. */
  onTools = () => {};
  #wire = null;
  #phone = null;
  #pairing = null;
  #lastUsed = 0;
  #nextID = 1;
  #queue = Promise.resolve();
  #lastCall = 0;
  #isLooking = false;

  get isPairing() {
    return this.#pairing !== null;
  }

  /** Starts approval on the phone that has its Connect to Computer page open. Resolves with the code. */
  async pair(address) {
    this.#pairing = null;
    const places = address ? [parseAddress(address)] : await findEverywhere();
    let failure = new LinkError("not_found");
    for (const place of places) {
      let wire;
      try {
        wire = await openWire(place);
        const { code, answer } = await startPairing(wire, hostname().replace(/\.local$/, "").slice(0, 40) || "Computer");
        this.#pairing = { place, answer };
        return code;
      } catch (error) {
        wire?.close();
        // Another phone may be the one with the page open, so keep the most useful reason.
        if (failure.code === "not_found" || error.code === "busy") failure = error;
      }
    }
    throw await noPhone(failure);
  }

  /** Waits for the person to tap Allow, then connects. */
  async finishPairing() {
    if (!this.#pairing) throw new LinkError("not_started");
    const { place, answer } = this.#pairing;
    this.#pairing = null;
    const phone = { ...(await answer(CALL_TIMEOUT)), address: place };
    this.book.putFirst(phone);
    this.disconnect();
    return this.connect();
  }

  /**
   * Runs one action on the phone. Calls wait for each other, as they do on the phone. `properties`
   * are the arguments the action takes. Something logged while the phone is away waits for it, if
   * the person turned on Save for Later there.
   */
  call(name, args, properties) {
    return this.#inTurn(async () => {
      this.#lastCall = Date.now();
      const key = name.startsWith("log_") ? randomUUID() : undefined;
      try {
        // What can wait doesn't need a long search first.
        await this.#connect(this.book.all()[0], key && this.book.all()[0]?.later);
        return await this.#request("call", { name, arguments: args, ...(key && { key }) }, CALL_TIMEOUT);
      } catch (error) {
        const phone = this.book.all()[0];
        if (!key || !phone?.later || !AWAY.includes(error.code)) throw error;
        this.later.add({ key, phone: phone.id, name, arguments: dated(args, properties) });
        return {
          ok: true, saved_for_later: true, waiting: this.later.waiting(phone.id).length,
          message: `Not in the diary yet, because Fud AI isn't open on ${phone.phone}. This computer keeps it and adds it when Fud AI is open there again.`,
        };
      }
    });
  }

  /** Makes sure there is a live connection to the phone in use. */
  connect() {
    return this.#inTurn(async () => {
      await this.#connect();
      return this.#phone;
    });
  }

  disconnect() {
    this.#wire?.close();
    this.#wire = null;
  }

  /** While something waits for a phone, or may soon, looks every few seconds whether Fud AI is open there. */
  watch() {
    let looks = 0;
    setInterval(() => {
      if (this.#wire && !this.#isLooking && Date.now() - this.#lastUsed > IDLE) this.disconnect();
      const phones = new Set(this.later.waiting().map(({ phone }) => phone));
      const isWaiting = phones.size > 0;
      const inUse = this.book.all()[0];
      if (inUse && !inUse.later && !this.#wire && Date.now() - this.#lastCall < ASK_AGAIN) phones.add(inUse.id);
      if (!phones.size || this.#isLooking) return;
      this.#isLooking = true;
      this.#inTurn(async () => {
        const wasOpen = this.#wire?.isOpen;
        // Now and then everywhere, in case the phone has a new address.
        const isQuick = !isWaiting || ++looks % 6 !== 0;
        for (const phone of this.book.all()) if (phones.has(phone.id)) await this.#connect(phone, isQuick).catch(() => {});
        if (!wasOpen) this.disconnect();
      }).finally(() => { this.#isLooking = false; });
    }, LOOK_EVERY).unref();
  }

  #inTurn(work) {
    const result = this.#queue.then(work);
    this.#queue = result.catch(() => {});
    return result;
  }

  async #connect(phone = this.book.all()[0], isQuick = false) {
    if (!phone) throw new LinkError("not_paired");
    await this.#open(phone, isQuick);
    for (const item of this.later.waiting(phone.id)) {
      const result = await this.#request("call", { name: item.name, arguments: item.arguments, key: item.key }, CALL_TIMEOUT)
        .catch((error) => { throw Object.assign(error, { sent: false }); });
      if (result.ok !== false) this.later.remove(item);
      else if (result.error === "cancelled") return;
      else this.later.fail(item, String(result.message ?? result.error));
    }
  }

  /** `isQuick` tries only the addresses the phone had before. */
  async #open(phone, isQuick) {
    if (this.#wire?.isOpen && this.#phone.id === phone.id) {
      if (Date.now() - this.#lastUsed < 5000) return;
      // The phone may have been locked or left the Wi-Fi without saying so.
      try {
        await this.#request("ping", undefined, 3000);
        return;
      } catch { /* closed by #request */ }
    }
    this.disconnect();
    let failure = new LinkError("not_found");
    const attempt = async (place) => {
      let wire;
      try {
        wire = await openWire(place);
        await startSession(wire, phone);
        this.#wire = wire;
        const hello = await this.#request("hello", undefined, 4000);
        const tailscale = typeof hello.tailscale === "string" ? parseAddress(hello.tailscale) : null;
        this.#phone = { ...phone, phone: hello.phone ?? phone.phone, address: place, tailscale, later: hello.later === true };
        this.book.update(this.#phone);
        this.onTools(hello.tools);
        this.#noticeClosing(wire, phone);
        return true;
      } catch (error) {
        wire?.close();
        this.#wire = null;
        if (error.code !== "unreachable") failure = error;
        return false;
      }
    };
    const known = [phone.address, phone.tailscale].filter((place, index, all) => place && !(index && place.host === all[0]?.host && place.port === all[0].port));
    for (const place of known) if (await attempt(place)) return;
    if (isQuick) throw failure;
    // Another phone of this person answers too, but doesn't know this approval.
    const others = this.book.all().filter(({ id }) => id !== phone.id).flatMap(({ address, tailscale }) => [address, tailscale]);
    for (const place of await findEverywhere()) {
      if (!others.some((other) => other?.host === place.host && other.port === place.port) && await attempt(place)) return;
    }
    throw await noPhone(failure);
  }

  /** The phone also closes the connection when its switches change, so ask again what they are. */
  #noticeClosing(wire, phone) {
    wire.onClose = () => {
      if (this.#wire !== wire) return;
      this.#wire = null;
      setTimeout(() => this.#inTurn(() => this.#connect(this.book.all().find(({ id }) => id === phone.id), true)).catch(() => {}), 1000).unref();
    };
  }

  async #request(method, params, timeout) {
    const id = this.#nextID++;
    const wire = this.#wire;
    this.#lastUsed = Date.now();
    wire.send({ id, method, ...(params && { params }) });
    try {
      const reply = await wire.receive(timeout);
      if (reply.id !== id) throw new LinkError("bad_message");
      this.#lastUsed = Date.now();
      if (reply.error) throw new LinkError(String(reply.error));
      return reply.result ?? {};
    } catch (error) {
      // A late answer would be taken for the next one.
      this.disconnect();
      if (method === "call") error.sent = true;
      throw error;
    }
  }
}
