/**
 * A phone and ChatGPT for the tests and for scripts/e2e.ts. They follow shared/chatgpt-link/README.md and the
 * OAuth and MCP rules by themselves and use nothing of this Worker's code, so a mistake there shows.
 */
type Send = (request: Request) => Promise<Response>;
export type Json = Record<string, any>;

const bytes = (text: string) => new TextEncoder().encode(text);
const base64 = (data: Uint8Array) => btoa(String.fromCharCode(...data));
const unbase64 = (text: string) => Uint8Array.from(atob(text), (letter) => letter.charCodeAt(0));
const url64 = (data: Uint8Array) => base64(data).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "");
const anAddress = () => `10.${random(3).join(".")}`;
const random = (size: number) => crypto.getRandomValues(new Uint8Array(size));

export async function seal(key: string, link: string, kind: string, value: unknown, nonce = random(12)): Promise<string> {
  const aes = await crypto.subtle.importKey("raw", unbase64(key), "AES-GCM", false, ["encrypt"]);
  const text = typeof value === "string" ? value : JSON.stringify(value);
  const sealed = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: bytes(`fudai-link|v1|${link}|${kind}`) }, aes, bytes(text)));
  return base64(Uint8Array.of(...nonce, ...sealed));
}

export async function unseal(key: string, link: string, kind: string, blob: string): Promise<string> {
  const aes = await crypto.subtle.importKey("raw", unbase64(key), "AES-GCM", false, ["decrypt"]), data = unbase64(blob);
  return new TextDecoder().decode(await crypto.subtle.decrypt({ name: "AES-GCM", iv: data.slice(0, 12), additionalData: bytes(`fudai-link|v1|${link}|${kind}`) }, aes, data.slice(12)));
}

export const STATE = {
  platform: "ios", app: "9.7.0", time_zone: "UTC", day_start_minutes: 0, writes: true,
  goals: { calories: 2200, protein_g: 150, carbs_g: 220, fat_g: 70, nutrients: { fiber: 30 } }, water: { goal_ml: 2500 },
};

export class Phone {
  link = "";
  token = "";
  key = base64(random(32));
  readonly origin: string;
  readonly send: Send;
  readonly address = anAddress();
  constructor(origin: string, send: Send) {
    this.origin = origin;
    this.send = send;
  }

