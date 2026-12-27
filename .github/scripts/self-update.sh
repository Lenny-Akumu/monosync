set -euo pipefail
W=$(mktemp -d); mkdir "$W/rel" "$W/next" "$W/home"
URL=http://127.0.0.1:8792/releases
python3 .github/scripts/fake-releases.py "$W/rel" 8792 & SERVER=$!
trap 'kill $SERVER' EXIT

echo "== portable"
tar -C "$W/next" -xzf out/MonoSync-linux-x64.tar.gz
echo new > "$W/next/MonoSync/lib/app/marker"
tar -C "$W/next" -czf "$W/rel/MonoSync-linux-x64.tar.gz" MonoSync
mkdir "$W/мої програми"; tar -C "$W/мої програми" -xzf out/MonoSync-linux-x64.tar.gz
A="$W/мої програми/MonoSync"
XDG_CACHE_HOME="$W/home" xvfb-run -a bash -c '
  "$0/bin/MonoSync" --self-update "$1"
  for _ in $(seq 40); do [ -f "$0/lib/app/marker" ] && pgrep -x MonoSync >/dev/null && break; sleep 1; done
  sleep 6; test -f "$0/lib/app/marker"; pgrep -ax MonoSync; pkill -x MonoSync' "$A" "$URL"
test ! -e "$A/.old"; test ! -e "$A/.update"
echo "PORTABLE UPDATED"

echo "== deb"
# A bare server has no menu folders, every desktop does.
sudo mkdir -p /usr/share/desktop-directories /usr/share/applications
sudo apt-get install -y ./out/monosync_*_amd64.deb >"$W/apt.log" 2>&1 || { tail -30 "$W/apt.log"; exit 1; }
dpkg-deb -R out/monosync_*_amd64.deb "$W/deb"
sed -i 's/^Version:.*/Version: 1.0.60000/' "$W/deb/DEBIAN/control"
dpkg-deb -b --root-owner-group "$W/deb" "$W/rel/monosync_1.0.60000_amd64.deb" >/dev/null
sudo "$(dpkg -L monosync | grep 'bin/MonoSync$')" --self-update "$URL"
dpkg-query -W -f '${Version}\n' monosync | grep -q '^1.0.60000'
echo "DEB UPDATED"

echo "== arch"
sudo chown -R "$(id -u)" arch
sed -i 's/^pkgver=.*/pkgver=1.0.60000/' arch/PKGBUILD
mkdir "$W/old"; mv arch/*.pkg.tar.zst "$W/old/"; sudo rm -rf arch/src arch/pkg
docker run --rm --network host -v "$PWD/arch:/pkg" -v "$W:/w" archlinux:latest bash -ec "
  pacman -Syu --noconfirm --needed base-devel >/dev/null
  useradd -m b; chown -R b /pkg
  su b -c 'cd /pkg && makepkg --nodeps --noconfirm' >/dev/null
  cp /pkg/*.pkg.tar.zst /w/rel/
  pacman -U --noconfirm /w/old/*.pkg.tar.zst >/dev/null
  monosync --self-update $URL
  pacman -Q monosync | grep -q '1.0.60000-1'"
echo "ARCH UPDATED"
