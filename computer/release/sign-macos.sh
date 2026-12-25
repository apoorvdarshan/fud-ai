#!/usr/bin/env bash
# Signs the two macOS programs and has Apple check them, so a download from the browser opens
# without a warning. Replaces their archives.
#   sign-macos.sh ARCHIVES
# Reads CERTIFICATE_P12 (base64), CERTIFICATE_PASSWORD, NOTARY_KEY, NOTARY_KEY_ID, NOTARY_ISSUER.
set -euo pipefail
umask 077

here=$(cd "$(dirname "$0")" && pwd)
archives=$1
for name in CERTIFICATE_P12 CERTIFICATE_PASSWORD NOTARY_KEY NOTARY_KEY_ID NOTARY_ISSUER; do
  [[ -n "${!name:-}" ]] || { echo "::error::$name is missing" >&2; exit 1; }
done

work=$(mktemp -d)
keychain="$work/sign.keychain-db"
trap 'security delete-keychain "$keychain" 2>/dev/null || true; rm -rf "$work"' EXIT

base64 -D <<< "$CERTIFICATE_P12" > "$work/certificate.p12"
if [[ "$NOTARY_KEY" == *BEGIN* ]]; then printf '%s\n' "$NOTARY_KEY"; else base64 -D <<< "$NOTARY_KEY"; fi > "$work/notary.p8"
password=$(openssl rand -hex 24)
security create-keychain -p "$password" "$keychain"
security unlock-keychain -p "$password" "$keychain"
security import "$work/certificate.p12" -k "$keychain" -P "$CERTIFICATE_PASSWORD" -T /usr/bin/codesign
security set-key-partition-list -S apple-tool:,apple: -s -k "$password" "$keychain" > /dev/null
# codesign only finds the certificate's issuer in the keychains on this list.
security list-keychains -d user -s "$keychain" login.keychain-db
identity=$(security find-identity -v -p codesigning "$keychain" | awk '/Developer ID Application/ { print $2; exit }')
[[ -n "$identity" ]] || { echo "::error::No valid Developer ID certificate. Has it expired?" >&2; exit 1; }

programs="$work/programs"
targets=(aarch64-apple-darwin x86_64-apple-darwin)
for target in "${targets[@]}"; do
  mkdir -p "$programs/$target"
  tar xzf "$archives/$(jq -r --arg target "$target" '.[$target].archive' "$here/targets.json")" -C "$programs/$target" fud-ai
  codesign --force --sign "$identity" --keychain "$keychain" --identifier app.fud-ai.computer --options runtime --timestamp "$programs/$target/fud-ai"
  codesign --verify --strict --verbose=2 "$programs/$target/fud-ai"
done

ditto -c -k "$programs" "$work/programs.zip"
notary=(--key "$work/notary.p8" --key-id "$NOTARY_KEY_ID" --issuer "$NOTARY_ISSUER")
answer=$(xcrun notarytool submit "$work/programs.zip" "${notary[@]}" --wait --timeout 40m --output-format json)
if [[ "$(jq -r .status <<< "$answer")" != Accepted ]]; then
  echo "::error::Apple didn't accept the programs" >&2
  xcrun notarytool log "$(jq -r .id <<< "$answer")" "${notary[@]}" >&2 || true
  exit 1
fi

for target in "${targets[@]}"; do
  python3 "$here/release.py" archive "$target" "$programs/$target/fud-ai" "$archives"
done
echo "Signed, and Apple accepted both programs"
