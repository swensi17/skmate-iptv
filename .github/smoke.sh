set -u; command -v adb || exit 9
P=uz.skmate.iptv; mkdir -p out; n=0; bad=0
shot(){ n=$((n+1)); adb exec-out screencap -p > out/$(printf %02d $n)-$1.png; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml 2>/dev/null | grep -oE '(text|content-desc)="[^"]+"' | cut -d'"' -f2 | sort -u | head -90 > out/$(printf %02d $n)-$1.txt; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 1; done; }
# tap the first element whose text matches
tap(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml; local xy=$(python3 - "$1" <<'P'
import re,sys
s=open('u.xml',encoding='utf8',errors='ignore').read()
for t in re.findall(r'<node [^>]*>',s):
    a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
    if re.search(sys.argv[1],a,re.I):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',t)[1]))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
P
); echo "tap $1 -> ${xy:-none}"; [ -n "$xy" ] && adb shell input tap $xy; sleep 3; }
start(){ adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 | tail -1; }
alive(){ local i=$(adb shell pidof $P | tr -d "\r"); echo "$1 pid=$i"; [ -n "$i" ] || bad=1; }
timeout 400 adb wait-for-device; for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15
adb install f/*2.9.18*.apk; start; sleep 25; shot old; alive old
# the first run on the old version, so that the update meets a real profile, playlist and settings
for r in 1 2 3 4 5 6; do tap 'accept|agree|continue|start|next|SkMate playlist|принять|далее|начать|продолжить|плейлист SkMate'; shot wiz$r; done
sleep 30; shot oldlive
adb install -r f/new.apk; adb shell dumpsys package $P | grep versionName; adb logcat -c; start; sleep 35; shot new; alive new
k 23; sleep 12; shot play; alive play
k 21; sleep 3; shot left1; k 21; sleep 2; shot left2; k 21; sleep 2; shot left3; k 4; k 4; sleep 2; shot backed
tap '^(settings|настройки)'; shot settings; alive settings; k 20 20 20; shot settings2
tap 'recording|запис'; shot rec; k 20 20 23; sleep 2; shot rec2; k 4 4 4; sleep 2; shot after; alive after
k 223; sleep 6; alive asleep; k 224; sleep 8; shot woke; k 3; sleep 4; start; sleep 8; shot back; alive back
adb logcat -d -b crash > out/crash.txt; adb logcat -d | grep -iE 'AndroidRuntime|ANR in|FATAL|uz.skmate' | tail -300 > out/log.txt
adb shell dumpsys package $P | grep -q "versionName=2.9.19" || bad=2
grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=3; }
grep "ANR in $P" out/log.txt && bad=4
echo "bad=$bad"; exit $bad
