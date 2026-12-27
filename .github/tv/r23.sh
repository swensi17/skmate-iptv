set -u; P=uz.skmate.iptv; mkdir -p out
timeout 900 adb wait-for-device; for i in $(seq 300); do [ "$(timeout 20 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb shell settings put secure install_non_market_apps 1; case ${TV:-} in a6*) ;; *) false;; esac || adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done'; adb logcat -G 8M; adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell getprop ro.build.version.release; adb shell wm size 1920x1080; adb shell wm density 285; adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P; . .github/tv/tvpref.sh
[ "${TV:-}" = hvlc ] && gh release download engine-vlc-3.7.7-1 -R swensi17/skmate-iptv -p '*x86_64.zip' -O vlc.zip && unzip -o -j -q vlc.zip -d vlc && ls -l vlc && sha256sum vlc/*
for a in animator_duration transition_animation window_animation; do adb shell settings put global ${a}_scale 0; done
timeout 5000 python3 .github/tv/r23.py $1 ${2:-}; r=$?; adb logcat -d > out/log.txt; cp w/srv.log out/; exit $r
