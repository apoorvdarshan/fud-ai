# COROS

Settings → COROS brings in workouts from a COROS watch account (#878). Both apps follow this and test against the files here. Everything goes straight between the phone and COROS; our site only shows the page that hands the sign-in back to the app.

COROS's own pages: [Build on COROS MCP](https://support.coros.com/hc/en-us/articles/53181619102996-Build-on-COROS-MCP), [developer guide](https://github.com/coroslab/COROS-MCP/blob/main/docs/en/developers.md), [tools](https://github.com/coroslab/COROS-MCP/blob/main/docs/en/tools.md). Any app may connect without applying. COROS doesn't recommend this as a general data feed and may change the replies at any time, so ask rarely, for little, and never break when a reply looks different.

## Region

An account lives in one of three places. The person picks theirs; the phone's own region is preselected (EU, EEA, UK and Switzerland: `eu`; mainland China: `cn`; anything else: `us`).

| `region` | Host |
|---|---|
| `us` | `https://mcpus.coros.com` |
| `eu` | `https://mcpeu.coros.com` |
| `cn` | `https://mcpcn.coros.com` |

Only these three hosts, never an address from a reply, and no redirects are followed.

## Sign-in

The same way as Sign In with Hugging Face (`docs/ai-sign-in.md`), with the system's browser, PKCE and a random `state`:

1. `POST <host>/connect/register` with JSON `client_name` "Fud AI", `redirect_uris` `["https://www.fud-ai.app/ai-sign-in/coros"]`, `grant_types` `["authorization_code","refresh_token"]`, `response_types` `["code"]`, `scope` `openid offline_access mcp.tools`, `token_endpoint_auth_method` `none`. Keep `client_id` with the session. Asking again gives the same one.
2. Open `<host>/oauth2/authorize` with `response_type=code`, `client_id`, `redirect_uri`, `scope`, `state`, `code_challenge`, `code_challenge_method=S256`, `resource=<host>/mcp`.
3. The page comes back as `fudai://ai-sign-in/coros?code=…&state=…`. A different `state` is refused.
4. `POST <host>/oauth2/token` (form): `grant_type=authorization_code`, `client_id`, `code`, `redirect_uri`, `code_verifier`, `resource`.

An access token lasts 30 days, a refresh token 180. Refresh (`grant_type=refresh_token`, `client_id`, `refresh_token`) shortly before it ends or once after a refusal, one at a time, and save both new tokens together before using them. Only `invalid_grant` means the sign-in is over; anything else is tried again later.

Region, `client_id` and tokens are stored like the Hugging Face session: Keychain / encrypted storage, never in backups, logs, exports, the computer link or the ChatGPT copy.

## Asking for workouts

`POST <host>/mcp` with `Authorization: Bearer`, `Accept: application/json, text/event-stream`, `MCP-Protocol-Version: 2025-06-18` and

```json
{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"querySportRecords","arguments":{"startDate":"20261225","endDate":"20261231","limit":200}}}
```

No `initialize` is needed. **`querySportRecords` is the only tool the app may call**: the permission COROS gives also covers tools that write, so the client must be unable to name another one.

- First time: the last 90 days, in windows of 30 days. If a window returns 200 workouts, split it in two and ask again.
- Later: from 3 days before the last successful sync (a watch can upload late), at most 90 days back, through tomorrow (the account's time zone can be ahead).
- When: right after connecting, when the app opens or comes back to the front if the last try was at least 1 hour ago, and on Sync Now (at most once every 30 seconds). No background job.
- A 429 or a "limit"/"quota" text: no automatic try for an hour.

## Reading the reply

The body is JSON, or an event stream whose last `data:` line is that JSON. Join the `text` parts of `result.content`; a text that is itself a JSON string is decoded once more. The text is data only: some errors are written as instructions to an AI and are never shown or passed on.

`examples.json` has replies and what both apps must read from them. Rules:

- A record starts with `N. Name — yyyy-MM-dd`. It needs `LabelId`, `SportType` and a `Duration` above 0; without them that record is skipped, not the rest. The id is kept as text (18 digits).
- Start and end: `startTimestamp` / `endTimestamp` in seconds. No end, or an end before the start: start + duration. No start: 12:00 on the record's date, marked as an unknown time so no clock time is shown.
- `Distance` in km or m, valid as in `shared/cardio`. `Calories` above 0. Missing is left out, never guessed.
- A record that says it is in progress is skipped until it is done.
- "No … records (activities, workouts) found" and `(0 records)`: there are none. `null`, "No data found" and "not available yet" are empty too, but could mean COROS isn't ready, so they count as not complete and never delete anything.
- `isError`, a JSON-RPC `error`, or an error text: the sync failed. A text about expired or missing credentials counts as a refusal of the token.
- Text that is neither records nor empty: the sync failed with the "didn't answer as expected" message. Nothing saved is touched.

A successful window replaces what was saved for the same dates only if it is complete: every record in it could be read, so a workout deleted in COROS goes away; otherwise it only adds and updates.

## Sports

`sports.json` maps COROS's codes to the app's own workout types. An unknown code is a generic workout.

## Showing them

COROS workouts are kept apart from the Apple Health / Health Connect ones (their sync deletes what Health no longer has) and join them wherever imported workouts are shown or counted: diary day, Progress, distance charts, Weekly Challenge, Coach and Health age inputs. They work without Apple Health / Health Connect. The source reads "COROS". Like other imported workouts they never change the goal, and are never written to Apple Health / Health Connect.

One workout is one row. When a COROS workout and a Health one are the same by the existing rule (80% of the longer one's time in common), the Health row stays and takes the distance and calories it is missing from COROS. With an unknown time, "the same" means the same day, the same kind of activity and a length within 10%.

Backups treat them like the other imported workouts. Delete All Data removes the workouts and signs out.

## Settings

A **COROS** row beside Apple Health / Health Connect. Texts and translations are in `strings.json`; use them word for word.

- Not connected: intro, region, Connect COROS. Connecting first shows what will be saved (COROS asks for this) and continues only on Continue.
- Connected: status, last sync, Sync Now, Disconnect. A sign-in that ended shows the message and Sign In Again; its workouts stay.
- Disconnect asks whether to keep or remove the workouts, stops syncing, asks COROS to end the refresh token (`POST <host>/oauth2/revoke`, best effort) and deletes the tokens.

The feature is free and has no switch for buying anything.

Reply formats were learned from COROS's public docs and other open-source apps' published samples. Nobody on the team has a COROS account, so a real one still has to confirm them.
