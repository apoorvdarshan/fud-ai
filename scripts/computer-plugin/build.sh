#!/usr/bin/env bash
# Recreates the contents of the `computer-plugin` branch: only the Fud AI computer plugin, at the root.
#
#   ./build.sh [fud-ai checkout] [output folder] [commit]
#
# With a commit (for example `main`), files come from that commit. Without one, they come from the
# checkout as it is now, saved or not. Nothing is committed or pushed.
set -euo pipefail

here=$(cd "$(dirname "$0")" && pwd)
repo=${1:-$(cd "$here/../.." && pwd)}
out=${2:-${TMPDIR:-/tmp}/fud-ai-computer-plugin}
commit=${3:-}
marker=.claude-plugin/plugin.json

if [[ -e $out/.git ]]; then echo "$out has a .git, so it isn't replaced." >&2; exit 1; fi
if [[ -d $out && -n $(ls -A "$out") && ! -f $out/$marker ]]; then
  echo "$out isn't an earlier build, so it isn't replaced." >&2; exit 1
fi

new=$(mktemp -d); trap 'rm -rf "$new"' EXIT
take() { # <path in the repo> <path in the plugin>
  mkdir -p "$new/$(dirname "$2")"
  if [[ -n $commit ]]; then git -C "$repo" show "$commit:$1" > "$new/$2"; else cat "$repo/$1" > "$new/$2"; fi
}

plugin=plugins/fud-ai
take LICENSE LICENSE
take $plugin/.mcp.json .mcp.json
take $plugin/.claude-plugin/icon.png assets/icon.png
take $plugin/skills/fud-ai/SKILL.md skills/fud-ai/SKILL.md
# The program. Its tests, README and npm files stay on main.
for file in fud-ai.mjs package.json tools.json lib/discover.mjs lib/files.mjs lib/later.mjs lib/phone.mjs lib/secure.mjs; do
  take $plugin/server/$file server/$file
done
take $plugin/.claude-plugin/plugin.json source-plugin.json

cp "$here/branch-files/README.md" "$new/README.md"
# Cursor also fills in ${CLAUDE_PLUGIN_ROOT}, so both read the same settings.
cp "$new/.mcp.json" "$new/mcp.json"

python3 -I - "$new" "$here/branch-files" <<'PY'
import json, re, sys
from pathlib import Path
new, extra = map(Path, sys.argv[1:])
source = new / "source-plugin.json"
base = json.loads(source.read_text())
source.unlink()
for app in ("claude", "cursor"):
    manifest = base | json.loads((extra / f".{app}-plugin/plugin.json").read_text())
    target = new / f".{app}-plugin/plugin.json"
    target.parent.mkdir(exist_ok=True)
    target.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n")
if json.loads((new / "server/package.json").read_text())["version"] != base["version"]:
    sys.exit("plugin.json and server/package.json have different versions.")
# A file the program needs but this script doesn't copy would only show when it starts.
for file in new.glob("server/**/*.mjs"):
    for name in re.findall(r'from "(\.[^"]+)"', file.read_text()):
        if not (file.parent / name).is_file():
            sys.exit(f"{file.relative_to(new)} needs {name}: add it to build.sh.")
PY

find "$new" -type f -exec chmod 644 {} +
rm -rf "$out"; mkdir -p "$out"; cp -R "$new/." "$out/"
echo "Built $out ($(find "$out" -type f | wc -l | tr -d ' ') files, $(du -sk "$out" | cut -f1) KB)"
