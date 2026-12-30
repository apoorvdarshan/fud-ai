/** The sign-in page as HTML: no JavaScript, and everything that comes from outside is escaped. */
import type { ConsentDescription } from "@cloudflare/workers-oauth-provider";
import { TEXTS, type Texts } from "./texts";
import { WRITE } from "./tools";

export type Trouble = "wrong" | "empty" | "slow" | "late" | "wrongLogin" | "trouble";

export function escape(text: string): string { return text.replace(/[&<>"']/g, (letter) => `&#${letter.charCodeAt(0)};`); }

/** Fills {app}, {host} and {path} in. Each one is escaped and keeps its own writing direction. */
function fill(text: string, values: Record<string, string>): string {
  return escape(text).replace(/\{(\w+)\}/g, (_, key: string) => `<bdi>${escape(values[key] ?? "")}</bdi>`);
}

function shell(language: string, title: string, main: string): string {
  return `<!doctype html>
<html lang="${language}" dir="${language === "ar" ? "rtl" : "ltr"}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<meta name="color-scheme" content="dark">
<meta name="theme-color" content="#000000">
<title>${title}</title>
<link rel="icon" href="/icon-180.png">
<link rel="stylesheet" href="/page.css">
</head>
<body>
<header><img src="/icon-180.png" width="36" height="36" alt="">Fud AI</header>
<main>
${main}
</main>
</body>
</html>
`;
}

export interface ConsentPage {
  language: string;
  details: ConsentDescription;
  scope: readonly string[];
  handle: string;
  /** The page's own address with the client's request in it, so a wrong code can show the page again. */
  action: string;
  hasDemo: boolean;
  trouble?: Trouble;
  /** What was typed, to correct it. Never the password. */
  typed?: { code?: string; user?: string };
}

export function consentPage(page: ConsentPage): string {
  const { language, details, trouble } = page;
  const texts = TEXTS[language]!;
  // A client can call itself anything, at any length.
  const app = details.clientName.replace(/\s+/g, " ").trim().slice(0, 60);
  const values = { app, host: details.redirectHost, path: texts.path };
  const isReviewer = trouble === "wrongLogin" || (page.typed?.user !== undefined && trouble !== undefined);
  const alert = (id: string) => trouble ? `<p class="problem" id="${id}" role="alert">${escape(texts[trouble])}</p>` : "";
  const plain = (text: string) => escape(text.replace("{app}", app));
  const hidden = `<input type="hidden" name="handle" value="${escape(page.handle)}">`;
  const invalid = trouble === "wrong" || trouble === "empty" ? ' aria-invalid="true"' : "";
  return shell(language, plain(texts.title), `<h1>${fill(texts.title.replace("Fud AI", "Fud\u00a0AI"), values)}</h1>
<section>
<h2>${fill(texts.can, values)}</h2>
<ul><li>${escape(texts.read)}</li>${page.scope.includes(WRITE) ? `<li>${escape(texts.write)}</li>` : ""}</ul>
<p>${fill(texts.goesTo, values)}</p>
${details.redirectIsLoopback ? `<p class="care">${escape(texts.local)}</p>` : ""}${details.clientDomain ? "" : `<p class="care">${escape(texts.unverified)}</p>`}
</section>
<form method="post" action="${escape(page.action)}" novalidate>
${hidden}
<label for="code">${escape(texts.code)}</label>
<input id="code" name="code" type="text" dir="ltr" value="${escape(page.typed?.code ?? "")}" placeholder="XXXX XXXX" maxlength="20" autocomplete="one-time-code" autocapitalize="characters" autocorrect="off" spellcheck="false" enterkeyhint="go" aria-describedby="${trouble && !isReviewer ? "problem " : ""}help"${invalid}>
${isReviewer ? "" : alert("problem")}
<p id="help">${fill(texts.help, values)}</p>
<a class="button" href="fudai://connect-chatgpt">${escape(texts.open)}</a>
<p class="care">${fill(texts.yourself, values)}</p>
<div class="choice">
<button name="choice" value="allow">${escape(texts.allow)}</button>
<button class="quiet" name="choice" value="cancel">${escape(texts.cancel)}</button>
</div>
</form>
<footer>
<a href="https://www.fud-ai.app/privacy#connect-chatgpt">${escape(texts.privacy)}</a>
${page.hasDemo ? `<details${isReviewer ? " open" : ""}>
<summary>${escape(texts.reviewer)}</summary>
<form method="post" action="${escape(page.action)}" novalidate>
${hidden}
<label for="user">${escape(texts.user)}</label>
<input id="user" name="user" type="text" dir="ltr" value="${escape(page.typed?.user ?? "")}" maxlength="100" autocomplete="username" autocapitalize="none" autocorrect="off" spellcheck="false">
<label for="password">${escape(texts.password)}</label>
<input id="password" name="password" type="password" dir="ltr" maxlength="200" autocomplete="current-password">
${isReviewer ? alert("login-problem") : ""}
<button name="choice" value="reviewer">${escape(texts.signIn)}</button>
</form>
</details>` : ""}
</footer>`);
}

export function brokenPage(language: string, busy = false): string {
  const texts: Texts = TEXTS[language]!;
  return shell(language, escape(texts.brokenTitle), `<h1>${escape(texts.brokenTitle)}</h1>\n<p>${escape(busy ? texts.trouble : texts.broken)}</p>`);
}
