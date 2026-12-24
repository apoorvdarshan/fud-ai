// The phones this computer may use, and the open connection to one of them.
import { chmodSync, mkdirSync, readFileSync, renameSync, writeFileSync } from "node:fs";
import { connect } from "node:net";
import { homedir, hostname } from "node:os";
import { join } from "node:path";
import { DEFAULT_PORT, findPhones, findTailscalePhones, isBlocked, isTailscale } from "./discover.mjs";
import { LinkError, startPairing, startSession, Wire } from "./secure.mjs";

/** A little longer than the phone waits for the person to answer. */
const CALL_TIMEOUT = 55_000;

export function configFolder() {
  if (process.env.FUD_AI_HOME) return process.env.FUD_AI_HOME;
  const base = process.platform === "win32" ? process.env.APPDATA : process.env.XDG_CONFIG_HOME;
  return join(base || join(homedir(), ".config"), "fud-ai");
}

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

  remove(id) {
    this.#save(this.all().filter((phone) => phone.id !== id));
  }

  #save(phones) {
    writePrivately(this.#file, JSON.stringify({ phones }, null, 2));
  }
}

export function writePrivately(file, text) {
  mkdirSync(configFolder(), { recursive: true, mode: 0o700 });
  const draft = `${file}.${process.pid}.tmp`;
  writeFileSync(draft, text, { mode: 0o600 });
  chmodSync(draft, 0o600);
  renameSync(draft, file);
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
    const timer = setTimeout(() => socket.destroy(new Error("No answer")), isTailscale(host) ? 5000 : 2000);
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
  /** Called with the phone's tools after each new connection. */
  onTools = () => {};
  #wire = null;
  #phone = null;
  #pairing = null;
  #lastUsed = 0;
  #nextID = 1;
  #queue = Promise.resolve();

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
    this.#wire?.close();
    this.#wire = null;
    await this.#connect();
    return this.#phone;
  }

  /** Runs one action on the phone. Calls wait for each other, as they do on the phone. */
  call(name, args) {
    const result = this.#queue.then(async () => {
      await this.#connect();
      return this.#request("call", { name, arguments: args }, CALL_TIMEOUT);
    });
    this.#queue = result.catch(() => {});
    return result;
  }

  /** Makes sure there is a live connection, for `phones` too. */
  async connect() {
    await this.#connect();
    return this.#phone;
  }

  disconnect() {
    this.#wire?.close();
    this.#wire = null;
  }

  async #connect() {
    if (this.#wire?.isOpen) {
      if (Date.now() - this.#lastUsed < 5000) return;
      // The phone may have been locked or left the Wi-Fi without saying so.
      try {
        await this.#request("ping", undefined, 2000);
        return;
      } catch { this.disconnect(); }
    }
    const phones = this.book.all();
    if (!phones.length) throw new LinkError("not_paired");
    let failure = new LinkError("not_found");
    const attempt = async (place, candidates) => {
      for (const phone of candidates) {
        let wire;
        try {
          wire = await openWire(place);
          await startSession(wire, phone);
          this.#wire = wire;
          const hello = await this.#request("hello", undefined, 4000);
          const tailscale = typeof hello.tailscale === "string" ? parseAddress(hello.tailscale) : null;
          this.#phone = { ...phone, phone: hello.phone ?? phone.phone, address: place, tailscale };
          if (JSON.stringify(this.book.all()[0]) !== JSON.stringify(this.#phone)) this.book.putFirst(this.#phone);
          this.onTools(hello.tools);
          return true;
        } catch (error) {
          wire?.close();
          this.#wire = null;
          if (error.code === "unreachable") return false;
          failure = error;
        }
      }
      return false;
    };
    for (const phone of phones) {
      for (const place of [phone.address, phone.tailscale]) if (place && await attempt(place, [phone])) return;
    }
    for (const place of await findEverywhere()) if (await attempt(place, phones)) return;
    throw await noPhone(failure);
  }

  async #request(method, params, timeout) {
    const id = this.#nextID++;
    const wire = this.#wire;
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
