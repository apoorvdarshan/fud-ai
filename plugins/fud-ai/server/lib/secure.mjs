// The encrypted connection to the phone. shared/computer-link/README.md describes it.
import { createCipheriv, createDecipheriv, createECDH, createHash, hkdfSync, randomBytes, timingSafeEqual } from "node:crypto";

export const VERSION = 1;
const MAX_PLAIN = 4096;
const MAX_SEALED = 1024 * 1024;

export class LinkError extends Error {
  constructor(code, message = code) {
    super(message);
    this.code = code;
  }
}

export const sha256 = (...parts) => {
  const hash = createHash("sha256");
  for (const part of parts) hash.update(part);
  return hash.digest();
};

export function newKey(privateKey) {
  const key = createECDH("prime256v1");
  if (privateKey) key.setPrivateKey(privateKey);
  else key.generateKeys();
  return key;
}

export const commitment = (phoneKey, computerKey, phoneNonce) => sha256("fudai commit", phoneKey, computerKey, phoneNonce);

export function pairingCode(computerKey, phoneKey, computerNonce, phoneNonce) {
  const digits = sha256("fudai code", computerKey, phoneKey, computerNonce, phoneNonce).readUInt32BE(0) % 1_000_000;
  return String(digits).padStart(6, "0");
}

/** The two directions' keys: [computer → phone, phone → computer]. */
export function directionKeys(input, transcript, info) {
  const bytes = Buffer.from(hkdfSync("sha256", input, transcript, info, 64));
  return [bytes.subarray(0, 32), bytes.subarray(32)];
}

const nonceFor = (counter) => {
  const nonce = Buffer.alloc(12);
  nonce.writeBigUInt64BE(counter, 4);
  return nonce;
};

export function seal(key, counter, plain) {
  const cipher = createCipheriv("aes-256-gcm", key, nonceFor(counter));
  return Buffer.concat([cipher.update(plain), cipher.final(), cipher.getAuthTag()]);
}

export function open(key, counter, sealed) {
  if (sealed.length < 16) throw new LinkError("bad_message");
  const decipher = createDecipheriv("aes-256-gcm", key, nonceFor(counter));
  decipher.setAuthTag(sealed.subarray(-16));
  return Buffer.concat([decipher.update(sealed.subarray(0, -16)), decipher.final()]);
}

export const b64 = (bytes) => Buffer.from(bytes).toString("base64");

export function bytes(value, length) {
  const result = typeof value === "string" ? Buffer.from(value, "base64") : Buffer.alloc(0);
  if (result.length !== length) throw new LinkError("bad_message");
  return result;
}

/** Whole messages over a socket, plain at first and encrypted once `secure` is called. */
export class Wire {
  #socket;
  #buffer = Buffer.alloc(0);
  #messages = [];
  #waiting = [];
  #failure = null;
  #transcript = [];
  #keys = null;
  #sent = 0n;
  #received = 0n;
  /** Called when the phone closes the connection. */
  onClose = () => {};

