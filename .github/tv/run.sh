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
adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P; adb logcat -G 16M; start; sleep 20; shot start; tapw '^Принять'; sleep 5
if [ "$V" = v2.7.7 ]; then tapw '^Начать'; tapw '^Продолжить'; tapw '^Новый профиль'; sleep 3; k 20 20 20 20 20 20; sleep 2; tapw '^Создать профиль'; sleep 3; shot chooser; tapw '^Ввести здесь'
else tapw 'Добавить плейлист'; sleep 2; shot chooser; tapw '^Вручную'; fi; shot form; adb shell settings put secure show_ime_with_hard_keyboard 0
k 20 20 23; sleep 2; adb shell input text 'http://10.0.2.2:8000/pl.m3u'; sleep 2; shot typed; k 66; sleep 1; adb shell dumpsys input_method | grep -q 'mInputShown=true' && k 4
tap 'Начать импорт'; sleep 3; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml | grep -q 'Начать импорт' && { k 20 20 20 20 23; }; sleep 15; shot imported; tap '^Продолжить'; sleep 6; tap 'Больше не напоминать'; sleep 2; shot live
adb shell pidof $P || { echo dead; adb logcat -d | tail -400 > out/log.txt; exit 1; }
adb logcat -c
# the preview, full screen and back
k 20; sleep 6; shot row; k 23; sleep 8; shot ok1
rec trans 40; k 23; sleep 6; k 4; sleep 6; k 23; sleep 6; k 4; sleep 6; got trans; shot trans
k 23; sleep 8; shot full; k 4; sleep 3; shot back
# switching channels on full screen
k 23; sleep 8; shot full2; rec zap 45; for i in 1 2 3 4 5; do k 19; sleep 6; done; got zap; shot zap; k 4; sleep 4
adb logcat -d > out/log-play.txt; cp w/srv.log out/
# the list: how even it runs, then memory
adb shell dumpsys gfxinfo $P reset >/dev/null; for r in 1 2 3; do for i in $(seq 25); do adb shell input keyevent 20; done; sleep 2; adb shell dumpsys gfxinfo $P | grep -E 'Total frames|Janky|50th|90th|95th|99th' | tr -s ' \n' ' ' | sed "s/^/list $r: /"; echo; adb shell dumpsys gfxinfo $P reset >/dev/null; for i in $(seq 25); do adb shell input keyevent 19; done; sleep 1; adb shell dumpsys gfxinfo $P reset > /dev/null; done | tee -a out/numbers.txt
sleep 5; adb shell dumpsys meminfo $P | grep -E 'TOTAL|Native Heap|Dalvik Heap|Graphics' | tee -a out/numbers.txt; shot list
# cold start
for i in 1 2 3 4 5 6; do adb shell am force-stop $P; sleep 4; C=$(adb shell cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER $P | tail -1 | tr -d '\r'); adb shell am start -W -n $C | grep -E 'TotalTime' | sed "s/^/start $i: /" | tee -a out/numbers.txt; sleep 14; done; shot cold
# the same switching with a playlist that allows two connections: the next channel is held ready
if [ "$V" = new ]; then
  adb shell am force-stop $P; adb root; sleep 3; adb wait-for-device; D=/data/data/$P/databases; mkdir -p db
  for f in owntv.db owntv.db-wal owntv.db-shm; do adb pull -q $D/$f db/ >/dev/null 2>&1; done
  python3 -c "import sqlite3;c=sqlite3.connect('db/owntv.db');c.execute('update sources set maxConnections=2');c.commit();print(c.execute('select id,maxConnections from sources').fetchall());c.execute('pragma wal_checkpoint(truncate)');c.close()"
  O=$(adb shell stat -c %U:%G $D/owntv.db | tr -d '\r'); adb push -q db/owntv.db $D/owntv.db >/dev/null; adb shell "rm -f $D/owntv.db-wal $D/owntv.db-shm; chown $O $D/owntv.db; restorecon $D/owntv.db"
  adb logcat -c; start; sleep 15; shot two; k 20; sleep 6; k 23; sleep 8; shot two-full
  rec zap2 45; for i in 1 2 3 4 5; do k 19; sleep 6; done; got zap2; shot zap2; k 4; sleep 4; adb logcat -d > out/log-two.txt; cp w/srv.log out/
fi
# a large playlist picked as a file: how long the window stays after the channels are in
if [ "$V" != v2.7.7 ]; then
  python3 -c "
n=20000;v=30000
with open('big.m3u','w') as f:
    f.write('#EXTM3U\\n')
    for i in range(n): f.write(f'#EXTINF:-1 tvg-id=\"c{i}\" group-title=\"G{i%60}\",Channel {i}\\nhttp://10.0.2.2:8000/live/{i%600}.ts\\n')
    for i in range(v): f.write(f'#EXTINF:-1 group-title=\"Films {i%40}\",Film {i} (2020)\\nhttp://10.0.2.2:8000/movie/{i}.mkv\\n')
"
  adb shell am force-stop $P; adb shell pm clear $P; adb push big.m3u /sdcard/Download/big.m3u; adb shell pm grant $P android.permission.READ_EXTERNAL_STORAGE; adb logcat -c; start; sleep 12
  tapw '^Принять'; sleep 5; tapw 'Добавить плейлист'; sleep 2; tapw '^Вручную'; k 20 20 23; sleep 2; adb shell input text '/sdcard/Download/big.m3u'; sleep 2; k 66; sleep 1; adb shell dumpsys input_method | grep -q 'mInputShown=true' && k 4
  shot file-form; tap 'Начать импорт'; for i in $(seq 60); do adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; T=$(adb shell date +%H:%M:%S | tr -d '\r'); adb exec-out cat /sdcard/u.xml > u.xml; X=$(python3 -c "
import re;s=open('u.xml',encoding='utf8',errors='ignore').read();print(' | '.join(t for t in re.findall(r' text=\"([^\"]+)\"',s) if not t.isdigit())[:150])"); echo "file $T $X" | tee -a out/numbers.txt; grep -q 'Всё готово' u.xml && break; sleep 1; done
  shot file-done; tapw '^Продолжить'; sleep 5; shot file-live; adb logcat -d > out/log-file.txt; grep -aE 'M3U phase|sync end|sync wrapper|userData relink|Restored|attached guide|CatalogSync' out/log-file.txt | cut -c1-200 | tee -a out/numbers.txt
fi
adb logcat -d -b crash > out/crash.txt; adb logcat -d | tail -3000 > out/log.txt; grep -q "$P" out/crash.txt && { head -40 out/crash.txt; exit 3; }; grep "ANR in $P" out/log.txt out/log-play.txt && exit 4
cat out/numbers.txt out/motion.txt; exit 0
