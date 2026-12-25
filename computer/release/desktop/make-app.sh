#!/usr/bin/env bash
# Joins the programs for both kinds of Mac into "Fud AI.app". It is signed for this computer only;
# sign-macos.sh signs it for everyone.
#   make-app.sh ARM64_PROGRAM X86_64_PROGRAM APP
set -euo pipefail
umask 022

here=$(cd "$(dirname "$0")" && pwd)
arm=$1 intel=$2 app=$3
desktop="$here/../../crates/desktop"
version=$(python3 "$here/../release.py" version)

rm -rf "$app"
mkdir -p "$app/Contents/MacOS" "$app/Contents/Resources"
lipo -create "$arm" "$intel" -output "$app/Contents/MacOS/fud-ai-desktop"
chmod 755 "$app/Contents/MacOS/fud-ai-desktop"
sed "s/@VERSION@/$version/g" "$desktop/macos/Info.plist" > "$app/Contents/Info.plist"
plutil -lint "$app/Contents/Info.plist"
printf 'APPL????' > "$app/Contents/PkgInfo"
cp "$desktop/icons/app.icns" "$app/Contents/Resources/app.icns"
cp "$here/../../../plugins/fud-ai/server/LICENSE" "$app/Contents/Resources/LICENSE"
xattr -cr "$app"

codesign --force --sign - --options runtime --entitlements "$desktop/macos/entitlements.plist" "$app"
codesign --verify --strict --verbose=2 "$app"
