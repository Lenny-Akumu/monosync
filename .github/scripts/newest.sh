#!/bin/bash
# newest.sh <file=name>...: кладе свіжі файли в реліз download під сталими іменами, на них ведуть кнопки в README.
set -euo pipefail
[ "$GITHUB_REF_NAME" = "$DEFAULT_BRANCH" ] || exit 0
TAG=download
R="repos/$GITHUB_REPOSITORY/releases"
# GitHub часом віддає порожню відповідь, тому кожен крок має кілька спроб.
again() { for i in 1 2 3 4; do "$@" && return; sleep $((i * 5)); done; return 1; }
id() { gh api "$R/tags/$TAG" --jq .id 2>/dev/null; }
again id >/dev/null || gh release create $TAG --target "$GITHUB_SHA" --latest=false --title "Найновіші файли" \
  --notes "Тут завжди найсвіжіші файли, вони оновлюються самі. Опис змін дивись у звичайних випусках." || { sleep 5; id >/dev/null; }
REL=$(again id)
list() { gh api --paginate "$R/$REL/assets?per_page=100" --jq '.[]|"\(.id) \(.name)"'; }
named() { awk -v n="$1" '$2==n{print $1}' <<<"$2"; }
swap() {
  local name=$1 all old new
  all=$(list) || return 1
  old=$(named "$name" "$all"); new=$(named "new-$name" "$all")
  [ -n "$new" ] || { [ -n "$old" ]; return; }
  # Старий файл чекає, поки stats.py порахує його скачування.
  [ -z "$old" ] || gh api -X PATCH "$R/assets/$old" -f name="old-$old-$name" --silent || return 1
  gh api -X PATCH "$R/assets/$new" -f name="$name" --silent
}
for pair in "$@"; do
  file=${pair%%=*}; name=${pair#*=}
  mkdir -p new && cp "$file" "new/new-$name"
  again gh release upload $TAG "new/new-$name" --clobber
  again swap "$name"
done
