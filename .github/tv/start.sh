set -u; command -v adb || exit 9
P=uz.skmate.iptv; V=$1; mkdir -p out; n=0
shot(){ n=$((n+1)); adb exec-out screencap -p > out/$(printf %02d $n)-$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 1; done; }
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml; local xy=$(python3 - "$1" <<'P'
import re,sys
s=open('u.xml',encoding='utf8',errors='ignore').read()
for t in re.findall(r'<node [^>]*>',s):
    a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
    if re.search(sys.argv[1],a,re.I):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',t)[1]))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
P
); echo "tap $1 -> ${xy:-none}"; HIT=$xy; [ -n "$xy" ] && adb shell input tap $xy; sleep 3; }
# waits for the button to appear: a slow emulator draws the next screen later than the presses come
tapw(){ for i in 1 2 3 4 5 6; do tap "$1"; [ -n "$HIT" ] && return 0; sleep 3; done; return 1; }
start(){ adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; }
rec(){ adb shell screenrecord --size 1280x720 --bit-rate 8000000 --time-limit $2 /sdcard/$1.mp4 & sleep 2; }
got(){ wait %1 2>/dev/null; wait; sleep 1; adb pull -q /sdcard/$1.mp4 out/ >/dev/null 2>&1; adb shell rm /sdcard/$1.mp4; python3 .github/tv/motion.py out/$1.mp4 | tee -a out/motion.txt; }
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20
adb root; sleep 4; adb wait-for-device; adb remount; adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com release-assets.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done; tail -3 /system/etc/hosts'; adb shell wm density 285; adb shell 'settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0'; 
adb logcat -G 16M; adb shell settings put secure show_ime_with_hard_keyboard 0
once(){ adb shell am force-stop $P; sleep 4; adb logcat -c; local C=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $P | tail -1 | tr -d '\r')
  local T=$(adb shell am start -W -n $C | grep -oE 'TotalTime: [0-9]+' | grep -oE '[0-9]+'); sleep 9; adb logcat -d > l.txt
  echo "$1 total=$T $(grep -aoE 'OwnTVPerf: .*' l.txt | sed 's/OwnTVPerf: //; s/(.*)//' | tr -s ' \n\r' ' ') $(grep -aoE 'Skipped [0-9]+' l.txt | tr '\n' ' ')" | tee -a out/starts.txt; cp l.txt out/log-$1.txt; }
prof(){ adb shell am force-stop $P; sleep 4; local C=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $P | tail -1 | tr -d '\r')
  adb shell am start -W --start-profiler /data/local/tmp/$1.trace --sampling 1000 -n $C; sleep 6; adb shell am profile stop $P; sleep 4; adb pull -q /data/local/tmp/$1.trace out/; ls -l out/$1.trace; }
cp f/mapping.txt out/ 2>/dev/null
for r in 1 2; do for v in v2.7.7 v2.9.19 new; do
  adb uninstall $P >/dev/null; adb install -r a/$v.apk | tail -1; adb shell cmd package compile -m speed-profile -f $P; start; sleep 15
  in=0; for t in 1 2 3; do adb shell 'settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0'; timeout 400 python3 .github/tv/drive.py http://10.0.2.2:8000/pl.m3u > out/walk-$r-$v.txt && { in=1; break; }; adb shell pm clear $P; start; sleep 15; done
  tail -1 out/walk-$r-$v.txt; [ $in = 1 ] || { echo "$v never reached the channels"; exit 7; }; sleep 25; shot $v
  for i in 1 2 3 4 5 6; do once $v; done
  adb shell cmd package compile -m speed -f $P >/dev/null; for i in 1 2 3; do once $v-speed; done
  shot $v-after; [ $r = 1 ] && prof $v
done; done
sort out/starts.txt | cut -d' ' -f1,2; exit 0
