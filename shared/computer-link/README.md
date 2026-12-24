# Connect to Computer

Lets the AI on a person's own computer (Claude Code, Codex, Claude Desktop, or any app that
runs local MCP servers) use the Fud AI app on their phone. The computer talks straight to the
phone over the local network, or over the person's own Tailscale network. Nothing passes through a
Fud AI server.

- Off until the person turns on **Settings → Connect to Computer**.
- The phone answers only while Fud AI is open on screen. On Android, **Work in the Background** changes
  that. It is off at first.
- A computer has to be approved once on the phone.
- Deletes, settings and profile changes ask on the phone first, unless the person turned that off.

| Part | Where |
|---|---|
| What a computer can do | `ios/calorietracker/Resources/SharedAI/computer_link_tools.json`, bundled by both apps. `plugins/fud-ai/server/tools.json` is a copy; `scripts/check_computer_link_tools.py` fails when it drifts |
| Computer program (MCP server) | `plugins/fud-ai/server` |
| iPhone | `ios/calorietracker/ComputerLink` |
| Android | `android/.../services/computerlink` |
| Worked example of the messages | `examples.json`, checked by all three |

## Finding the phone

The phone listens on TCP port 47820, or any free port when that one is taken, and announces
`_fudai._tcp` over Bonjour. The computer tries the last address that worked, then looks for the
announcement. A person can also type the address shown on the phone.

### Tailscale

**Also Use Tailscale** on the same page is off at first. While it is off, the phone closes
connections that arrive from a Tailscale address (100.64.0.0/10 or fd7a:115c:a1e0::/48). While it
is on:

- `hello` tells the computer the phone's Tailscale address, and the computer keeps it. It tries the
  last address that worked, then this one, then looks around.
- When looking around, the computer also asks the Tailscale app on it (`tailscale status --json`)
  which iPhones and Android phones are online, and tries port 47820 on each. So the first approval
  works without typing an address too.

The phone always turns away connections to its address on the mobile network. Approval, codes and
encryption are the same as on Wi-Fi.

### Work in the Background (Android)

A `connectedDevice` foreground service with a permanent notification keeps the app running and
listening. It starts again after the phone restarts. Everything works the same, except:

- A new computer can still be approved only on the open Connect to Computer page.
- A question shows a notification, which opens the app. Only a tap in the app answers it.
- `open_screen`, `set_diary_date` and `open_food_entry` answer `unsupported` while the app isn't on
  screen.

iOS has nothing like it.

### Save for Later

Off at first, on the same page, and kept by the computer. `hello` tells it with `later`. While it is
on and the phone can't be reached, the computer keeps `log_…` calls as files in its own folder, with
the day and time they were made. It looks for the phone every 5 seconds while the AI app runs, and
sends them in order before anything else. Reads, corrections, deletes and settings never wait.

Every `log_…` call has a `key`. The phone remembers the last 300 it saved and answers
`already_saved` to one of them, so nothing is logged twice when an answer got lost.

## Messages

Every message is a 4-byte big-endian length and that many bytes. The first messages are plain
JSON of at most 4 KB. Everything after them is encrypted, at most 1 MB.

`key` is a new P-256 public key for this connection (65 bytes, uncompressed). All bytes are
base64 in JSON. `‖` joins bytes.

### Approving a computer

Only while the Connect to Computer page is open on the phone. One request at a time.

1. Computer: `{"v":1,"mode":"pair","key":…,"name":"MacBook"}`
2. Phone: `{"v":1,"key":…,"commit":SHA256("fudai commit" ‖ phoneKey ‖ computerKey ‖ phoneNonce)}`
3. Computer: `{"nonce":…}` (32 bytes)
4. Phone: `{"nonce":…}` (32 bytes). The computer checks it against `commit`.

Both sides show the same six digits: the first four bytes of
`SHA256("fudai code" ‖ computerKey ‖ phoneKey ‖ computerNonce ‖ phoneNonce)` as a big-endian
number, modulo 1,000,000. Someone in between can't make both sides match, because the phone
commits to its nonce before it sees the computer's.

The phone asks "Allow MacBook to control Fud AI?" with the code. Its answer is encrypted:
`{"paired":{"id":…,"secret":…32 bytes…,"phone":"iPhone"}}` or `{"error":"declined"}`.
Then the connection closes. Both sides keep `id` and `secret`: the phone in the Keychain or
Keystore, the computer in a file only its user can read.

### Using the app

1. Computer: `{"v":1,"mode":"session","id":…,"key":…,"nonce":…}`
2. Phone: `{"v":1,"key":…,"nonce":…}`

A refused first message gets `{"error":…}`: `version`, `not_pairing`, `busy`, or
`unknown_computer` when the phone removed that computer.

### Encryption

`HKDF-SHA256(input, salt = SHA256(all plain messages so far), info, 64 bytes)`. The first 32
bytes encrypt computer → phone, the last 32 phone → computer.

| | input | info |
|---|---|---|
| Approving | ECDH result | `fudai pair` |
| Using | ECDH result ‖ secret | `fudai session` |

Each message is AES-256-GCM, ciphertext then 16-byte tag. The nonce is four zero bytes and an
8-byte big-endian counter that starts at 0 in each direction. A message that doesn't open
closes the connection. Knowing the secret is what proves who each side is, and the new keys
mean a leaked secret can't open older recordings.

### Requests

`{"id":1,"method":"hello"}` → `{"id":1,"result":{"app":"9.3.0","platform":"ios","phone":"iPhone","tools":[…]}}`.
`tailscale` (`"100.100.1.2:47820"`) is there only while Also Use Tailscale and Tailscale are on.
`later` is whether Save for Later is on. `tools` are MCP tools (`name`, `description`, `inputSchema`, `annotations`).

`{"id":2,"method":"call","params":{"name":"log_water","arguments":{…}}}` → `{"id":2,"result":{…}}`.
Results follow the voice assistant's convention: `{"ok":true,…}` or
`{"ok":false,"error":code,"message":text}`. `params.key` is explained under Save for Later. `declined` means the person said no on the phone,
`timeout` that they didn't answer within 45 seconds.

`{"id":3,"method":"ping"}` → `{"id":3,"result":{}}`.

The phone runs one call at a time.
