#!/usr/bin/env bash
# Installs a finished package on a throwaway Linux, uses the app as a person would, and removes it.
# It works on a screen of its own that nobody sees.
#   check-linux.sh PACKAGE VERSION PICTURES
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
package=$(realpath "$1") version=$2 pictures=$3
kind=${package##*.}
id=app.fud-ai.computer
say() { echo "== $*"; }
fail() { picture failed; echo "::error::$kind: $*" >&2; exit 1; }
picture() { if [[ -n "${DISPLAY:-}" ]]; then import -window root "$pictures/$kind-$1.png" || true; fi; }
root() { if [[ $(id -u) == 0 ]]; then "$@"; else sudo "$@"; fi; }
install() {
  if command -v apt-get > /dev/null; then root env DEBIAN_FRONTEND=noninteractive apt-get install --yes --quiet "$@" > /dev/null
  else root dnf install --assumeyes --quiet "$@"; fi
}
uninstall() {
  if command -v apt-get > /dev/null; then root apt-get remove --yes --quiet "$1" > /dev/null
  else root dnf remove --assumeyes --quiet "$1"; fi
}

if [[ -z "${CHECK_HAS_BUS:-}" ]]; then
  if command -v apt-get > /dev/null; then
    root apt-get update --quiet > /dev/null
    install ca-certificates xvfb openbox wmctrl imagemagick dbus dbus-x11 desktop-file-utils procps python3
  else
    install ca-certificates xorg-x11-server-Xvfb openbox wmctrl ImageMagick dbus-daemon dbus-tools desktop-file-utils procps-ng python3
  fi
  # The screen comes first, because the desktop's own services are started by the bus and need it.
  export DISPLAY=:97 CHECK_HAS_BUS=1
  Xvfb $DISPLAY -screen 0 1440x900x24 -nolisten tcp 2> /dev/null &
  trap 'kill $! 2> /dev/null || true' EXIT
  until [[ -e /tmp/.X11-unix/X97 ]]; do sleep 0.2; done
  dbus-run-session -- bash "$0" "$package" "$version" "$pictures"
  exit
fi

mkdir -p "$pictures"
work=$(mktemp -d)
trap 'kill $(jobs -p) 2>/dev/null || true; rm -rf "$work"' EXIT
export XDG_CONFIG_HOME="$work/config" XDG_DATA_HOME="$work/data" XDG_CACHE_HOME="$work/cache"
export FUD_AI_NO_UPDATE_CHECK=1 FUD_AI_NO_DISCOVERY=1
openbox 2> /dev/null &
sleep 1

case $kind in
  AppImage)
    program=$package
    chmod +x "$program"
    # Containers can't open an AppImage in place.
    if [[ ! -e /dev/fuse ]]; then export APPIMAGE_EXTRACT_AND_RUN=1; fi
    if [[ "$(ldconfig -p)" != *libwebkit2gtk-4.1.so.0* ]]; then
      say "Without WebKitGTK it says what to install"
      code=0
      "$program" --version 2> "$work/missing" || code=$?
      cat "$work/missing"
      [[ $code == 1 && "$(< "$work/missing")" == *"needs WebKitGTK 4.1"*sudo* ]] || fail "No help without WebKitGTK"
      if command -v apt-get > /dev/null; then install libwebkit2gtk-4.1-0; else install webkit2gtk4.1; fi
    fi ;;
  *)
    say "Installing"
    install "$package"
    program=/usr/bin/fud-ai-desktop
    desktop-file-validate /usr/share/applications/$id.desktop
    [[ -s /usr/share/icons/hicolor/256x256/apps/$id.png ]] || fail "The icon is missing" ;;
esac

say "Version and MCP server"
# By this name it is known as the app and not as the program for the terminal.
ln -s "$program" "$work/fud-ai-desktop"
bash "$here/../smoke.sh" "$work/fud-ai-desktop" "$version" || fail "It doesn't start"

say "The page draws"
FUD_AI_HOME="$work/fresh" "$program" --check "$work/check.txt" || fail "--check failed"

window() { wmctrl -lx | awk -v class="$id.$id" '$3 == class { print $1 }'; }
wait_for() {
  local what=$1 end=$((SECONDS + 30))
  shift
  while ((SECONDS < end)); do if "$@"; then return; fi; sleep 0.2; done
  fail "$what didn't happen in 30 seconds"
}
is_open() { [[ -n "$(window)" ]]; }
is_gone() { ! kill -0 "$running" 2> /dev/null; }
no_leftovers() { ! pgrep -fa 'fud-ai-desktop|WebKit(Web|Network|GPU)Process' | grep -v "check-linux" ; }
start() {
  "$program" 2> "$work/errors" &
  running=$!
  wait_for "A window" is_open
}
ends_well() {
  wait_for "Ending" is_gone
  local code=0
  wait "$running" || code=$?
  [[ $code == 0 ]] || { cat "$work/errors"; fail "It ended with $code"; }
  wait_for "Ending everything it started" no_leftovers
}

say "Open it, and open it again"
start
sleep 6
picture app
code=0
timeout 20 "$program" || code=$?
[[ $code == 0 ]] || fail "A second start ended with $code"
[[ $(window | wc -l) == 1 ]] || fail "There are $(window | wc -l) windows"

say "Close it, and find it as it was"
wmctrl -i -r "$(window)" -e 0,120,90,900,700
sleep 1
wmctrl -i -c "$(window)"
ends_well
saved() { python3 -c 'import json, sys; saved = json.load(open(sys.argv[1])); print(*(round(saved[key]) for key in ("x", "y", "width", "height")))' "$XDG_CONFIG_HOME/fud-ai/window.json"; }
first=$(saved)
[[ "$first" == *" 900 700" ]] || fail "It remembered $first"
start
sleep 3
picture again

say "A program or the end of the session ends it"
# An AppImage has a process of its own in front of the app, so ask the app.
pkill -TERM -x fud-ai-desktop
ends_well
[[ "$(saved)" == "$first" ]] || fail "The window moved from $first to $(saved)"

if [[ $kind != AppImage ]]; then
  say "Removing"
  uninstall fud-ai-desktop
  [[ ! -e /usr/bin/fud-ai-desktop && ! -e /usr/share/applications/$id.desktop ]] || fail "Something is left"
fi
[[ -s "$XDG_CONFIG_HOME/fud-ai/diary.sqlite3" ]] || fail "The diary is gone"
say "Everything works"
