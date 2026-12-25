#!/usr/bin/env bash
# Publishes the folders `release.py npm` made, the small packages first. A version that is on npm
# already is left alone, so running it again after a failure is safe.
#   publish-npm.sh FOLDER [--dry-run]
set -euo pipefail

# A full path: npm takes a short one such as `npm/fud-ai` for a GitHub repository.
folder=$(cd "$1" && pwd) options=("${@:2}")
while read -r name; do
  version=$(node -p 'require(process.argv[1]).version' "$folder/$name/package.json")
  status=$(curl -sS -o /dev/null -w '%{http_code}' --retry 3 "https://registry.npmjs.org/$name/$version")
  case $status in
    200) echo "$name $version is on npm already" ;;
    404) npm publish "$folder/$name" --access public ${options[@]+"${options[@]}"} ;;
    *) echo "npm answered $status for $name $version" >&2; exit 1 ;;
  esac
done < "$folder/order.txt"
