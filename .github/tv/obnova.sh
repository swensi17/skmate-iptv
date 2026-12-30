set -u; P=uz.skmate.iptv; mkdir -p out
timeout 900 adb wait-for-device; for i in $(seq 300); do [ "$(timeout 20 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done'; adb logcat -G 8M; [ $1 = malo ] && adb shell 'setprop dalvik.vm.heapgrowthlimit 96m; setprop dalvik.vm.heapsize 256m; stop; start' && sleep 60; adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell wm size 1920x1080; adb shell wm density 285
timeout 60 python3 -c "import sys; sys.path.insert(0,'.github/tv'); import numpy,cv2,PIL"; timeout 2000 python3 .github/tv/obnova.py $1; r=$?; adb logcat -d > out/log.txt; exit $r
