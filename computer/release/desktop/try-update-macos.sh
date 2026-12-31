#!/usr/bin/env bash
# Tries the app's own update on this Mac: an older copy built here, in a folder of its own, puts a
# released version in its place, and then all the ways in which it must not.
#   try-update-macos.sh FOLDER
# FOLDER has a release's Fud-AI.dmg and SHA256SUMS. Its version has to be the newest one, newer than
# 2.3.0. The windows open behind the others and are closed again. The diary is a made-up one.
set -euo pipefail
umask 022

here=$(cd "$(dirname "$0")" && pwd)
released=$(cd "$1" && pwd)
computer="$here/../.."
work=$(cd "$(mktemp -d)" && pwd -P)
running=''
server=''
stop() { if [[ -n "$1" ]]; then kill "$1" 2> /dev/null || true; wait "$1" 2> /dev/null || true; fi; }
# What macOS keeps for the app by its name, unless this Mac had it before.
traces=()
for trace in Caches/app.fud-ai.computer Preferences/app.fud-ai.computer.plist WebKit/app.fud-ai.computer; do
  [[ -e "$HOME/Library/$trace" ]] || traces+=("$HOME/Library/$trace")
done
trap 'stop "$running"; stop "$server"; chmod -R u+w "$work"; rm -rf "$work" ${traces[@]+"${traces[@]}"}' EXIT
fail() { echo "FAILED: $*" >&2; cat "$work/says" >&2 || true; exit 1; }

cargo build --quiet --locked --manifest-path "$computer/Cargo.toml" --package fud-ai
cargo build --quiet --locked --manifest-path "$computer/Cargo.toml" --package fud-desktop --features rehearsal
programs="${CARGO_TARGET_DIR:-$computer/target}/debug"
FUD_AI_RELEASED_IMAGE="$released/Fud-AI.dmg" cargo test --quiet --locked --manifest-path "$computer/Cargo.toml" \
  --package fud-desktop -- --ignored a_released_app_passes_and_a_changed_one_does_not

old="$work/old/Fud AI.app"
mkdir -p "$old/Contents/MacOS" "$old/Contents/Resources"
cp "$programs/fud-ai-desktop" "$old/Contents/MacOS/"
sed 's/@VERSION@/2.3.0/g' "$computer/crates/desktop/macos/Info.plist" > "$old/Contents/Info.plist"
cp "$computer/crates/desktop/icons/app.icns" "$old/Contents/Resources/"
codesign --force --sign - "$old" 2> /dev/null

# What the server gives: the release, one with another checksum, and one whose app was changed.
mkdir -p "$work/serve/good" "$work/serve/sum" "$work/serve/changed" "$work/image" "$work/open"
cp "$released/Fud-AI.dmg" "$released/SHA256SUMS" "$work/serve/good/"
cp "$released/Fud-AI.dmg" "$work/serve/sum/"
echo "$(printf '0%.0s' {1..64})  Fud-AI.dmg" > "$work/serve/sum/SHA256SUMS"
hdiutil attach -quiet -nobrowse -noautoopen -readonly -mountpoint "$work/open" "$released/Fud-AI.dmg"
ditto "$work/open/Fud AI.app" "$work/image/Fud AI.app"
hdiutil detach -quiet "$work/open"
version=$(plutil -extract CFBundleShortVersionString raw "$work/image/Fud AI.app/Contents/Info.plist")
printf more >> "$work/image/Fud AI.app/Contents/MacOS/fud-ai-desktop"
hdiutil create -quiet -volname "Fud AI" -srcfolder "$work/image" -format UDZO "$work/serve/changed/Fud-AI.dmg"
(cd "$work/serve/changed" && shasum -a 256 Fud-AI.dmg > SHA256SUMS)

# Under /slow/ the image comes in small pieces, and under /cut/ it ends in the middle.
cat > "$work/server.py" <<'PY'
import http.server, pathlib, sys, time
root = pathlib.Path(sys.argv[1])
class Answer(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        _, kind, name = self.path.split("/")
        file = root / ("good" if kind in ("slow", "cut") else kind) / name
        if not file.exists(): return self.send_error(404)
        data = file.read_bytes()
        self.send_response(200)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        if name == "Fud-AI.dmg" and kind == "cut":
            data = data[:len(data) // 2]
        slow = name == "Fud-AI.dmg" and kind == "slow"
        try:
            for at in range(0, len(data), 200_000):
                self.wfile.write(data[at:at + 200_000])
                if slow: time.sleep(0.5)
        except OSError:
            pass
    def log_message(self, *_): pass
server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), Answer)
print(server.server_port, flush=True)
server.serve_forever()
PY
python3 -I "$work/server.py" "$work/serve" > "$work/port" &
server=$!
until [[ -s "$work/port" ]]; do sleep 0.1; done

# A made-up diary to start from.
export FUD_AI_NO_DISCOVERY=1
FUD_AI_HOME="$work/fud-ai-demo-first" "$programs/fud-ai" demo-here web --no-open --port 0 > "$work/says" 2>&1 &
running=$!
until grep -q "http://" "$work/says"; do kill -0 "$running" || fail "no made-up diary"; sleep 0.2; done
stop "$running"
running=

