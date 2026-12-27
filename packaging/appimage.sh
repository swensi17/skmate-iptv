#!/usr/bin/env bash
# appimage.sh <файл от сборщика Tauri> <готовый файл>: добавляет в запуск zapas.sh, сам сборщик такого не умеет.
# Папка AppDir и упаковщик, которыми он только что пользовался, остаются рядом с его файлом.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd); from=$(dirname "$(realpath "$1")"); to=$(realpath -m "$2")
app=$(realpath "$from"/*.AppDir); test "$(ls "$app/usr/lib/zapas" | wc -l)" = 6
cp "$here/zapas.sh" "$app/apprun-hooks/zapas.sh"
grep -q zapas "$app/AppRun" || sed -i '/^exec /i source "$this_dir"/apprun-hooks/zapas.sh' "$app/AppRun"
bash -n "$app/AppRun"; cat "$app/AppRun"; chmod -R a+rX "$app"
tool=$(find "$from" ~/.cache/tauri -name 'linuxdeploy-plugin-appimage*.AppImage' -print -quit); test -n "$tool"; chmod +x "$tool"
ARCH=x86_64 LDAI_OUTPUT="$to" APPIMAGE_EXTRACT_AND_RUN=1 "$tool" --appdir "$app"
test -s "$to"; chmod +x "$to"
