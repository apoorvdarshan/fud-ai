import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { english, landingPath, landings } from "../content/landings.mjs";
import { checkLanding, plain, renderLanding, text } from "../scripts/build-landings.mjs";
import { hreflangLinks } from "../scripts/sitemap.mjs";

const read = (file) => readFileSync(new URL(`../${file}`, import.meta.url), "utf8");
const chrome = ["<style></style>", "<header></header>", "<footer></footer>"];

describe("localized pages", () => {
  it("renders bold text and marks links to this site’s pages as English", () => {
    expect(text("**Foto:** [Anleitung](/guides/gemini-api-key), [GitHub](https://github.com/x) & `a`"))
      .toBe('<strong>Foto:</strong> <a hreflang="en" href="/guides/gemini-api-key">Anleitung</a>, <a href="https://github.com/x">GitHub</a> &amp; <code>a</code>');
    expect(plain("**Foto:** [Anleitung](/guides/x) `a`")).toBe("Foto: Anleitung a");
  });

  it.each(landings)("builds $name with every language linked", async (landing) => {
    const { default: page } = await import(`../content/landings/${landing.folder}.mjs`);
    const html = renderLanding(landing, page, chrome);
    expect(html).toContain(`<html lang="${landing.language}">`);
    expect(html).toContain(`<link rel="canonical" href="https://www.fud-ai.app${landingPath(landing)}">`);
    expect(hreflangLinks(html)).toEqual(hreflangLinks(read("free-ai-calorie-tracker.html")));
    expect(html).not.toMatch(/\*\*|\]\(|undefined/);
    const [, data] = html.match(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/);
    expect(JSON.parse(data)["@graph"][1].mainEntity).toHaveLength(page.faqs.length);
    expect(() => checkLanding(landing.folder, { ...page, description: "short" })).toThrow("description");
  });

  it("lists every language in the footer and keeps the built pages out of git", () => {
    const [, footer] = read("index.html").match(/<nav class="footer-languages"([\s\S]*?)<\/nav>/);
    const links = [...footer.matchAll(/href="([^"]+)" hreflang="([^"]+)"/g)].map(([, href, language]) => [language, href]);
    expect(links).toEqual([["en", english], ...landings.map((landing) => [landing.language, landingPath(landing)])]);
    const ignored = read(".gitignore").split("\n");
    for (const { folder } of landings) expect(ignored).toContain(`/${folder}/`);
  });
});
