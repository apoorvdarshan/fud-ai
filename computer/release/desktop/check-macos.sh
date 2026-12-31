#!/usr/bin/env bash
# Opens the finished image on a Mac, takes the app out the way a person does, and starts it.
#   check-macos.sh DMG VERSION PICTURES [signed]
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
dmg=$1 version=$2 pictures=$3 signed=${4:-}
work=$(mktemp -d)
running=
trap 'if [[ -n "$running" ]]; then kill "$running" 2>/dev/null || true; fi
  hdiutil detach -quiet "$work/image" 2>/dev/null || true; rm -rf "$work"' EXIT
export FUD_AI_HOME="$work/diary" FUD_AI_NO_UPDATE_CHECK=1 FUD_AI_NO_DISCOVERY=1
mkdir -p "$pictures"

# The whole screen, so only on GitHub's Macs and not on somebody's own.
picture() { if [[ -n "${CI:-}" ]]; then screencapture -x "$pictures/$1.png" || true; fi; }

hdiutil attach -quiet -nobrowse -noautoopen -readonly -mountpoint "$work/image" "$dmg"
[[ "$(cd "$work/image" && printf '%s\n' .[!.]* * | LC_ALL=C sort | paste -sd , -)" == ".DS_Store,.VolumeIcon.icns,Applications,Fud AI.app" ]] ||
  { echo "Unexpected files in the image:" >&2; ls -lA "$work/image" >&2; exit 1; }
[[ "$(readlink "$work/image/Applications")" == /Applications ]]
app="$work/Fud AI.app"
ditto "$work/image/Fud AI.app" "$app"
hdiutil detach -quiet "$work/image"

program="$app/Contents/MacOS/fud-ai-desktop"
codesign --verify --deep --strict --verbose=2 "$app"
archs=" $(lipo -archs "$program") "
[[ "$archs" == *" arm64 "* && "$archs" == *" x86_64 "* ]] || { echo "Not for both kinds of Mac:$archs" >&2; exit 1; }
[[ "$(plutil -extract CFBundleShortVersionString raw "$app/Contents/Info.plist")" == "$version" ]]
if [[ "$signed" == signed ]]; then
  # The rules of crates/desktop/src/renew.rs. Without them an older app doesn't install this one.
  rule='anchor apple generic and certificate 1[field.1.2.840.113635.100.6.2.6] exists and certificate leaf[field.1.2.840.113635.100.6.1.13] exists and certificate leaf[subject.OU] = "23RV7FYH36" and notarized'
  codesign --verify --deep --strict -R="identifier \"app.fud-ai.computer\" and $rule" "$app"
  codesign --verify --deep --strict -R="identifier \"app.fud-ai.computer.image\" and $rule" "$dmg"
  xcrun stapler validate "$app"
  xcrun stapler validate "$dmg"
  spctl --assess --type execute --verbose=2 "$app"
  spctl --assess --type open --context context:primary-signature --verbose=2 "$dmg"
fi

if grep -q FUD_AI_REHEARSAL "$program"; then echo "Built for trying the update" >&2; exit 1; fi

bash "$here/../smoke.sh" "$program" "$version"

code=0
"$program" --check "$work/check.txt" || code=$?
cat "$work/check.txt" || true
[[ $code == 0 ]] || { picture failed; echo "--check ended with $code" >&2; exit 1; }

"$program" &
running=$!
sleep 8
kill -0 "$running"
picture app
echo "The app works"
