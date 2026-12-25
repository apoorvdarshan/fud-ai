#!/usr/bin/env bash
# Starts a finished program once: its version, and an answer as an MCP server.
#   smoke.sh PROGRAM VERSION
set -euo pipefail

program=$1 version=$2
name=$(basename "$program" .exe)
# The app opens its window unless it is told to be the MCP server.
mcp=()
if [[ "$name" == fud-ai-desktop ]]; then mcp=(mcp); fi
home=$(mktemp -d)
trap 'rm -rf "$home"' EXIT
export FUD_AI_HOME="$home/fud-ai" FUD_AI_NO_DISCOVERY=1 FUD_AI_NO_UPDATE_CHECK=1

[[ "$("$program" --version | tr -d '\r')" == "$name $version" ]] || { echo "$program isn't version $version" >&2; exit 1; }
answer=$(printf '%s\n' '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}' | "$program" ${mcp[@]+"${mcp[@]}"})
[[ "$answer" == *'"name":"fud-ai"'* ]] || { echo "No answer as an MCP server: $answer" >&2; exit 1; }
[[ ! -e "$FUD_AI_HOME/diary.sqlite3" ]] || { echo "Starting it made a diary" >&2; exit 1; }
echo "$program works"
