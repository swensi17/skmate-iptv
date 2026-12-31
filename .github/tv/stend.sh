set -u; P=uz.skmate.iptv; mkdir -p out
timeout 900 adb wait-for-device; for i in $(seq 300); do [ "$(timeout 20 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done'; adb logcat -G 16M; adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell wm size ${SIZE:-1920x1080}; adb shell wm density ${DENS:-285}; adb shell 'grep -E "MemTotal|MemAvail" /proc/meminfo; nproc; getprop ro.build.version.sdk' | tee out/box.txt
timeout 60 python3 -c "import numpy,cv2,PIL"; timeout ${LIMIT:-9600} python3 .github/tv/$SCRIPT.py $1; r=$?; adb logcat -d > out/log.txt; cp w/srv.log out/srv.txt; gzip -f out/log.txt out/samples.txt out/srv.txt 2>/dev/null; exit $r
