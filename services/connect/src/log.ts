/**
 * The only log lines this Worker writes. A line has fixed words and numbers: which kind of request,
 * how it went, how long it took. Never a URL, header, body, link, code, token, key, name, address or
 * the text of an error, because any of those can carry something private.
 */
export type LogLine = { event: string; route?: string; method?: string; status?: number; ms?: number; tool?: string; outcome?: string; reason?: string };

// The OAuth library warns by itself, with the addresses of clients and the ids of sign-ins.
console.warn = console.info = console.debug = () => {};

export function log(line: LogLine): void { console.log(JSON.stringify(line)); }

/** An unexpected error, by its kind only. */
export function logFailure(route: string, error: unknown): void {
  console.error(JSON.stringify({ event: "failure", route, reason: error instanceof Error ? error.name.slice(0, 40) : "unknown" }));
}
