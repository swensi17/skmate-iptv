set -u; P=uz.skmate.iptv; mkdir -p out
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15
adb root; sleep 4; adb wait-for-device; adb shell wm density 285; adb shell 'settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0'; adb shell settings put secure show_ime_with_hard_keyboard 0
adb logcat -G 8M
PL=rich; case $1 in stuck*) PL=dud;; esac; case $1 in *19) true;; *) false;; esac && gh release download v2.9.19 -R $GITHUB_REPOSITORY -p "*x86_64.apk" -O f/new.apk --clobber
adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P; . .github/tv/tvpref.sh
adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; sleep 20
python3 .github/tv/drive.py http://10.0.2.2:8000/$PL.m3u; echo "walk $?"; adb exec-out screencap -p > out/00-in.png; sleep 45
if [ "${1%19}" = stuck ]; then timeout 3000 python3 .github/tv/stuck.py; cp w/srv.log out/; elif [ "${1%19}" = minis ]; then timeout 4200 python3 .github/tv/minis.py; elif [ "${1%19}" = minioff ]; then timeout 3000 python3 .github/tv/minioff.py; elif [ "${1%19}" = first ]; then timeout 4500 python3 .github/tv/first.py; elif [ "$1" = feat ]; then timeout 4200 python3 .github/tv/feat.py; else timeout 4200 python3 .github/tv/tour.py $1; fi; adb logcat -d | tail -4000 > out/log.txt; grep -c . out/bad.txt; exit 0
