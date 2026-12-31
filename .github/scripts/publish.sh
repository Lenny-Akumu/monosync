#!/bin/bash
# publish.sh <tag> <title> <latest: true|false> <notes>: adds out/* to the release, creating it if needed.
# A draft made beforehand keeps its author and goes public with the first files.
set -euo pipefail
# GitHub answers with an error now and then.
again() { for i in 1 2 3 4; do "$@" && return; sleep $((i * 5)); done; return 1; }
FLAGS=(--latest="$3")
[ "$GITHUB_REF_NAME" = "$DEFAULT_BRANCH" ] || FLAGS=(--latest=false --prerelease)
# Another job may create it at the same moment.
gh release view "$1" >/dev/null 2>&1 ||
  gh release create "$1" --target "$GITHUB_SHA" --title "$2" --notes "$4" "${FLAGS[@]}" ||
  { sleep 5; gh release view "$1" >/dev/null; }
again gh release upload "$1" out/* --clobber
again gh release edit "$1" --title "$2" --notes "$4" --draft=false "${FLAGS[@]}"
