// Text and date helpers for scripts/build-guides.mjs, kept free of file access so
// tests can import them.

export const escapeHtml = (value) => value.replace(/[&<>"']/g, (char) =>
  ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[char]);

export const checkedHref = (href) => {
  if (!/^\/(?!\/)[a-z\d/#-]*$|^https:\/\/[^/\s]+(?:\/[^\s]*)?$/i.test(href)) {
    throw new Error(`Unsupported guide link: ${href}`);
  }
  return escapeHtml(href);
};

const codeSpans = (text) => escapeHtml(text).replace(/`([^`]+)`/g, "<code>$1</code>");
// A `code` span, or a [label](href) link whose label may hold code spans. Whichever
// starts first wins, so link syntax inside a code span stays literal text.
const token = /`([^`]+)`|\[((?:`[^`]*`|[^\]`])+)\]\(([^)\s]+)\)/g;

/** Guide text may use `code` spans and [label](href) links; everything else is escaped. */
export function inline(text) {
  let html = "";
  let last = 0;
  for (const match of text.matchAll(token)) {
    const [whole, literal, label, href] = match;
    html += escapeHtml(text.slice(last, match.index));
    html += literal === undefined
      ? `<a href="${checkedHref(href)}">${codeSpans(label)}</a>`
      : `<code>${escapeHtml(literal)}</code>`;
    last = match.index + whole.length;
  }
  return html + escapeHtml(text.slice(last));
}

/** A block is a paragraph (string), numbered steps (array), a bullet list ({ list }), or a table ({ table: [head, ...rows] }). */
export function renderBlock(value) {
  if (typeof value === "string") return `<p>${inline(value)}</p>`;
  if (value?.table) return renderTable(value.table);
  const [tag, items] = Array.isArray(value) ? ["ol", value] : ["ul", value?.list];
  if (!Array.isArray(items) || !items.length || items.some((item) => typeof item !== "string")) {
    throw new Error(`Unsupported guide block: ${JSON.stringify(value)}`);
  }
  return `<${tag}>${items.map((item) => `<li>${inline(item)}</li>`).join("\n")}</${tag}>`;
}

function renderTable([head, ...rows]) {
  if (!rows.length || [head, ...rows].some((row) => row.length !== head.length || row.some((cell) => typeof cell !== "string"))) {
    throw new Error(`Unsupported guide table: ${JSON.stringify(head)}`);
  }
  const body = rows.map(([first, ...cells]) =>
    `<tr><th scope="row">${inline(first)}</th>${cells.map((cell) => `<td>${inline(cell)}</td>`).join("")}</tr>`);
  return `<div class="legal-table-scroll"><table class="legal-table"><thead><tr>${head.map((cell) =>
    `<th scope="col">${inline(cell)}</th>`).join("")}</tr></thead><tbody>${body.join("\n")}</tbody></table></div>`;
}

/** The plain strings in a block or section, for the thin-content check. */
export const blockText = (block) => typeof block === "string" ? [block]
  : (Array.isArray(block) ? block : block?.list ?? block?.table ?? []).flatMap(blockText);

/** A real YYYY-MM-DD day, the rule the sitemap applies to WebPage dateModified. */
export function isCalendarDate(value) {
  if (typeof value !== "string" || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const parsed = new Date(value);
  return Number.isFinite(+parsed) && parsed.toISOString().slice(0, 10) === value;
}

/** Both dates go into the Article data as written, so each must be a real day, in order. */
export function checkGuideDates(slug, updated, published) {
  for (const date of [updated, published]) {
    if (!isCalendarDate(date)) throw new Error(`${slug}: ${date} is not a real YYYY-MM-DD date`);
  }
  if (published > updated) throw new Error(`${slug}: published after it was updated`);
}
