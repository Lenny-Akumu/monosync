#!/bin/bash
# newest.sh <file=name>...: кладе свіжі файли в реліз download під сталими іменами, на них ведуть кнопки в README.
set -euo pipefail
[ "$GITHUB_REF_NAME" = "$DEFAULT_BRANCH" ] || exit 0
TAG=download
R="repos/$GITHUB_REPOSITORY/releases"
id() { gh api "$R/tags/$TAG" --jq .id 2>/dev/null; }
id >/dev/null || gh release create $TAG --target "$GITHUB_SHA" --latest=false --title "Найновіші файли" \
  --notes "Тут завжди найсвіжіші файли, вони оновлюються самі. Опис змін дивись у звичайних випусках." || { sleep 5; id >/dev/null; }
REL=$(id)
for pair in "$@"; do
  file=${pair%%=*}; name=${pair#*=}
  mkdir -p new && cp "$file" "new/new-$name"
  gh release upload $TAG "new/new-$name" --clobber
  list=$(gh api --paginate "$R/$REL/assets?per_page=100" --jq '.[]|"\(.id) \(.name)"')
  old=$(awk -v n="$name" '$2==n{print $1}' <<<"$list"); new=$(awk -v n="new-$name" '$2==n{print $1}' <<<"$list")
  # Старий файл чекає, поки stats.py порахує його скачування.
  [ -z "$old" ] || gh api -X PATCH "$R/assets/$old" -f name="old-$old-$name" --silent
  gh api -X PATCH "$R/assets/$new" -f name="$name" --silent
done
