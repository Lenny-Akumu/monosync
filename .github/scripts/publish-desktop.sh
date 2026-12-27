#!/bin/bash
# Each system adds its files to the shared release as soon as they are ready.
set -euo pipefail
TAG=desktop-v$APP_VERSION
NOTES="Збірка з гілки \`$GITHUB_REF_NAME\`, коміт $GITHUB_SHA.
Файли для Windows і Linux з'являються тут окремо, щойно готові.
Windows: \`MonoSync-…-setup.exe\` або \`.msi\`, без встановлення: \`MonoSync-windows-portable.zip\`.
Arch Linux: \`sudo pacman -U monosync-…-x86_64.pkg.tar.zst\`.
Debian/Ubuntu: \`.deb\`. Будь-який Linux: \`MonoSync-linux-x64.tar.gz\`, запуск \`MonoSync/bin/MonoSync\`."
FLAGS=(--latest=false)
[ "$GITHUB_REF_NAME" = "$DEFAULT_BRANCH" ] || FLAGS+=(--prerelease)
# The other system may create it at the same moment.
gh release view "$TAG" >/dev/null 2>&1 ||
  gh release create "$TAG" --target "$GITHUB_SHA" --title "MonoSync для ПК $APP_VERSION" --notes "$NOTES" "${FLAGS[@]}" ||
  { sleep 5; gh release view "$TAG" >/dev/null; }
gh release upload "$TAG" out/* --clobber
