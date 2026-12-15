import { readFileSync } from "node:fs";
import { expect, it } from "vitest";

// The rules in _headers, in file order.
const rules = [];
for (const raw of readFileSync(new URL("../_headers", import.meta.url), "utf8").split("\n")) {
  const line = raw.trim();
  if (!line || line.startsWith("#")) continue;
  if (raw === line) rules.push({ path: new RegExp(`^${line.replace(/[.+?^${}()|[\]\\]/g, "\\$&").replaceAll("*", ".*")}$`), set: [], unset: [] });
  else if (line.startsWith("!")) rules.at(-1).unset.push(line.slice(1).trim().toLowerCase());
  else rules.at(-1).set.push([line.slice(0, line.indexOf(":")).trim().toLowerCase(), line.slice(line.indexOf(":") + 1).trim()]);
}

// The headers a path gets: every matching rule applies in order, and a header set by
// several rules is sent once per rule (two Content-Security-Policy headers are two
// policies, and the browser enforces both).
function headersFor(path) {
  const headers = {};
  for (const rule of rules.filter((r) => r.path.test(path))) {
    for (const name of rule.unset) delete headers[name];
    for (const [name, value] of rule.set) (headers[name] ??= []).push(value);
  }
  return headers;
}

function allows(path, directive, source) {
  return (headersFor(path)["content-security-policy"] ?? []).every((value) => {
    const policy = Object.fromEntries(value.split(";").map((d) => d.trim().split(/\s+/)).map(([name, ...sources]) => [name, sources]));
    const sources = policy[directive] ?? policy["default-src"];
    return !sources || sources.includes(source);
  });
}

it("lets Cloudflare Web Analytics, the visitor counter and same-origin requests run on ordinary pages", () => {
  for (const path of ["/", "/privacy", "/pt-br/contador-de-calorias-com-ia-gratis"]) {
    expect(allows(path, "script-src", "https://static.cloudflareinsights.com")).toBe(true);
    for (const source of ["'self'", "https://cloudflareinsights.com", "https://visits.apoorvdarshan.com"]) {
      expect(allows(path, "connect-src", source)).toBe(true);
    }
    expect(String(headersFor(path)["cache-control"] ?? "")).not.toContain("no-transform");
  }
});

it("keeps Cloudflare Web Analytics off the page that opens shared meals", () => {
  for (const path of ["/add-meal", "/add-meal.html"]) {
    expect(headersFor(path)["cache-control"]).toEqual(["public, max-age=0, must-revalidate, no-transform"]);
    expect(allows(path, "script-src", "https://static.cloudflareinsights.com")).toBe(false);
    expect(allows(path, "connect-src", "https://cloudflareinsights.com")).toBe(false);
    expect(allows(path, "script-src", "'unsafe-inline'")).toBe(true);
    expect(headersFor(path)["referrer-policy"].at(-1)).toBe("no-referrer");
  }
});