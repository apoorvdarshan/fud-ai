import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

// The site-wide Content Security Policy from _headers, as { directive: [sources] }.
const policy = Object.fromEntries(readFileSync(new URL("../_headers", import.meta.url), "utf8")
  .match(/Content-Security-Policy: (.+)/)[1].split(";")
  .map((directive) => directive.trim().split(/\s+/))
  .map(([name, ...sources]) => [name, sources]));

it("lets Cloudflare Web Analytics and the visitor counter run", () => {
  expect(policy["script-src"]).toContain("https://static.cloudflareinsights.com");
  expect(policy["connect-src"]).toEqual(expect.arrayContaining(["https://cloudflareinsights.com", "https://visits.apoorvdarshan.com"]));
});