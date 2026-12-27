#!/usr/bin/env bash
# Кладёт libmpv-2.dll в папку $1. Сборка media-kit: только D3D11, без скриптов, вдвое меньше обычной.
set -euo pipefail
name=mpv-dev-x86_64-20261123-git-b0841e8c4d.7z
sum=437191bc801cd6f9f87c24e79a7f4afd117d07f609d196184a031634bcc1dcd3
mkdir -p "$1"
curl -sSfL -o mpv.7z "https://github.com/media-kit/libmpv-win32-video-cmake/releases/download/20261123/$name"
echo "$sum  mpv.7z" | sha256sum -c
7z e -y -o"$1" mpv.7z libmpv-2.dll > /dev/null
rm mpv.7z
