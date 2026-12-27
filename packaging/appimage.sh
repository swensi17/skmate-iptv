#!/usr/bin/env bash
# appimage.sh <файл от сборщика Tauri> <готовый файл>: добавляет в запуск zapas.sh, сам сборщик такого не умеет.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); from=$(realpath "$1"); to=$(realpath -m "$2"); tmp=$(mktemp -d); cd "$tmp"
chmod +x "$from"; "$from" --appimage-extract > /dev/null; app=$tmp/squashfs-root
test "$(ls "$app/usr/lib/zapas" | wc -l)" = 6
cp "$here/zapas.sh" "$app/apprun-hooks/zapas.sh"
sed -i '/^exec /i source "$this_dir"/apprun-hooks/zapas.sh' "$app/AppRun"; grep -q zapas "$app/AppRun"; bash -n "$app/AppRun"; cat "$app/AppRun"
# Упаковщик, которым только что пользовался сам Tauri.
tool=$(find "$(dirname "$from")" ~/.cache/tauri -name 'linuxdeploy-plugin-appimage*.AppImage' -print -quit); test -n "$tool"; chmod +x "$tool"
ARCH=x86_64 OUTPUT="$to" LDAI_OUTPUT="$to" APPIMAGE_EXTRACT_AND_RUN=1 "$tool" --appdir "$app"
test -s "$to"; chmod +x "$to"; rm -rf "$tmp"