# The page's own buttons are pressed, and what it shows is written down.
script='const seen = new Set(); setInterval(() => {
  const note = document.querySelector(".side .update"), button = note?.querySelector(".btn");
  if (!button) { if (note && !seen.has("step")) { seen.add("step"); say(note.innerText); } return; }
  const word = button.innerText.trim(), percent = parseInt(note.querySelector("[aria-hidden]:not(svg)")?.textContent) || 0;
  if (!seen.has(word)) { seen.add(word); say(word); if (word === "Update and Restart") button.click(); }
  if (WHEN && word === "Cancel" && percent > 3 && !seen.has("late")) { seen.add("late"); say("at " + percent + "%"); if (WHEN === "cancel") button.click(); }
}, 50); function say(rehearsal) { window.ipc.postMessage(JSON.stringify({ rehearsal: rehearsal.replace(/\s+/g, " ") })); }'

# Starts a fresh old copy: start KIND [WHEN]
start() {
  rm -rf "$work/apps" "$work/temporary" "$work/diary"
  mkdir -p "$work/apps" "$work/temporary"
  app="$work/apps/Fud AI.app"
  ditto "$old" "$app"
  [[ "$1" != locked ]] || chmod 555 "$work/apps"
  export FUD_AI_HOME="$work/diary"
  cp -R "$work/fud-ai-demo-first" "$FUD_AI_HOME"
  printf '{"checkedAt":%s,"version":"%s"}' "$(date +%s)" "$version" > "$FUD_AI_HOME/update.json"
  diary=$(cd "$FUD_AI_HOME" && ls)
  FUD_AI_REHEARSAL_SCRIPT="${script//WHEN/\"${2:-}\"}" FUD_AI_REHEARSAL_RELEASE="http://127.0.0.1:$(cat "$work/port")/$1" \
    TMPDIR="$work/temporary" "$app/Contents/MacOS/fud-ai-desktop" > "$work/says" 2>&1 &
  running=$!
}
# Waits until it says something.
hear() {
  local try
  for ((try = 0; try < 600; try++)); do
    if grep -q "$1" "$work/says"; then return; fi
    sleep 0.1
  done
  fail "never said: $1"
}
clean() {
  [[ -z "$(ls -A "$work/temporary")" ]] || fail "left in the temporary folder: $(ls -A "$work/temporary")"
  [[ "$(ls -A "$work/apps")" == "Fud AI.app" ]] || fail "left next to the app: $(ls -A "$work/apps")"
  if [[ "$(hdiutil info)" == *"$work"* ]]; then fail "an image is still open"; fi
}
is_version() {
  [[ "$(plutil -extract CFBundleShortVersionString raw "$app/Contents/Info.plist")" == "$1" ]] || fail "not version $1"
}
# Still the old one, and still open.
unchanged() {
  sleep 1
  kill -0 "$running" 2> /dev/null || fail "it ended"
  is_version 2.3.0
  codesign --verify --strict "$app"
  clean
  stop "$running"
  running=
  echo "ok: $1"
}

start sum; hear "Update: wrong checksum"; unchanged "another checksum"
start changed; hear "Update: codesign"; unchanged "a changed app"
start cut; hear "Update: .*"; unchanged "a download that ends in the middle"
start nothing; hear "Update: .*"; unchanged "no release there"
start slow cancel; hear "^at "; sleep 1; unchanged "cancelled"
start locked; hear "^Download$"; chmod 755 "$work/apps"
if grep -q "Update and Restart" "$work/says"; then fail "offered without permission"; fi
unchanged "a folder that can't be changed"

start slow quit
hear "^at "
osascript -l JavaScript -e "ObjC.import('AppKit'); \$.NSRunningApplication.runningApplicationWithProcessIdentifier($running).terminate" > /dev/null
wait "$running" || true
running=
is_version 2.3.0
clean
echo "ok: quit while downloading"

start good
hear "Checking it"
wait "$running" || fail "it ended with $?"
running=
new=
for ((try = 0; try < 100; try++)); do
  new=$(pgrep -f "^$app/Contents/MacOS/fud-ai-desktop" || true)
  if [[ -n "$new" ]]; then break; fi
  sleep 0.1
done
[[ -n "$new" ]] || fail "the new one didn't open"
running=$new
sleep 5
kill -0 "$new" || fail "the new one ended"
is_version "$version"
spctl --assess --type execute "$app"
clean
[[ "$(lsof -a -p "$new" -Fn)" == *"$FUD_AI_HOME/diary.sqlite3"* ]] || fail "it has another diary open"
for file in $diary; do [[ -e "$FUD_AI_HOME/$file" ]] || fail "$file is gone"; done
kill "$new"
while kill -0 "$new" 2> /dev/null; do sleep 0.1; done
running=
# The system's own programs for its page still write for a moment.
sleep 3
echo "ok: 2.3.0 is $version now, and opened again with the same diary"
