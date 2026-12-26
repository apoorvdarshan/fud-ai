import { describe, expect, it } from "vitest";
import { blockText, checkGuideDates, inline, isCalendarDate, renderBlock } from "../scripts/guide-text.mjs";

describe("guide inline text", () => {
  it("escapes HTML and renders code spans and links", () => {
    expect(inline("a < b & `x<y`")).toBe("a &lt; b &amp; <code>x&lt;y</code>");
    expect(inline("See [the guide](/guides/x).")).toBe('See <a href="/guides/x">the guide</a>.');
    expect(inline("[`ios/App.swift`](https://github.com/o/r/blob/main/ios/App.swift) and `b`"))
      .toBe('<a href="https://github.com/o/r/blob/main/ios/App.swift"><code>ios/App.swift</code></a> and <code>b</code>');
  });

  it("keeps link syntax inside a code span as literal text", () => {
    expect(inline("Write `[label](/guides/x)` to link.")).toBe("Write <code>[label](/guides/x)</code> to link.");
    expect(inline("`[x](javascript:alert(1))`")).toBe("<code>[x](javascript:alert(1))</code>");
    expect(inline("`a` [b](/c) `[d](/e)`")).toBe('<code>a</code> <a href="/c">b</a> <code>[d](/e)</code>');
  });

  it("rejects an unsupported link target outside code", () => {
    expect(() => inline("[x](javascript:alert(1))")).toThrow("Unsupported guide link");
    expect(() => inline("[x](//evil.example)")).toThrow("Unsupported guide link");
  });

  it("leaves unmatched markup as escaped text", () => {
    expect(inline("a ` b [c] (d)")).toBe("a ` b [c] (d)");
  });
});

describe("guide blocks", () => {
  it("renders paragraphs, numbered steps, and bullet lists", () => {
    expect(renderBlock("Hi `x`")).toBe("<p>Hi <code>x</code></p>");
    expect(renderBlock(["One", "Two"])).toBe("<ol><li>One</li>\n<li>Two</li></ol>");
    expect(renderBlock({ list: ["[A](/a)"] })).toBe('<ul><li><a href="/a">A</a></li></ul>');
  });

  it("renders a table with a heading for each column and row", () => {
    expect(renderBlock({ table: [["Model", "Free?"], ["`x`", "Yes & no"]] })).toBe('<div class="legal-table-scroll"><table class="legal-table"><thead><tr><th scope="col">Model</th><th scope="col">Free?</th></tr></thead><tbody><tr><th scope="row"><code>x</code></th><td>Yes &amp; no</td></tr></tbody></table></div>');
    expect(blockText({ table: [["Model"], ["x"]] })).toEqual(["Model", "x"]);
  });

  it.each([[{ table: [["Only a heading"]] }], [{ table: [["A", "B"], ["Too short"]] }], [{ table: [["A"], [1]] }]])("rejects the table %j", (value) => {
    expect(() => renderBlock(value)).toThrow("Unsupported guide table");
  });

  it.each([[{}], [{ list: [] }], [{ list: [1] }], [[]]])("rejects the block %j", (value) => {
    expect(() => renderBlock(value)).toThrow("Unsupported guide block");
  });

  it("collects the plain text of nested blocks", () => {
    expect(blockText(["Title", "Para", ["Step"], { list: ["Item"] }])).toEqual(["Title", "Para", "Step", "Item"]);
  });
});

describe("guide dates", () => {
  it.each(["2026-12-07", "2024-02-29"])("accepts the calendar date %s", (date) => {
    expect(isCalendarDate(date)).toBe(true);
  });

  it.each(["2026-02-30", "2026-13-01", "2026-1-07", "2026-12-07T00:00:00Z", 20261207, undefined])(
    "rejects %s", (date) => {
      expect(isCalendarDate(date)).toBe(false);
    });

  it("rejects an impossible publication or update date", () => {
    expect(() => checkGuideDates("guide", "2026-12-07", "2026-02-30")).toThrow("guide: 2026-02-30 is not a real YYYY-MM-DD date");
    expect(() => checkGuideDates("guide", "2026-02-31", "2026-01-01")).toThrow("2026-02-31 is not a real");
  });

  it("requires publication on or before the update", () => {
    expect(() => checkGuideDates("guide", "2026-12-06", "2026-12-07")).toThrow("published after it was updated");
    expect(() => checkGuideDates("guide", "2026-12-07", "2026-12-07")).not.toThrow();
  });
});
