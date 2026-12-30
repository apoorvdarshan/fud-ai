import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";
import { expect, it, vi } from "vitest";

const read = (name) => readFileSync(new URL(`../${name}`, import.meta.url), "utf8");
const source = read("join-challenge.js");
const html = read("join-challenge.html");

// Runs join-challenge.js on a stub page. Anything else it reached for would throw.
function visit(hash, clipboard) {
  const elements = Object.fromEntries(["invite", "no-code", "code", "copy", "copied", "open"].map((id) =>
    [id, { textContent: "", addEventListener(_, run) { this.click = run; } }]));
  const location = { hash };
  let change;
  runInNewContext(source, {
    document: { getElementById: (id) => elements[id] }, location, navigator: { clipboard },
    window: { addEventListener: (_, run) => { change = run; } },
  });
  return { ...elements, go: (next) => { location.hash = next; change(); } };
}

it("shows the code and hands it to the app", () => {
  for (const hash of ["#ABCDEFGHJK", "#abcde-fghjk", "#ABCDE%20FGHJK"]) {
    const page = visit(hash);
    expect([page.invite.hidden, page["no-code"].hidden]).toEqual([false, true]);
    expect(page.code.textContent).toBe("ABCDE-FGHJK");
    expect(page.open.href).toBe("fudai://join-challenge#ABCDEFGHJK");
  }
});

it("shows the page without a code for anything else after the #", () => {
  for (const hash of ["", "#", "#ABC", "#ABCDEFGHJ0", "#%", "#%E0%A4%A", "#<img src=x onerror=alert(1)>", "#javascript:alert(1)", `#${"A".repeat(5000)}`]) {
    const page = visit(hash);
    expect([page.invite.hidden, page["no-code"].hidden, page.code.textContent], hash).toEqual([true, false, ""]);
    expect(page.open.href).toBe("fudai://join-challenge");
  }
  expect(source).not.toMatch(/innerHTML|insertAdjacent|document\.write|fetch|sendBeacon|Storage/);
});

it("follows a second link opened in the same tab", () => {
  const page = visit("#ABCDEFGHJK");
  page.go("#MNPQRSTVWX");
  expect(page.code.textContent).toBe("MNPQR-STVWX");
  page.go("#nope");
  expect(page.invite.hidden).toBe(true);
});

it("copies the code, and says so when it can't", async () => {
  const writeText = vi.fn().mockResolvedValue();
  const page = visit("#ABCDEFGHJK", { writeText });
  await page.copy.click();
  expect(writeText).toHaveBeenCalledWith("ABCDE-FGHJK");
  expect(page.copied.textContent).toBe("Copied.");
  for (const clipboard of [undefined, { writeText: () => Promise.reject(new Error()) }]) {
    const blocked = visit("#ABCDEFGHJK", clipboard);
    await blocked.copy.click();
    expect(blocked.copied.textContent).toContain("Couldn't copy");
  }
});

it("is a page the strict policy allows, out of search and the sitemap", () => {
  expect(html).toContain('<meta name="robots" content="noindex" />');
  expect(html.match(/<script\b[^>]*>/g)).toEqual(['<script src="/join-challenge.js?v=1">']);
  expect(html).not.toMatch(/<style|\sstyle=|\son\w+=/);
  expect(read("sitemap.xml")).not.toContain("join-challenge");
  for (const link of ["https://apps.apple.com/", "https://play.google.com/"]) expect(html).toContain(link);
});