  call(method: string, path: string, body?: unknown, token = this.token): Promise<Response> {
    return this.send(new Request(`${this.origin}/v1/links${path}`, {
      method, body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body),
      headers: { "CF-Connecting-IP": this.address, "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    }));
  }

  async turnOn(): Promise<this> {
    const made = await (await this.call("POST", "", { v: 1, platform: "ios" }, "")).json() as Json;
    this.link = made.link;
    this.token = made.token;
    return this;
  }

  async sync(days: Record<string, unknown> = {}, more: { state?: unknown; applied?: number } = {}): Promise<Json> {
    const answer = await this.call("PUT", `/${this.link}/sync`, {
      days: await Promise.all(Object.entries(days).map(async ([day, contents]) => ({ day, blob: await seal(this.key, this.link, `day:${day}`, contents) }))),
      ...(more.state ? { state: await seal(this.key, this.link, "state", more.state) } : {}),
      ...(more.applied === undefined ? {} : { applied: more.applied }),
    });
    if (!answer.ok) throw new Error(`sync ${answer.status}`);
    const { ops, connected } = await answer.json() as Json;
    return { connected, ops: await Promise.all(ops.map(async ({ seq, blob }: Json) => ({ seq, ...JSON.parse(await unseal(this.key, this.link, `op:${seq}`, blob)) }))) };
  }

  async code(): Promise<string> { return ((await (await this.call("POST", `/${this.link}/code`, { key: this.key })).json()) as Json).code; }
  async status(): Promise<Json> { return (await this.call("GET", `/${this.link}`)).json() as Promise<Json>; }
  turnOff(): Promise<Response> { return this.call("DELETE", `/${this.link}`); }
}

export class ChatGPT {
  clientId = "";
  access = "";
  refresh = "";
  scope = "diary:read diary:write";
  redirect = "https://chatgpt.com/connector_platform_oauth_redirect";
  private readonly verifier = url64(random(32));
  private readonly state = url64(random(16));
  private cookies = new Map<string, string>();

  readonly origin: string;
  readonly send: Send;
  readonly address = anAddress();
  constructor(origin: string, send: Send) {
    this.origin = origin;
    this.send = send;
  }

  async register(): Promise<this> {
    const answer = await this.send(new Request(`${this.origin}/oauth/register`, {
      method: "POST", headers: { "Content-Type": "application/json", "CF-Connecting-IP": this.address },
      body: JSON.stringify({ client_name: "ChatGPT", redirect_uris: [this.redirect], token_endpoint_auth_method: "none" }),
    }));
    this.clientId = (await answer.json() as Json).client_id;
    return this;
  }

  async requestUrl(change: Record<string, string | null> = {}): Promise<string> {
    const url = new URL("/authorize", this.origin);
    const challenge = url64(new Uint8Array(await crypto.subtle.digest("SHA-256", bytes(this.verifier))));
    const parameters: Record<string, string | null> = {
      response_type: "code", client_id: this.clientId, redirect_uri: this.redirect, scope: this.scope, state: this.state,
      code_challenge: challenge, code_challenge_method: "S256", resource: `${this.origin}/mcp`, ...change,
    };
    for (const [name, value] of Object.entries(parameters)) if (value !== null) url.searchParams.set(name, value);
    return url.href;
  }

  private async browse(url: string, form?: Record<string, string>, headers: Record<string, string> = {}): Promise<Response> {
    const answer = await this.send(new Request(url, {
      method: form ? "POST" : "GET", redirect: "manual", body: form ? new URLSearchParams(form).toString() : undefined,
      headers: {
        "CF-Connecting-IP": this.address, Cookie: [...this.cookies].map(([name, value]) => `${name}=${value}`).join("; "),
        ...(form ? { "Content-Type": "application/x-www-form-urlencoded", Origin: this.origin, "Sec-Fetch-Site": "same-origin", "Content-Length": String(new URLSearchParams(form).toString().length) } : {}), ...headers,
      },
    }));
    for (const cookie of answer.headers.getSetCookie()) {
      const [, name = "", value = ""] = /^([^=]+)=([^;]*)/.exec(cookie) ?? [];
      if (/max-age=0|expires=thu, 01 jan 1970/i.test(cookie)) this.cookies.delete(name);
      else this.cookies.set(name, value);
    }
    return answer;
  }

  async openPage(change?: Record<string, string | null>, headers?: Record<string, string>): Promise<{ answer: Response; html: string; form: { action: string; handle: string } }> {
    return this.read(await this.browse(await this.requestUrl(change), undefined, headers));
  }

  async submit(form: { action: string; handle: string }, fields: Record<string, string>, headers?: Record<string, string>) {
    return this.read(await this.browse(new URL(form.action, this.origin).href, { handle: form.handle, choice: "allow", ...fields }, headers));
  }

  private async read(answer: Response) {
    const html = await answer.text();
    const plain = (text = "") => text.replace(/&#(\d+);/g, (_, code) => String.fromCharCode(Number(code)));
    return { answer, html, form: { action: plain(/action="([^"]*)"/.exec(html)?.[1]), handle: plain(/name="handle" value="([^"]*)"/.exec(html)?.[1]) } };
  }

  /** Opens the page, types the code and trades the answer for tokens. */
  async connect(fields: Record<string, string>): Promise<this> {
    if (!this.clientId) await this.register();
    const { form } = await this.openPage();
    const { answer } = await this.submit(form, fields);
    const back = new URL(answer.headers.get("Location") ?? "none:");
    if (answer.status !== 303 || back.searchParams.get("state") !== this.state || back.searchParams.get("iss") !== this.origin) throw new Error(`sign-in ${answer.status}`);
    const traded = await this.trade({ grant_type: "authorization_code", code: back.searchParams.get("code") ?? "", redirect_uri: this.redirect, code_verifier: this.verifier });
    if (traded.status !== 200) throw new Error(`token ${traded.status}`);
    return this;
  }

  async trade(fields: Record<string, string>): Promise<{ status: number; body: Json }> {
    const answer = await this.send(new Request(`${this.origin}/oauth/token`, {
      method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded", "CF-Connecting-IP": this.address },
      body: new URLSearchParams({ client_id: this.clientId, resource: `${this.origin}/mcp`, ...fields }).toString(),
    }));
    const text = await answer.text(), body = text ? JSON.parse(text) as Json : {};
    if (body.access_token) this.access = body.access_token;
    if (body.refresh_token) this.refresh = body.refresh_token;
    return { status: answer.status, body };
  }

  renew() { return this.trade({ grant_type: "refresh_token", refresh_token: this.refresh }); }

  post(body: unknown, headers: Record<string, string> = {}): Promise<Response> {
    return this.send(new Request(`${this.origin}/mcp`, {
      method: "POST", body: JSON.stringify(body),
      headers: { "Content-Type": "application/json", Accept: "application/json, text/event-stream", "MCP-Protocol-Version": "2025-11-25", Authorization: `Bearer ${this.access}`, ...headers },
    }));
  }

  async rpc(method: string, params: unknown = {}): Promise<Json> {
    const answer = await this.post({ jsonrpc: "2.0", id: 1, method, params });
    if (!answer.ok) throw new Error(`mcp ${answer.status}`);
    const text = await answer.text();
    return JSON.parse(text.startsWith("{") ? text : /^data: (.*)$/m.exec(text)![1]!) as Json;
  }

  async tool(name: string, args: unknown = {}): Promise<Json> { return (await this.rpc("tools/call", { name, arguments: args })).result as Json; }
}
