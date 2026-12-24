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
V=2.9.18; adb install f/*2.9.18*.apk; start; sleep 20; tap '^Принять'; sleep 5; tap 'Добавить плейлист'; grep -q 'Вручную' u.xml || { sleep 5; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -q 'Вручную' || tap 'Добавить плейлист'; }; shot chooser
tap '^Вручную'; shot form;
kb(){ adb shell dumpsys input_method | grep -m1 -oE 'mInputShown=(true|false)'; }
adb shell settings put secure show_ime_with_hard_keyboard 1
k 20 20; shot down; k 23; sleep 3; kb; shot kb; adb shell input text 'http://10.0.2.2:8000/pl.m3u'; sleep 2; shot typed; k 66; sleep 2; kb; [ "$(kb)" = mInputShown=true ] && k 4; sleep 1; shot typed2
tap 'Начать импорт'; sleep 3; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -q 'Начать импорт' && { k 20 20 20 20 23; }; sleep 15; shot imported; tap '^Продолжить'; sleep 6; shot live0; tap 'Больше не напоминать'; sleep 2; shot live1; cat w/srv.log | tail -5
if [ "$1" = new ]; then V=2.9.19; adb install -r f/new.apk; adb logcat -c; start; sleep 30; shot updated; fi; alive ready
tap 'Больше не напоминать'; shot live2
gear(){ k 21 21; sleep 1; shot rail; k 20 20 20 20 20 20; shot gear; k 23; sleep 4; shot settings; }
if [ "${2#set}" != "$2" ]; then
  k 20; k 82; sleep 2; shot menu1; tap '^Записать'; sleep 15; shot recording; k 20 19; k 82; sleep 2; shot menu2; tap '^Остановить запись'; sleep 4; shot stopped; k 82; sleep 2; tap '^Записи'; sleep 3; shot recs; alive recs; k 23; sleep 8; shot recplay; k 4; sleep 3; shot recback; k 4; sleep 3; shot b0
  gear; k 20 20 20 20 20 20 20 20 20 20; shot below; tap 'Мультиэкран и запись'; shot multi; tap '^Записи[|]'; sleep 2; shot recs2; alive recs2; k 20 23; sleep 10; shot recplay2; k 4; sleep 3; shot recback2; k 4; sleep 2; shot recsback; k 4; k 4; sleep 2; shot b1; alive after
else
  k 23; sleep 12; shot ok1; k 23; sleep 12; shot full; alive full; k 21; sleep 3; shot panel; k 20 20 23; sleep 12; shot next; k 4; sleep 3; shot back1; k 4; sleep 4; shot back2; adb logcat -d | grep -iE 'preview|exoplayer|MediaCodec|mpv|surface' | tail -150 > out/prev.txt; k 23; sleep 10; shot again; k 4; sleep 10; shot back3; gear; k 20 20 20; shot settings2; k 4 4; sleep 2; shot b1; alive after
fi
start; sleep 6; k 22 22; shot right; k 82; sleep 2; shot menu; k 4
k 223; sleep 6; alive asleep; k 224; sleep 8; shot woke; k 3; sleep 4; start; sleep 8; shot back; alive back
adb logcat -d -b crash > out/crash.txt; adb logcat -d | grep -iE 'AndroidRuntime|ANR in|FATAL|uz.skmate' | tail -300 > out/log.txt
adb shell dumpsys package $P | grep -q "versionName=$V" || bad=2
grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=3; }
grep "ANR in $P" out/log.txt && bad=4
echo "bad=$bad"; exit $bad
