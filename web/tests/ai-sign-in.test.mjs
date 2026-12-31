import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";
import { afterEach, beforeEach, expect, it, vi } from "vitest";

const read = (name) => readFileSync(new URL(`../${name}`, import.meta.url), "utf8");
const source = read("ai-sign-in.js");
const html = read("ai-sign-in.html");

beforeEach(() => { vi.useFakeTimers(); });
afterEach(() => { vi.useRealTimers(); });

// Runs ai-sign-in.js on a stub page. Anything else it reached for would throw.
function visit(url) {
  const { pathname, search } = new URL(url, "https://www.fud-ai.app");
  const elements = Object.fromEntries(["title", "message", "open"].map((id) => [id, {}]));
  const location = { pathname, search, href: "" };
  const history = { replaceState: vi.fn() };
  runInNewContext(source, {
    document: { getElementById: (id) => elements[id] }, location, history, URLSearchParams, setTimeout,
  });
  const automatic = () => { vi.runAllTimers(); return location.href; };
  return { ...elements, history, automatic };
}

it("hands the code and state to the app, by itself and with the button", () => {
  for (const provider of ["openrouter", "huggingface", "coros"]) {
    const page = visit(`/ai-sign-in/${provider}?code=abc-123&state=xyz_9`);
    expect(page.open.href).toBe(`fudai://ai-sign-in/${provider}?code=abc-123&state=xyz_9`);
    expect(page.automatic()).toBe(page.open.href);
    expect(page.title.textContent).toBeUndefined();
  }
});

it("keeps odd characters inside their value and drops everything it doesn't know", () => {
  const page = visit(`/ai-sign-in/openrouter?code=${encodeURIComponent('a&state=evil"><b>+#')}&state=s&next=https://evil.example&key=x`);
  const link = new URL(page.open.href);
  expect(link.searchParams.get("code")).toBe('a&state=evil"><b>+#');
  expect(link.searchParams.getAll("state")).toEqual(["s"]);
  expect([...link.searchParams.keys()]).toEqual(["code", "state"]);
  expect(page.open.href).not.toMatch(/[<>"]/);
});

it("leaves out a value that is far too long", () => {
  expect(visit(`/ai-sign-in/openrouter?code=${"a".repeat(3000)}&state=s`).open.href).toBe("fudai://ai-sign-in/openrouter?state=s");
});

it("takes the code out of the address bar and the history", () => {
  const page = visit("/ai-sign-in/huggingface?code=abc&state=s");
  expect(page.history.replaceState).toHaveBeenCalledWith(null, "", "/ai-sign-in/huggingface");
});

it("still returns to the app when the sign-in was refused", () => {
  const page = visit("/ai-sign-in/huggingface?error=access_denied&state=s");
  expect(page.automatic()).toBe("fudai://ai-sign-in/huggingface?state=s&error=access_denied");
  expect(page.message.textContent).toContain("Nothing was saved");
  // OpenRouter comes back without any values.
  expect(visit("/ai-sign-in/openrouter").automatic()).toBe("fudai://ai-sign-in/openrouter");
});

it("does nothing on any other address", () => {
  for (const path of ["/ai-sign-in", "/ai-sign-in/other?code=a", "/ai-sign-in/openrouter/x?code=a"]) {
    const page = visit(path);
    expect(page.open.href).toBeUndefined();
    expect(page.automatic()).toBe("");
  }
});

it("has no inline script, no third-party address and no visitor counter", () => {
  expect(html.match(/<script\b[^>]*>/g)).toEqual(['<script src="/ai-sign-in.js?v=2">']);
  expect(html).not.toMatch(/https?:\/\/|visits|analytics|<style|\son\w+=/);
  expect(html).toContain('<meta name="robots" content="noindex" />');
  expect(source).not.toMatch(/fetch|XMLHttpRequest|sendBeacon|innerHTML|localStorage|sessionStorage|cookie|console/);
});

it("describes the app to Hugging Face with the address it returns to", () => {
  const app = JSON.parse(read(".well-known/oauth-cimd"));
  expect(app).toEqual({
    client_id: "https://www.fud-ai.app/.well-known/oauth-cimd",
    client_name: "Fud AI",
    client_uri: "https://www.fud-ai.app",
    logo_uri: "https://www.fud-ai.app/assets/fud-app-icon-180.png",
    redirect_uris: ["https://www.fud-ai.app/ai-sign-in/huggingface"],
    token_endpoint_auth_method: "none",
  });
  expect(() => read(new URL(app.logo_uri).pathname.slice(1))).not.toThrow();
});
