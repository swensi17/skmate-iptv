set -u; P=uz.skmate.iptv; mkdir -p out
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done'; adb logcat -G 8M; adb shell settings put secure show_ime_with_hard_keyboard 0
adb shell wm size 1920x1080; adb shell wm density 285; adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P; . .github/tv/tvpref.sh
for a in animator_duration transition_animation window_animation; do adb shell settings put global ${a}_scale 0; done; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; sleep 20
if [ "$1" = rich ] || [ "$1" != sorts ]; then python3 .github/tv/drive.py http://10.0.2.2:8000/rich.m3u; w=$?; echo "walk $w"; [ $w = 0 ] || { adb logcat -d > out/log.txt; exit 1; }; sleep 40; W=archive,lists,menus,films,search,exits; case $1 in mini|miniold) W=minis,corner;; set) W=sets;; line) W=line;; move) W=moves;; setold) W=setshots;; esac; else python3 .github/tv/drive.py http://10.0.2.2:8000/only.m3u; W=sorts; fi
timeout 3600 python3 .github/tv/dec26.py $W; r=$?; adb logcat -d > out/log.txt; cp w/srv.log out/; exit $r