  constructor(socket) {
    this.#socket = socket;
    socket.setNoDelay(true);
    socket.on("data", (chunk) => this.#take(chunk));
    socket.on("error", (error) => this.#fail(new LinkError("disconnected", error.message)));
    socket.on("close", () => {
      this.#fail(new LinkError("disconnected"));
      this.onClose();
    });
  }

  get isOpen() {
    return this.#failure === null;
  }

  /** sendKey and receiveKey; everything from here on is encrypted. */
  secure(sendKey, receiveKey) {
    this.#keys = { sendKey, receiveKey };
  }

  /** SHA-256 of the plain messages so far, in the order they crossed the wire. */
  transcript() {
    return sha256(...this.#transcript);
  }

  send(message) {
    if (this.#failure) throw this.#failure;
    let body = Buffer.from(JSON.stringify(message));
    if (this.#keys) body = seal(this.#keys.sendKey, this.#sent++, body);
    else this.#transcript.push(body);
    const length = Buffer.alloc(4);
    length.writeUInt32BE(body.length);
    this.#socket.write(Buffer.concat([length, body]));
  }

  async receive(timeout) {
    const body = await this.#next(timeout);
    let plain = body;
    if (this.#keys) {
      try {
        plain = open(this.#keys.receiveKey, this.#received++, body);
      } catch {
        this.close();
        throw new LinkError("bad_message");
      }
    } else {
      this.#transcript.push(body);
    }
    try {
      return JSON.parse(plain.toString("utf8"));
    } catch {
      this.close();
      throw new LinkError("bad_message");
    }
  }

  close() {
    this.#socket.destroy();
    this.#fail(new LinkError("disconnected"));
  }

  #next(timeout) {
    if (this.#messages.length) return Promise.resolve(this.#messages.shift());
    if (this.#failure) return Promise.reject(this.#failure);
    return new Promise((resolve, reject) => {
      const waiter = { resolve, reject };
      const timer = timeout && setTimeout(() => {
        this.#waiting = this.#waiting.filter((other) => other !== waiter);
        reject(new LinkError("timeout"));
      }, timeout);
      waiter.resolve = (value) => (clearTimeout(timer), resolve(value));
      waiter.reject = (error) => (clearTimeout(timer), reject(error));
      this.#waiting.push(waiter);
    });
  }

  #take(chunk) {
    this.#buffer = Buffer.concat([this.#buffer, chunk]);
    while (this.#buffer.length >= 4) {
      const length = this.#buffer.readUInt32BE(0);
      if (length > (this.#keys ? MAX_SEALED : MAX_PLAIN)) {
        this.#fail(new LinkError("bad_message"));
        this.#socket.destroy();
        return;
      }
      if (this.#buffer.length < 4 + length) return;
      const body = this.#buffer.subarray(4, 4 + length);
      this.#buffer = this.#buffer.subarray(4 + length);
      const waiter = this.#waiting.shift();
      if (waiter) waiter.resolve(body);
      else this.#messages.push(body);
    }
  }

  #fail(error) {
    if (this.#failure) return;
    this.#failure = error;
    for (const waiter of this.#waiting.splice(0)) waiter.reject(error);
  }
}

function checkReply(reply) {
  if (reply.error) throw new LinkError(String(reply.error));
  if (reply.v !== VERSION) throw new LinkError("version");
}

/** Asks the phone to approve this computer. `answer` waits for the person's tap. */
export async function startPairing(wire, name) {
  const key = newKey();
  const computerKey = key.getPublicKey();
  wire.send({ v: VERSION, mode: "pair", key: b64(computerKey), name });
  const reply = await wire.receive(4000);
  checkReply(reply);
  const phoneKey = bytes(reply.key, 65);
  const commit = bytes(reply.commit, 32);
  const computerNonce = randomBytes(32);
  wire.send({ nonce: b64(computerNonce) });
  const phoneNonce = bytes((await wire.receive(4000)).nonce, 32);
  if (!timingSafeEqual(commit, commitment(phoneKey, computerKey, phoneNonce))) {
    wire.close();
    throw new LinkError("bad_message");
  }
  const [toPhone, toComputer] = directionKeys(key.computeSecret(phoneKey), wire.transcript(), "fudai pair");
  wire.secure(toPhone, toComputer);
  return {
    code: pairingCode(computerKey, phoneKey, computerNonce, phoneNonce),
    answer: async (timeout) => {
      const { paired, error } = await wire.receive(timeout);
      wire.close();
      if (!paired) throw new LinkError(String(error ?? "declined"));
      return { id: String(paired.id), secret: b64(bytes(paired.secret, 32)), phone: String(paired.phone ?? "Phone") };
    },
  };
}

/** Opens an encrypted connection to a phone that approved this computer. */
export async function startSession(wire, { id, secret }) {
  const key = newKey();
  wire.send({ v: VERSION, mode: "session", id, key: b64(key.getPublicKey()), nonce: b64(randomBytes(32)) });
  const reply = await wire.receive(4000);
  checkReply(reply);
  const input = Buffer.concat([key.computeSecret(bytes(reply.key, 65)), bytes(secret, 32)]);
  wire.secure(...directionKeys(input, wire.transcript(), "fudai session"));
}
