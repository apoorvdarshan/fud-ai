import { hex, hmac } from "./crypto";

export async function tooFast(limiter: RateLimit, key: string): Promise<boolean> { return !(await limiter.limit({ key })).success; }

/**
 * Where a request comes from, only as a keyed hash, so an address never leaves this function.
 * One home has a whole IPv6 /64, so those count as one address.
 */
export async function addressOf(request: Request, env: Env): Promise<string> {
  const address = request.headers.get("CF-Connecting-IP") ?? "none";
  return hex(await hmac(env.CODE_SECRET, `fudai-address|${address.includes(":") ? firstHalf(address) : address}`));
}

function firstHalf(address: string): string {
  const [left = "", right] = address.toLowerCase().split("::");
  const head = left.split(":").filter(Boolean), tail = right ? right.split(":") : [];
  const groups = right === undefined ? head : [...head, ...Array<string>(Math.max(0, 8 - head.length - tail.length)).fill("0"), ...tail];
  return groups.slice(0, 4).map((group) => group.replace(/^0+(?=.)/, "")).join(":");
}
