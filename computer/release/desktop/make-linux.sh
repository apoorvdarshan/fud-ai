#!/usr/bin/env bash
# Packs the program for Linux as an AppImage, a .deb and an .rpm. Needs dpkg-deb, rpmbuild,
# mksquashfs and curl.
#   make-linux.sh PROGRAM x64|arm64 OUT
set -euo pipefail
umask 022

here=$(cd "$(dirname "$0")" && pwd)
desktop="$here/../../crates/desktop"
id=app.fud-ai.computer
program=$1 cpu=$2 out=$3
version=$(python3 "$here/../release.py" version)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
# One fixed date, as in release.py, so the same program always makes the same files.
export SOURCE_DATE_EPOCH=1767225600

# The part of an AppImage that opens it: https://github.com/AppImage/type2-runtime/releases
runtime=https://github.com/AppImage/type2-runtime/releases/download/20251108
case $cpu in
  x64) deb=amd64 rpm=x86_64 sum=2fca8b443c92510f1483a883f60061ad09b46b978b2631c807cd873a47ec260d ;;
  arm64) deb=arm64 rpm=aarch64 sum=00cbdfcf917cc6c0ff6d3347d59e0ca1f7f45a6df1a428a0d6d8a78664d87444 ;;
  *) echo "Not a processor this is made for: $cpu" >&2; exit 1 ;;
esac

# What all three have in them.
files="$work/files"
install -D -m 755 "$program" "$files/usr/bin/fud-ai-desktop"
install -D -m 644 "$desktop/linux/$id.desktop" "$files/usr/share/applications/$id.desktop"
for icon in "$desktop"/icons/linux/*.png; do
  size=$(basename "$icon" .png)
  install -D -m 644 "$icon" "$files/usr/share/icons/hicolor/${size}x$size/apps/$id.png"
done
install -D -m 644 "$here/../../../plugins/fud-ai/server/LICENSE" "$files/usr/share/doc/fud-ai-desktop/copyright"
mkdir -p "$out"
name="$(cd "$out" && pwd)/Fud-AI-linux-$cpu"

image="$work/image"
cp -R "$files" "$image"
install -m 755 "$desktop/linux/AppRun" "$image/AppRun"
cp "$files/usr/share/applications/$id.desktop" "$image/"
cp "$desktop/icons/linux/256.png" "$image/$id.png"
ln -s "$id.png" "$image/.DirIcon"
curl --fail --silent --show-error --location --retry 3 --output "$work/runtime" "$runtime/runtime-$rpm"
echo "$sum  $work/runtime" | sha256sum --check --quiet
mksquashfs "$image" "$work/squashfs" -root-owned -noappend -no-progress -quiet -comp zstd -Xcompression-level 22
cat "$work/runtime" "$work/squashfs" > "$name.AppImage"
chmod 755 "$name.AppImage"

package="$work/deb"
cp -R "$files" "$package"
mkdir "$package/DEBIAN"
cat > "$package/DEBIAN/control" <<CONTROL
Package: fud-ai-desktop
Version: $version
Architecture: $deb
Maintainer: Apoorv Darshan <apoorv@fud-ai.app>
Installed-Size: $(du -sk "$files" | cut -f1)
Depends: ca-certificates, libc6 (>= 2.35), libgcc-s1, libgtk-3-0t64 | libgtk-3-0, libwebkit2gtk-4.1-0 (>= 2.38)
Recommends: xdg-utils, gstreamer1.0-plugins-good, gstreamer1.0-pipewire | gstreamer1.0-pulseaudio
Section: utils
Priority: optional
Homepage: https://www.fud-ai.app
Description: Calorie tracker that uses your own AI
 Log your food in your own words, with a photo or with a barcode, and count
 calories in a window of its own. Use it by itself or with the diary of the
 Fud AI app on your phone. Free and open source, without an account.
CONTROL
find "$package" -exec touch --no-dereference --date="@$SOURCE_DATE_EPOCH" {} +
dpkg-deb --root-owner-group -Zxz --build "$package" "$name.deb"

# rpmbuild finds the libraries the program needs by itself. Their package names differ between
# Fedora and openSUSE, the libraries don't.
cat > "$work/fud-ai-desktop.spec" <<SPEC
%global debug_package %{nil}
%global __os_install_post %{nil}
%global _build_id_links none
%global use_source_date_epoch_as_buildtime 1
%global clamp_mtime_to_source_date_epoch 1
Name: fud-ai-desktop
Version: $version
Release: 1
Summary: Calorie tracker that uses your own AI
License: MIT
URL: https://www.fud-ai.app
Vendor: Apoorv Darshan
Requires: ca-certificates
Recommends: xdg-utils
Recommends: gstreamer1-plugins-good

%description
Log your food in your own words, with a photo or with a barcode, and count
calories in a window of its own. Use it by itself or with the diary of the
Fud AI app on your phone. Free and open source, without an account.

%install
cp -R "$files/." "%{buildroot}/"

%files
/usr/bin/fud-ai-desktop
/usr/share/applications/$id.desktop
/usr/share/icons/hicolor/*/apps/$id.png
/usr/share/doc/fud-ai-desktop
SPEC
rpmbuild -bb --quiet --target "$rpm" --define "_topdir $work/rpm" --define "_buildhost fud-ai.app" \
  --define "_binary_payload w19.zstdio" "$work/fud-ai-desktop.spec"
mv "$work/rpm/RPMS/$rpm/"*.rpm "$name.rpm"
ls -l "$name".*
