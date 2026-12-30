# Connect to ChatGPT

Lets a person ask ChatGPT about their Fud AI diary, and add, change or delete food from ChatGPT on
any device. ChatGPT can't reach a phone, so while this is on, the phone keeps an encrypted copy of
part of the diary on Fud AI's server (`services/connect`, https://connect.fud-ai.app).

- Off until the person turns on **Settings → Connect to ChatGPT** and agrees to what is copied.
- No account. The phone creates a random link. A one-time code joins it to ChatGPT.
- The phone's diary stays the real one. The copy is replaced by what the phone sends.
- Turning it off deletes the copy and signs ChatGPT out.
- Free, for everyone.

## What is copied

The last 90 days up to the diary's today: logged food (name, meal, time, grams, calories, nutrients), water
logged in Fud AI, and the calorie, nutrient and water goals. Never: photos, notes, food planned for
later days, weight, body data, workouts, fasting, profile, AI keys, water that came from Apple
Health or Health Connect. The person's own Fud AI food that a reinstall brought back from there is copied.

## Encryption

The phone makes a random 32-byte key for the link and encrypts everything it sends. The server
stores only the encrypted copy. It gets the key with the one-time code, keeps it inside ChatGPT's sign-in
(encrypted so that only ChatGPT's token opens it), and uses it only while it answers a request.
While a code is open, the key is stored encrypted with a server secret and the code together.
So the stored copy can't be read on its own, but the server does see the parts it answers with.

A blob is `base64(nonce ‖ ciphertext ‖ tag)`: AES-256-GCM, a new random 12-byte nonce each time, a
16-byte tag, and the additional data `fudai-link|v1|<link>|<kind>` as UTF-8. `kind` is
`day:2026-12-30`, `state` or `op:17`. `examples.json` has one of each; every side tests against it.
Base64 is the standard alphabet with padding.

## Plain contents

Leave out a value that isn't known. Numbers are finite; amounts have at most 2 decimals.

`day`: `{"foods":[{"id","name","meal","time","grams","calories","protein_g","carbs_g","fat_g","nutrients":{}}],"water_ml":750}`

- `id` is the entry's UUID in lower case. `meal` is `breakfast`, `lunch`, `dinner`, `snack` or `other`. `time` is `HH:mm`.
- `nutrients` has the names and units of `log_meal` in `computer_link_tools.json`.
- The day is the diary's day (it follows Day Starts At). `water_ml` is left out when water tracking is off.
- A day with nothing in it is sent as `{"foods":[]}`.

`state`: `{"platform":"ios","app":"9.7.0","time_zone":"Asia/Kolkata","day_start_minutes":0,"writes":true,"goals":{"calories":2200,"protein_g":150,"carbs_g":220,"fat_g":70,"nutrients":{"fiber":30}},"water":{"goal_ml":2500}}`

- `writes` is the switch **Let ChatGPT Make Changes**. `water` is left out when water tracking is off.
- `nutrients` has only goals the person set or the app shows.

`op`, a change from ChatGPT, is the same call a computer makes: `{"name":"log_meal","arguments":{…},"at":"2026-12-30T08:15:00Z"}`.

- `name` is `log_meal`, `update_food_entry`, `delete_food_entry` or `log_water`, with the arguments of
  `computer_link_tools.json`. The server always fills in `date` and `time` for the two `log_` calls.
- `log_meal` also has `entry_ids`, one new UUID for each food, which become the entries' ids.
  `log_water` has `entry_id`. The phone skips a food or water entry whose id it already has.

## Phone API

JSON over HTTPS. `Authorization: Bearer <token>` on everything but the first call. Errors are
`{"error":"code"}`; 429 has `Retry-After`. Bodies are at most 2 MB.

| Call | Body | Answer |
|---|---|---|
| `POST /v1/links` | `{"v":1,"platform":"ios"}` | 201 `{"link":"…","token":"…"}` |
| `PUT /v1/links/<link>/sync` | `{"days":[{"day":"2026-12-30","blob":"…"}],"state":"…","applied":17}` | `{"ops":[{"seq":18,"blob":"…"}],"connected":true}` |
| `POST /v1/links/<link>/code` | `{"key":"<base64 key>"}` | `{"code":"K7MP4QXR","expires_at":"…Z"}` |
| `GET /v1/links/<link>` | | `{"connected":true,"last_used":"…Z"}` (`last_used` can be missing) |
| `DELETE /v1/links/<link>` | | 204, also when it is already gone |

- 401 `unknown_link` means the server no longer has the link. The phone then shows Connect to ChatGPT as off.
- **sync**: at most 31 days in a call; every field may be left out. The server saves the days and the state, removes
  changes up to `applied`, then answers with the changes still waiting, in order (at most 50; sync again for more).
- The phone runs changes one at a time in `seq` order and saves the number after each one, whether it
  worked or not. A change that fails (say, the food is already gone) is dropped; the phone wins.
  Then it syncs again with the changed days and the new `applied`.
- The server leaves a change in its answers to ChatGPT until the phone has applied it, so ChatGPT sees it right away.
- **code**: 8 characters from `23456789ABCDEFGHJKMNPQRSTVWXYZ`, shown as `K7MP 4QXR`. Works once, for 10
  minutes; a new one cancels the old one.

### When the phone syncs

- After the person agrees: create the link, send the state and all 90 days, then ask for a code.
- When the app comes to the front, about 5 seconds after a change to food, water or goals, and when
  it goes to the background. Android also in the background after a change and a few times a day.
- Only days whose contents changed since they were last sent.

### When the server deletes

A link nobody connected within 24 hours, one whose phone hasn't synced for 60 days, and days older than 90 days.

## On the phone

Settings → **Connect to ChatGPT**, next to Connect to Computer.

1. Off: what it does, what is copied, and that ChatGPT (OpenAI) gets what it reads. The button **Turn On** is the agreement.
2. On, not connected: the steps, the code with a Copy button and the time left, and **New Code**.
   Steps: in ChatGPT open Plugins, choose Fud AI, tap Connect, type the code. Only give the code to ChatGPT's Fud AI page.
3. Connected: "Connected", when ChatGPT last used it, **Let ChatGPT Make Changes** (on at first), the last 20 changes
   ChatGPT made (kept on this phone only), and **Turn Off and Delete the Copy**.

`fudai://connect-chatgpt` opens this page and does nothing else.

The link id, token and key go in the Keychain or Keystore, never in a backup. A restored or new
phone starts turned off. Delete All Data also turns it off and deletes the copy.
