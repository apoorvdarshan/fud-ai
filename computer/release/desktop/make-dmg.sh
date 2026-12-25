#!/usr/bin/env bash
# Packs "Fud AI.app" into the image people download: the app on the left, Applications on the right.
#   make-dmg.sh APP DMG
set -euo pipefail
umask 022

here=$(cd "$(dirname "$0")" && pwd)
app=$1 dmg=$2
work=$(mktemp -d)
trap 'hdiutil detach -quiet "$work/disk" 2>/dev/null || true; rm -rf "$work"' EXIT

folder="$work/Fud AI"
mkdir "$folder"
ditto "$app" "$folder/Fud AI.app"
ln -s /Applications "$folder/Applications"
# Finder's own file with the window's size and where the two icons are. To change it, arrange the
# window of a writable image by hand and copy its .DS_Store here.
cp "$here/window.DS_Store" "$folder/.DS_Store"
# The disk's icon is never shown big, and the big one would add a megabyte to every download.
sips -s format icns -Z 256 "$app/Contents/Resources/app.icns" --out "$folder/.VolumeIcon.icns" > /dev/null

mkdir -p "$(dirname "$dmg")"
# On GitHub's Macs these fail now and then, because something else still looks at the new disk.
insist() {
  local try
  for try in 1 2 3 4 5; do
    if "$@"; then return; fi
    sleep $((try * 3))
  done
  echo "::error::Making the image failed five times: $*" >&2
  exit 1
}
insist hdiutil create -quiet -volname "Fud AI" -srcfolder "$folder" -fs HFS+ -format UDRW -ov "$work/open.dmg"
# The flag that makes Finder use the icon can only be set on the disk itself.
mkdir "$work/disk"
insist hdiutil attach -quiet -nobrowse -noautoopen -mountpoint "$work/disk" "$work/open.dmg"
xattr -wx com.apple.FinderInfo 0000000000000000040000000000000000000000000000000000000000000000 "$work/disk"
rm -rf "$work/disk/.fseventsd" "$work/disk/.Trashes"
insist hdiutil detach -quiet "$work/disk"
insist hdiutil convert -quiet "$work/open.dmg" -format ULMO -ov -o "$dmg"
hdiutil verify -quiet "$dmg"
