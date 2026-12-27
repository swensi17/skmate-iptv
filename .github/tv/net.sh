set -u; P=uz.skmate.iptv; mkdir -p out
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(timeout 20 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb logcat -G 8M; adb shell settings put secure show_ime_with_hard_keyboard 0; adb shell getprop ro.build.version.release
adb shell wm size 1920x1080; adb shell wm density 285; adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P
for a in animator_duration transition_animation window_animation; do adb shell settings put global ${a}_scale 0; done
nohup python3 .github/tv/pair.py > w/pair.log 2>&1 &
timeout 3000 python3 .github/tv/net.py; r=$?; adb logcat -d > out/log.txt; cp w/pair.log w/srv.log out/; exit $r
