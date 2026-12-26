import { access, readFile, readdir, writeFile } from "node:fs/promises";
import { landings } from "../content/landings.mjs";

const site = new URL("../", import.meta.url);
const origin = "https://www.fud-ai.app";
const escapeXml = (text) => text.replace(/[&<>"']/g, (char) =>
  ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&apos;" })[char]);

// Folders whose pages are published under /<folder>/<page>: the generated guides
// and the localized landing pages.
export const pageDirectories = ["guides", ...landings.map(({ folder }) => folder)];

const decodeAttribute = (value) => value.replace(/&(amp|quot|apos|lt|gt|#39);/g, (_, entity) =>
  ({ amp: "&", quot: '"', apos: "'", lt: "<", gt: ">", "#39": "'" })[entity]);

// The hreflang alternates a page declares: <link> tags whose rel includes
// "alternate", with attributes in any order and quoted either way (or not at all).
// Language codes are compared case-insensitively.
export function hreflangLinks(html) {
  const links = [];
  for (const [, attributeText] of html.matchAll(/<link\b((?:[^>"']|"[^"]*"|'[^']*')*)>/gi)) {
    const attributes = new Map();
    for (const [, name, double, single, bare] of attributeText.matchAll(
      /([^\s"'>/=]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+)))?/g)) {
      const key = name.toLowerCase();
      if (!attributes.has(key)) attributes.set(key, decodeAttribute(double ?? single ?? bare ?? ""));
    }
    if (attributes.has("hreflang") && attributes.get("rel")?.toLowerCase().split(/\s+/).includes("alternate")) {
      links.push({ language: attributes.get("hreflang").toLowerCase(), href: attributes.get("href") ?? "" });
    }
  }
  return links;
}

// Index the public HTML pages, not error pages, meal shares, or .html aliases.
// Source lastmod from the page's WebPage schema rather than the build clock.
export async function renderSitemap(root = site) {
  const entries = [];
  const titles = new Set();
  const descriptions = new Set();
  const alternates = new Map();
  const files = (await readdir(root, { withFileTypes: true }))
    .filter((file) => file.isFile() && file.name.endsWith(".html"))
    .map((file) => file.name);
  for (const directory of pageDirectories) {
    const names = await readdir(new URL(`${directory}/`, root)).catch((error) => {
      if (error.code !== "ENOENT") throw error;
      return [];
    });
    for (const name of names) {
      if (name.endsWith(".html")) files.push(`${directory}/${name}`);
    }
  }
  for (const name of files) {
    const html = await readFile(new URL(name, root), "utf8");
    if (/<meta name="robots" content="[^"]*\bnoindex\b/.test(html)) continue;

    const path = name === "index.html" ? "/" : `/${name.slice(0, -5)}`;
    const canonical = `${origin}${path}`;
    if (html.match(/<link rel="canonical" href="([^"]+)">/)?.[1] !== canonical) {
      throw new Error(`${name}: expected canonical ${canonical}`);
    }
    for (const [selector, seen] of [[/<title>([^<]+)<\/title>/, titles], [/<meta name="description" content="([^"]+)">/, descriptions]]) {
      const value = html.match(selector)?.[1];
      if (!value || seen.has(value)) throw new Error(`${name}: missing or duplicate title/description`);
      seen.add(value);
    }
    const languages = hreflangLinks(html);
    if (languages.length) {
      if (!languages.some(({ href }) => href === canonical)) {
        throw new Error(`${name}: hreflang alternates must include the page itself`);
      }
      alternates.set(canonical, {
        set: languages.map(({ language, href }) => `${language} ${href}`).sort().join("\n"),
        hrefs: languages.map(({ href }) => href),
      });
    }

    const schemas = [...html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)]
      .flatMap((match) => {
        const value = JSON.parse(match[1]);
        return value["@graph"] ?? [value];
      });
    const date = schemas.find((value) => value["@type"] === "WebPage" && value.url === canonical)?.dateModified;
    const parsed = new Date(date);
    if (!date || !/^\d{4}-\d{2}-\d{2}$/.test(date) || !Number.isFinite(+parsed) || parsed.toISOString().slice(0, 10) !== date) {
      throw new Error(`${name}: missing or invalid WebPage dateModified`);
    }

    const screenshots = schemas.find((value) => value["@type"] === "SoftwareApplication")?.screenshot ?? [];
    const cover = html.match(/<meta property="og:image" content="([^"]+)">/)?.[1];
    const images = path === "/" ? [...(cover ? [cover] : []), ...screenshots] : [];
    for (const image of images) {
      const url = new URL(image);
      if (url.origin !== origin) throw new Error(`${name}: noncanonical sitemap image`);
      await access(new URL(url.pathname.slice(1), root));
    }
    entries.push({ path, xml: [
      "  <url>",
      `    <loc>${escapeXml(canonical)}</loc>`,
      `    <lastmod>${date}</lastmod>`,
      ...images.map((url) => `    <image:image><image:loc>${escapeXml(url)}</image:loc></image:image>`),
      "  </url>",
    ].join("\n") });
  }
  // Search engines ignore hreflang links that aren't returned. Each page lists itself
  // (checked above), and every language version must be an indexed page that lists
  // the same set, so each one links back to all the others.
  for (const [url, { set, hrefs }] of alternates) {
    for (const href of hrefs) {
      if (alternates.get(href)?.set !== set) throw new Error(`${url}: hreflang alternates differ on ${href}`);
    }
  }
  entries.sort((a, b) => a.path.localeCompare(b.path, "en"));
  return [
    '<?xml version="1.0" encoding="UTF-8"?>',
    '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:image="http://www.google.com/schemas/sitemap-image/1.1">',
    ...entries.map(({ xml }) => xml),
    "</urlset>",
    "",
  ].join("\n");
}

// robots.txt groups: consecutive User-agent lines share the rules that follow them.
export function parseRobots(text) {
  const groups = [];
  let group = null;
  let readingAgents = false;
  for (const raw of text.split(/\r?\n/)) {
    const field = raw.replace(/#.*/, "").match(/^\s*([A-Za-z-]+)\s*:\s*(.*?)\s*$/);
    if (!field) continue;
    const [, name, value] = field;
    const key = name.toLowerCase();
    if (key === "user-agent") {
      if (!readingAgents) groups.push(group = { agents: [], rules: [] });
      group.agents.push(value.toLowerCase());
      readingAgents = true;
      continue;
    }
    readingAgents = false;
    // An empty Disallow allows everything, so it adds no rule.
    if (group && value && (key === "allow" || key === "disallow")) {
      group.rules.push({ allow: key === "allow", pattern: value });
    }
  }
  return groups;
}

// `*` matches any characters and a trailing `$` anchors the end of the path.
const robotsPattern = (pattern) => {
  const anchored = pattern.endsWith("$");
  const body = (anchored ? pattern.slice(0, -1) : pattern)
    .split("*").map((part) => part.replace(/[.+?^${}()|[\]\\]/g, "\\$&")).join(".*");
  return new RegExp(`^${body}${anchored ? "$" : ""}`);
};

// Google's evaluation: a crawler follows the groups that name it, else the `*` groups;
// the longest matching rule wins, and Allow wins a tie.
export function robotsAllows(groups, agent, path) {
  const named = groups.filter((group) => group.agents.includes(agent.toLowerCase()));
  const rules = (named.length ? named : groups.filter((group) => group.agents.includes("*")))
    .flatMap((group) => group.rules);
  let best = null;
  for (const rule of rules) {
    if (!robotsPattern(rule.pattern).test(path)) continue;
    if (!best || rule.pattern.length > best.pattern.length
      || (rule.pattern.length === best.pattern.length && rule.allow)) best = rule;
  }
  return !best || best.allow;
}

export async function checkSitemap(root = site) {
  const xml = await readFile(new URL("sitemap.xml", root), "utf8");
  if (xml !== await renderSitemap(root)) {
    throw new Error("Stale sitemap.xml; run npm --prefix web run sitemap");
  }
  const robots = await readFile(new URL("robots.txt", root), "utf8");
  if (!robots.split(/\r?\n/).includes(`Sitemap: ${origin}/sitemap.xml`)) {
    throw new Error("robots.txt does not reference the canonical sitemap");
  }
  // Search crawlers must be able to fetch every page and image the sitemap lists.
  const groups = parseRobots(robots);
  for (const [, loc] of xml.matchAll(/<(?:image:)?loc>([^<]+)<\/(?:image:)?loc>/g)) {
    const url = new URL(loc.replaceAll("&amp;", "&"));
    if (url.origin !== origin) continue;
    for (const agent of ["Googlebot", "Bingbot"]) {
      if (!robotsAllows(groups, agent, url.pathname + url.search)) {
        throw new Error(`robots.txt blocks sitemap URL ${url.pathname} for ${agent}`);
      }
    }
  }
}

if (process.argv.includes("--write")) await writeFile(new URL("sitemap.xml", site), await renderSitemap());
