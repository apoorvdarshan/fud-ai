#!/usr/bin/env bash
# Signs everything for macOS and has Apple check it, so a download from the browser opens without a
# warning: the two command-line programs, whose archives are replaced, the app and its image.
#   sign-macos.sh ARCHIVES APP DMG
# Reads CERTIFICATE_P12 (base64), CERTIFICATE_PASSWORD, NOTARY_KEY, NOTARY_KEY_ID, NOTARY_ISSUER.
# Without CERTIFICATE_P12 it uses the certificate in this Mac's own keychain.
set -euo pipefail
umask 077

here=$(cd "$(dirname "$0")" && pwd)
archives=$1 app=$2 dmg=$3
needed=(NOTARY_KEY NOTARY_KEY_ID NOTARY_ISSUER)
if [[ -n "${CERTIFICATE_P12:-}" || -n "${CI:-}" ]]; then needed+=(CERTIFICATE_P12 CERTIFICATE_PASSWORD); fi
for name in "${needed[@]}"; do
  [[ -n "${!name:-}" ]] || { echo "::error::$name is missing" >&2; exit 1; }
done

work=$(mktemp -d)
keychain="$work/sign.keychain-db"
trap 'security delete-keychain "$keychain" 2>/dev/null || true; rm -rf "$work"' EXIT

if [[ "$NOTARY_KEY" == *BEGIN* ]]; then printf '%s\n' "$NOTARY_KEY"; else base64 -D <<< "$NOTARY_KEY"; fi > "$work/notary.p8"
where=()
if [[ -n "${CERTIFICATE_P12:-}" ]]; then
  base64 -D <<< "$CERTIFICATE_P12" > "$work/certificate.p12"
  password=$(openssl rand -hex 24)
  security create-keychain -p "$password" "$keychain"
  security unlock-keychain -p "$password" "$keychain"
  security import "$work/certificate.p12" -k "$keychain" -P "$CERTIFICATE_PASSWORD" -T /usr/bin/codesign
  security set-key-partition-list -S apple-tool:,apple: -s -k "$password" "$keychain" > /dev/null
  # codesign only finds the certificate's issuer in the keychains on this list.
  security list-keychains -d user -s "$keychain" login.keychain-db
  where=("$keychain")
fi
identity=$(security find-identity -v -p codesigning ${where[@]+"${where[@]}"} | awk '/Developer ID Application/ { print $2; exit }')
[[ -n "$identity" ]] || { echo "::error::No valid Developer ID certificate. Has it expired?" >&2; exit 1; }

sign() { codesign --force --sign "$identity" --timestamp "$@"; }

# Sends a zip or an image to Apple and waits for the answer.
check() {
  local answer notary=(--key "$work/notary.p8" --key-id "$NOTARY_KEY_ID" --issuer "$NOTARY_ISSUER")
  answer=$(xcrun notarytool submit "$1" "${notary[@]}" --wait --timeout 40m --output-format json)
  if [[ "$(jq -r .status <<< "$answer")" != Accepted ]]; then
    echo "::error::Apple didn't accept $(basename "$1")" >&2
    xcrun notarytool log "$(jq -r .id <<< "$answer")" "${notary[@]}" >&2 || true
    exit 1
  fi
}

# Puts Apple's answer into the file, so it also opens without internet. It can take a moment until
# Apple hands it out.
staple() {
  local try
  for try in 1 2 3 4 5; do
    if xcrun stapler staple "$1"; then return; fi
    sleep $((try * 10))
  done
  echo "::error::Apple's answer couldn't be put into $1" >&2
  exit 1
}

everything="$work/everything"
targets=(aarch64-apple-darwin x86_64-apple-darwin)
for target in "${targets[@]}"; do
  mkdir -p "$everything/$target"
  tar xzf "$archives/$(jq -r --arg target "$target" '.[$target].archive' "$here/targets.json")" -C "$everything/$target" fud-ai
  sign --identifier app.fud-ai.computer --options runtime "$everything/$target/fud-ai"
  codesign --verify --strict --verbose=2 "$everything/$target/fud-ai"
done
sign --options runtime --entitlements "$here/../crates/desktop/macos/entitlements.plist" "$app"
codesign --verify --strict --verbose=2 "$app"

# The app goes to Apple before its image, because its own answer has to be in it when it is packed.
ditto "$app" "$everything/$(basename "$app")"
ditto -c -k "$everything" "$work/everything.zip"
check "$work/everything.zip"
staple "$app"
bash "$here/desktop/make-dmg.sh" "$app" "$dmg"
sign --identifier app.fud-ai.computer.image "$dmg"
check "$dmg"
staple "$dmg"

for target in "${targets[@]}"; do
  python3 "$here/release.py" archive "$target" "$everything/$target/fud-ai" "$archives"
done
echo "Signed, and Apple accepted everything"
