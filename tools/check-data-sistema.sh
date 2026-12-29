#!/usr/bin/env bash
# check-data-sistema.sh <файл.AppImage> <куда записать список>: каких пакетов системы AppImage просит у пустой Ubuntu 22.04.
# Запускается там, где AppImage собран: имена пакетов берутся у библиотек, с которыми он собирался.
set -euo pipefail
app=$(realpath "$1"); list=$(realpath -m "$2");  mkdir -p "$(dirname "$list")"; tmp=$(mktemp -d); chmod 755 "$tmp"; cd "$tmp"
"$app" --appimage-extract > /dev/null; chmod -R a+rX squashfs-root
docker run --rm -v "$tmp/squashfs-root:/a:ro" ubuntu:22.04 bash -c '
  export LD_LIBRARY_PATH=/a/usr/lib:/a/usr/lib/x86_64-linux-gnu; for d in /a/usr/lib/zapas/*; do LD_LIBRARY_PATH+=:$d; done
  find /a/usr -type f \( -name "*.so*" -o -path "*/bin/*" -o -name "WebKit*Process" \) -exec ldd {} \; 2>/dev/null' \
  | sed -n 's/^\s*\(\S*\) => not found.*/\1/p' | sort -u > missing
echo "нет в пустой системе:" $(cat missing)
# libEGL, libGL и libGLES движок ищет сам, уже во время работы; fuse3 нужен любому AppImage.
{ echo libegl1; echo libgl1; echo libgles2; echo fuse3
  while read -r so; do dpkg -S "*/$so" | grep -v '^diversion' | grep x86_64-linux-gnu | head -1 | cut -d: -f1 | grep . || { echo "ничей: $so" >&2; exit 1; }; done < missing; } | sort -u > "$list"
apt-cache depends --recurse --no-suggests --no-conflicts --no-breaks --no-replaces --no-enhances ubuntu-desktop-minimal | grep -oE '^[a-z0-9][^: ]*' | sort -u > desktop
echo "нужны от системы:" $(cat "$list")
echo "в обычной Ubuntu Desktop нет:" $(comm -23 "$list" desktop) "(пусто: всё уже стоит)"
