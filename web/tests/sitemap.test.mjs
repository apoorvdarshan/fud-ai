import { mkdtemp, mkdir, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join, sep } from "node:path";
import { pathToFileURL } from "node:url";
import { afterEach, beforeEach, expect, it } from "vitest";
import { checkSitemap, hreflangLinks, renderSitemap } from "../scripts/sitemap.mjs";

const origin = "https://www.fud-ai.app";
let dir, root;

beforeEach(async () => {
  dir = await mkdtemp(join(tmpdir(), "fud-sitemap-"));
  root = pathToFileURL(dir + sep);
  await mkdir(new URL("guides/", root));
});
afterEach(async () => { await rm(dir, { recursive: true, force: true }); });

const page = (file, { path = `/${file.slice(0, -5)}`, date = "2026-11-26", title = file,
  description = `${file} description`, noindex = false, head = "" } = {}) => writeFile(new URL(file, root), `
    <title>${title}</title><meta name="description" content="${description}">
    ${noindex ? '<meta name="robots" content="noindex,follow">' : ""}${head}
    <link rel="canonical" href="${origin}${path}">
    <script type="application/ld+json">${JSON.stringify({
      "@graph": [{ "@type": "WebPage", url: origin + path, dateModified: date }],
    })}</script>`);

it("includes canonical nested guides and skips noindex utility pages", async () => {
  await page("index.html", { path: "/" });
  await page("guides/meal.html");
  await page("add-meal.html", { noindex: true });
  const xml = await renderSitemap(root);
  expect(xml).toContain(`<loc>${origin}/</loc>`);
  expect(xml).toContain(`<loc>${origin}/guides/meal</loc>`);
  expect(xml).not.toContain("add-meal");
  expect(xml).toContain("<lastmod>2026-11-26</lastmod>");
});

it("includes localized pages under pt-br/ at their canonical paths", async () => {
  await mkdir(new URL("pt-br/", root));
  await page("pt-br/contador.html");
  expect(await renderSitemap(root)).toContain(`<loc>${origin}/pt-br/contador</loc>`);
  await page("pt-br/contador.html", { path: "/contador" });
  await expect(renderSitemap(root)).rejects.toThrow("pt-br/contador.html: expected canonical");
});

const hreflang = (pairs) => pairs.map(([language, path]) =>
  `<link rel="alternate" href="${origin}${path}" hreflang="${language}">`).join("\n");
const languagePair = [["en", "/free"], ["pt-BR", "/pt-br/gratis"], ["x-default", "/free"]];

it("reads hreflang links with attributes in any order and either quote style", () => {
  expect(hreflangLinks(`
    <link hreflang="pt-BR" rel="alternate" href="${origin}/b">
    <link href='${origin}/a?x=1&amp;y=2' rel='alternate' hreflang='en' />
    <LINK REL=alternate HREFLANG=x-default HREF=${origin}/a>
    <link rel="canonical" href="${origin}/a">
    <link rel="alternate" type="application/rss+xml" href="/feed.xml">`)).toEqual([
    { language: "pt-br", href: `${origin}/b` },
    { language: "en", href: `${origin}/a?x=1&y=2` },
    { language: "x-default", href: `${origin}/a` },
  ]);
});

it("accepts language versions that list each other with the same hreflang set", async () => {
  await mkdir(new URL("pt-br/", root));
  await page("free.html", { head: hreflang(languagePair) });
  // The same set, written with other attribute orders, quotes, and letter case.
  await page("pt-br/gratis.html", { head: [
    `<link hreflang='pt-br' href='${origin}/pt-br/gratis' rel='alternate'>`,
    `<link href="${origin}/free" rel="alternate" hreflang="EN" />`,
    `<link rel=alternate hreflang=x-default href=${origin}/free>`,
  ].join("\n") });
  const xml = await renderSitemap(root);
  expect(xml).toContain(`<loc>${origin}/free</loc>`);
  expect(xml).toContain(`<loc>${origin}/pt-br/gratis</loc>`);
});

it.each([
  ["has no hreflang links", {}, `${origin}/free: hreflang alternates differ on ${origin}/pt-br/gratis`],
  ["lists a different set", { head: hreflang([["en", "/free"], ["pt-BR", "/pt-br/gratis"]]) }, "hreflang alternates differ"],
  ["is not indexed", { head: hreflang(languagePair), noindex: true }, "hreflang alternates differ"],
  ["leaves itself out", { head: hreflang([["en", "/free"], ["x-default", "/free"]]) },
    "pt-br/gratis.html: hreflang alternates must include the page itself"],
])("rejects an hreflang alternate that %s", async (_, options, message) => {
  await mkdir(new URL("pt-br/", root));
  await page("free.html", { head: hreflang(languagePair) });
  await page("pt-br/gratis.html", options);
  await expect(renderSitemap(root)).rejects.toThrow(message);
});

it("rejects a page that leaves itself out even when its alternates agree", async () => {
  await mkdir(new URL("pt-br/", root));
  const others = hreflang([["en", "/other"], ["pt-BR", "/pt-br/gratis"]]);
  await page("free.html", { head: others });
  await page("other.html", { head: others });
  await page("pt-br/gratis.html", { head: others });
  await expect(renderSitemap(root)).rejects.toThrow("free.html: hreflang alternates must include the page itself");
});

