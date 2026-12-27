#!/usr/bin/env bash
# check-data-chisto.sh <файл.AppImage>: запускает его в контейнере chisto. Экран, сеть и данные общие с этой машиной, библиотеки нет.
exec docker run --rm --network host --ipc host --user "$(id -u):$(id -g)" --device /dev/fuse --cap-add SYS_ADMIN --security-opt apparmor=unconfined \
  -e DISPLAY -e XAUTHORITY -e DBUS_SESSION_BUS_ADDRESS -v /tmp:/tmp -v "$HOME/.local/share/uz.skmate.desktop:/home/chelovek/.local/share/uz.skmate.desktop" \
  -v "$(realpath "$1"):/SkMate.AppImage:ro" chisto /SkMate.AppImage
