/** The encryption of shared/chatgpt-link/README.md, and the hashes this Worker keeps instead of secrets. */

const encoder = new TextEncoder();
const decoder = new TextDecoder("utf-8", { fatal: true, ignoreBOM: false });
const NONCE = 12;
const TAG = 16;

/** Its message never says what was being read. */
export class UnreadableError extends Error {
  constructor() { super("unreadable"); }
}

export function toBase64(bytes: Uint8Array): string {
  let text = "";
  for (let i = 0; i < bytes.length; i += 8192) text += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(text);
}

/** Standard alphabet with padding, written the one right way; null for anything else. */
export function fromBase64(text: unknown): Uint8Array<ArrayBuffer> | null {
  if (typeof text !== "string" || text.length % 4 !== 0 || !/^[A-Za-z0-9+/]*={0,2}$/.test(text)) return null;
  const bytes = Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0));
  return toBase64(bytes) === text ? bytes : null;
}

export function randomText(bytes: number): string {
  return toBase64(crypto.getRandomValues(new Uint8Array(bytes))).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function hex(bytes: ArrayBuffer): string {
  return Array.from(new Uint8Array(bytes), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

export async function sha256(text: string): Promise<ArrayBuffer> {
  return crypto.subtle.digest("SHA-256", encoder.encode(text));
}

export async function hmac(secret: string | Uint8Array<ArrayBuffer>, text: string): Promise<ArrayBuffer> {
  const raw = typeof secret === "string" ? encoder.encode(secret) : secret;
  const key = await crypto.subtle.importKey("raw", raw, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return crypto.subtle.sign("HMAC", key, encoder.encode(text));
}

/** Compares two texts without showing by its timing where they differ, or how long either is. */
export async function sameText(left: string, right: string): Promise<boolean> {
  const [a, b] = await Promise.all([sha256(left), sha256(right)]);
  return crypto.subtle.timingSafeEqual(a, b);
}

/** One link's 32-byte key, for blobs of one link. */
export class Box {
  private constructor(private readonly key: CryptoKey, private readonly raw: Uint8Array<ArrayBuffer>, private readonly link: string) {}

  static async open(key: string, link: string): Promise<Box> {
    const raw = fromBase64(key);
    if (raw?.length !== 32) throw new UnreadableError();
    return new Box(await crypto.subtle.importKey("raw", raw, "AES-GCM", false, ["encrypt", "decrypt"]), raw, link);
  }

  private about(kind: string) { return encoder.encode(`fudai-link|v1|${this.link}|${kind}`); }

  async seal(kind: string, value: unknown): Promise<Uint8Array<ArrayBuffer>> {
    const nonce = crypto.getRandomValues(new Uint8Array(NONCE));
    const sealed = await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: this.about(kind) }, this.key, encoder.encode(JSON.stringify(value)));
    const blob = new Uint8Array(NONCE + sealed.byteLength);
    blob.set(nonce);
    blob.set(new Uint8Array(sealed), NONCE);
    return blob;
  }

  async read(kind: string, blob: ArrayBuffer | Uint8Array<ArrayBuffer>): Promise<unknown> {
    const bytes = blob instanceof Uint8Array ? blob : new Uint8Array(blob);
    if (bytes.length < NONCE + TAG) throw new UnreadableError();
    try {
      const plain = await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: bytes.subarray(0, NONCE), additionalData: this.about(kind) }, this.key, bytes.subarray(NONCE),
      );
      return JSON.parse(decoder.decode(plain));
    } catch {
      // The original error can quote the text.
      throw new UnreadableError();
    }
  }

  /** A fingerprint only somebody with the key can make. */
  async fingerprint(text: string): Promise<string> { return hex(await hmac(this.raw, text)); }
}

// One-time codes. Durable Objects keep a month of recovery history, so while a code is open the
// phone's key is stored under a key made from CODE_SECRET and the code together, and the code only
// as a keyed hash. Neither the storage nor the secret is enough alone.

const ALPHABET = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
export const CODE_LENGTH = 8;

export function newCode(): string {
  let code = "";
  while (code.length < CODE_LENGTH) {
    // 240 is the last multiple of 30 that fits in a byte: every letter is equally likely.
    for (const byte of crypto.getRandomValues(new Uint8Array(16))) if (byte < 240 && code.length < CODE_LENGTH) code += ALPHABET[byte % 30];
  }
  return code;
}

/** What the person typed as a code, or null when it can't be one. */
export function readCode(typed: string): string | null {
  const code = typed.toUpperCase().replace(/[\s\p{Pd}]/gu, "");
  return code.length === CODE_LENGTH && [...code].every((letter) => ALPHABET.includes(letter)) ? code : null;
}

export async function codeName(secret: string, code: string): Promise<string> {
  return hex(await hmac(secret, `fudai-code|name|${code}`));
}

async function codeKey(secret: string, code: string): Promise<CryptoKey> {
  return crypto.subtle.importKey("raw", await hmac(secret, `fudai-code|key|${code}`), "AES-GCM", false, ["encrypt", "decrypt"]);
}

export async function sealForCode(secret: string, code: string, link: string, key: string): Promise<ArrayBuffer> {
  const nonce = crypto.getRandomValues(new Uint8Array(NONCE));
  const sealed = await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: encoder.encode(link) }, await codeKey(secret, code), encoder.encode(key));
  const blob = new Uint8Array(NONCE + sealed.byteLength);
  blob.set(nonce);
  blob.set(new Uint8Array(sealed), NONCE);
  return blob.buffer;
}

export async function openWithCode(secret: string, code: string, link: string, blob: ArrayBuffer): Promise<string> {
  const plain = await crypto.subtle.decrypt(
    { name: "AES-GCM", iv: blob.slice(0, NONCE), additionalData: encoder.encode(link) }, await codeKey(secret, code), blob.slice(NONCE),
  );
  return decoder.decode(plain);
}
