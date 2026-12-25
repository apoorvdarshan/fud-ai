// Markdown to plain elements. Text only ever becomes text nodes, so nothing an AI writes
// can become HTML, and only http(s) and mailto links are clickable.
import { html } from "/lib.js";

const BULLET = /^\s*[-*+•]\s+(.*)$/;
const NUMBER = /^\s*(\d{1,3})[.)]\s+(.*)$/;
const HEADING = /^\s*(#{1,6})\s+(.*?)\s*#*\s*$/;
const FENCE = /^\s*(`{3,}|~{3,})/;
const RULE = /^\s*([-*_])(\s*\1){2,}\s*$/;
const TABLE_LINE = /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/;

const cells = (line) => line.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map((cell) => cell.trim());

export function parse(source) {
  const lines = String(source ?? "").replace(/\r\n?/g, "\n").split("\n");
  const blocks = [];
  let index = 0;
  const startsBlock = (line) =>
    !line.trim() || FENCE.test(line) || HEADING.test(line) || BULLET.test(line) || NUMBER.test(line) || RULE.test(line) || /^\s*>/.test(line);

  while (index < lines.length) {
    const line = lines[index];
    if (!line.trim()) { index += 1; continue; }

    const fence = line.match(FENCE);
    if (fence) {
      const code = [];
      index += 1;
      while (index < lines.length && !lines[index].trim().startsWith(fence[1])) code.push(lines[index++]);
      index += 1;
      blocks.push({ kind: "code", text: code.join("\n") });
      continue;
    }
    const heading = line.match(HEADING);
    if (heading) { blocks.push({ kind: "heading", level: heading[1].length, text: heading[2] }); index += 1; continue; }
    if (RULE.test(line)) { blocks.push({ kind: "rule" }); index += 1; continue; }

    if (line.includes("|") && TABLE_LINE.test(lines[index + 1] ?? "") && lines[index + 1].includes("-")) {
      const head = cells(line);
      const rows = [];
      index += 2;
      while (index < lines.length && lines[index].includes("|") && lines[index].trim()) rows.push(cells(lines[index++]));
      blocks.push({ kind: "table", head, rows });
      continue;
    }
    if (BULLET.test(line) || NUMBER.test(line)) {
      const ordered = !BULLET.test(line);
      const pattern = ordered ? NUMBER : BULLET;
      const start = ordered ? Number(line.match(NUMBER)[1]) : null;
      const items = [];
      while (index < lines.length) {
        const match = lines[index].match(pattern);
        if (match) { items.push(match[ordered ? 2 : 1]); index += 1; continue; }
        // An indented line carries on the item above it.
        if (items.length && /^\s{2,}\S/.test(lines[index]) && !startsBlock(lines[index])) {
          items[items.length - 1] += ` ${lines[index].trim()}`;
          index += 1;
          continue;
        }
        break;
      }
      blocks.push({ kind: "list", ordered, start, items });
      continue;
    }
    if (/^\s*>/.test(line)) {
      const quote = [];
      while (index < lines.length && /^\s*>/.test(lines[index])) quote.push(lines[index++].replace(/^\s*>\s?/, ""));
      blocks.push({ kind: "quote", text: quote.join(" ") });
      continue;
    }
    const paragraph = [line.trim()];
    index += 1;
    while (index < lines.length && !startsBlock(lines[index])) paragraph.push(lines[index++].trim());
    blocks.push({ kind: "paragraph", text: paragraph.join("\n") });
  }
  return blocks;
}

const INLINE = /(`+)([\s\S]+?)\1|\*\*([\s\S]+?)\*\*|__([\s\S]+?)__|\*([^\s*](?:[^*]*[^\s*])?)\*|(?<![\w])_([^\s_](?:[^_]*[^\s_])?)_(?![\w])|~~([\s\S]+?)~~|\[([^\]\n]+)\]\(([^)\s]+)\)/;

function safeLink(address) {
  try {
    const url = new URL(address);
    return ["http:", "https:", "mailto:"].includes(url.protocol) ? url.href : null;
  } catch {
    return null;
  }
}

export function inline(text, depth = 0) {
  const parts = [];
  let rest = text;
  while (rest) {
    const match = depth < 4 ? rest.match(INLINE) : null;
    if (!match) { parts.push(rest); break; }
    if (match.index) parts.push(rest.slice(0, match.index));
    const [whole, , code, bold, boldToo, italic, italicToo, struck, label, address] = match;
    if (code !== undefined) parts.push(html`<code>${code}</code>`);
    else if (bold ?? boldToo) parts.push(html`<strong>${inline(bold ?? boldToo, depth + 1)}</strong>`);
    else if (italic ?? italicToo) parts.push(html`<em>${inline(italic ?? italicToo, depth + 1)}</em>`);
    else if (struck) parts.push(html`<s>${inline(struck, depth + 1)}</s>`);
    else {
      const href = safeLink(address);
      parts.push(href ? html`<a href=${href} target="_blank" rel="noopener noreferrer">${label}</a>` : label);
    }
    rest = rest.slice(match.index + whole.length);
  }
  return parts;
}

export function Markdown({ text }) {
  return html`<div class="coach-markdown">${parse(text).map((block, key) => {
    switch (block.kind) {
      case "heading": return html`<h4 key=${key} class=${block.level <= 2 ? "large" : ""}>${inline(block.text)}</h4>`;
      case "code": return html`<pre key=${key} tabindex="0"><code>${block.text}</code></pre>`;
      case "rule": return html`<hr key=${key} />`;
      case "quote": return html`<blockquote key=${key}>${inline(block.text)}</blockquote>`;
      case "list": {
        const items = block.items.map((item, at) => html`<li key=${at}>${inline(item)}</li>`);
        return block.ordered ? html`<ol key=${key} start=${block.start}>${items}</ol>` : html`<ul key=${key}>${items}</ul>`;
      }
      case "table": return html`<div key=${key} class="coach-table" tabindex="0"><table>
        <thead><tr>${block.head.map((cell) => html`<th>${inline(cell)}</th>`)}</tr></thead>
        <tbody>${block.rows.map((row) => html`<tr>${block.head.map((_, at) => html`<td>${inline(row[at] ?? "")}</td>`)}</tr>`)}</tbody>
      </table></div>`;
      default: return html`<p key=${key}>${inline(block.text)}</p>`;
    }
  })}</div>`;
}