it("checks one-way hreflang links whatever their attribute order or quotes", async () => {
  await mkdir(new URL("pt-br/", root));
  await page("free.html", { head: [
    `<link hreflang='en' href='${origin}/free' rel='alternate'>`,
    `<link hreflang=pt-BR rel=alternate href=${origin}/pt-br/gratis>`,
  ].join("\n") });
  await page("pt-br/gratis.html");
  await expect(renderSitemap(root)).rejects.toThrow(`${origin}/free: hreflang alternates differ on ${origin}/pt-br/gratis`);
});

it.each(["2026-02-31", "2026-99-04"])("rejects invalid calendar date %s", async (date) => {
  await page("guides/meal.html", { date });
  await expect(renderSitemap(root)).rejects.toThrow("invalid WebPage dateModified");
});

it.each(["title", "description"])("rejects a duplicate %s", async (field) => {
  await page("guides/first.html", { [field]: "Duplicate" });
  await page("guides/second.html", { [field]: "Duplicate" });
  await expect(renderSitemap(root)).rejects.toThrow("duplicate title/description");
});

it("rejects an alias as the canonical URL", async () => {
  await page("guides/meal.html", { path: "/guides/meal.html" });
  await expect(renderSitemap(root)).rejects.toThrow("expected canonical");
});

it("rejects stale XML or an incorrect robots sitemap URL", async () => {
  await page("guides/meal.html");
  const xml = new URL("sitemap.xml", root);
  await writeFile(xml, "<urlset/>");
  await expect(checkSitemap(root)).rejects.toThrow("Stale sitemap");
  await writeFile(xml, await renderSitemap(root));
  const robots = new URL("robots.txt", root);
  await writeFile(robots, "User-agent: *\n");
  await expect(checkSitemap(root)).rejects.toThrow("canonical sitemap");
  await writeFile(robots, `Sitemap: ${origin}/sitemap.xml\n`);
  await expect(checkSitemap(root)).resolves.toBeUndefined();
});

it("rejects a robots.txt rule that blocks a sitemap URL", async () => {
  await page("guides/meal.html");
  await writeFile(new URL("sitemap.xml", root), await renderSitemap(root));
  const robots = new URL("robots.txt", root);
  await writeFile(robots, `User-agent: *\nAllow: /\nDisallow: /guides/\n\nSitemap: ${origin}/sitemap.xml\n`);
  await expect(checkSitemap(root)).rejects.toThrow("blocks sitemap URL /guides/meal");
  await writeFile(robots, `User-agent: *\nAllow: /\nDisallow: /api/\n\nSitemap: ${origin}/sitemap.xml\n`);
  await expect(checkSitemap(root)).resolves.toBeUndefined();
});

const checkWithRobots = async (rules) => {
  await page("guides/meal.html");
  await writeFile(new URL("sitemap.xml", root), await renderSitemap(root));
  await writeFile(new URL("robots.txt", root), `${rules}\n\nSitemap: ${origin}/sitemap.xml\n`);
  return checkSitemap(root);
};

it.each([
  ["a wildcard", "User-agent: *\nDisallow: /guides/*"],
  ["an end-anchored path", "User-agent: *\nDisallow: /guides/meal$"],
  ["a wildcard inside the path", "User-agent: *\nDisallow: /*/meal"],
  ["a longer Disallow than the Allow", "User-agent: *\nAllow: /guides/\nDisallow: /guides/m"],
  ["Googlebot's own group", "User-agent: *\nAllow: /\n\nUser-agent: Googlebot\nDisallow: /guides/"],
  ["a group shared by several crawlers", "User-agent: Bingbot\nUser-agent: Googlebot\nDisallow: /"],
])("rejects %s rule that blocks a sitemap URL", async (_, rules) => {
  await expect(checkWithRobots(rules)).rejects.toThrow("blocks sitemap URL /guides/meal");
});

it.each([
  ["a more specific Allow", "User-agent: *\nDisallow: /guides/\nAllow: /guides/meal"],
  ["an Allow that ties a Disallow", "User-agent: *\nDisallow: /guides/\nAllow: /guides/"],
  ["an end anchor that leaves the page out", "User-agent: *\nDisallow: /guides$"],
  ["another crawler's group", "User-agent: GPTBot\nDisallow: /"],
  ["an empty Disallow", "User-agent: *\nDisallow:"],
  ["a commented-out rule", "User-agent: *\n# Disallow: /guides/"],
])("accepts %s", async (_, rules) => {
  await expect(checkWithRobots(rules)).resolves.toBeUndefined();
});

it("rejects a rule that blocks the homepage's sitemap images", async () => {
  await mkdir(new URL("assets/", root));
  await writeFile(new URL("assets/cover.jpg", root), "");
  await page("index.html", { path: "/", head: `<meta property="og:image" content="${origin}/assets/cover.jpg">` });
  const xml = await renderSitemap(root);
  expect(xml).toContain(`<image:loc>${origin}/assets/cover.jpg</image:loc>`);
  await writeFile(new URL("sitemap.xml", root), xml);
  await writeFile(new URL("robots.txt", root), `User-agent: *\nDisallow: /assets/\n\nSitemap: ${origin}/sitemap.xml\n`);
  await expect(checkSitemap(root)).rejects.toThrow("blocks sitemap URL /assets/cover.jpg");
});
