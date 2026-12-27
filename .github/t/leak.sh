# smoke.sh <часть>: main | noview. Приложение ставится чистым, дальше только пульт.
set -u; LIST=http://10.0.2.2:8000/pl3.m3u; ENG=$1; APK=new; case $1 in eng-*) ENG=$(echo $1 | cut -d- -f2); APK=new; LIST=http://10.0.2.2:8000/pl5.m3u;; pair-*) ENG=$(echo $1 | cut -d- -f2); APK=p21; LIST=http://10.0.2.2:8000/pl5.m3u;; zap-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl5.m3u;; long-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl4.m3u;; slow-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl3.m3u;; esac; [[ $1 = *look ]] && LIST=http://10.0.2.2:8000/pl2.m3u; [ $1 = zab ] && LIST=https://raw.githubusercontent.com/CrocoUser/zabava-project/refs/heads/main/zabava-full.m3u; P=uz.skmate.iptv; PART=$1; mkdir -p out; n=0; bad=0
dump(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml 2>/dev/null; grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | sort -u; }
read_(){ adb exec-out screencap -p > r.png; tesseract r.png - -l rus+eng --psm 11 2>/dev/null | grep -v '^ *$' > u.txt; }
# SkMate Lite на экране: в обычном SkMate есть заголовок «Ваши каналы» и «Поиск: Все каналы»
lite_(){ grep -qE "Удержание ОК|Меню канала|Список каналов|Все каналы" u.txt && ! grep -q "Ваши каналы" u.txt; }
seen_(){ local what=$1 re=$2 t=${3:-6}; for i in $(seq $t); do read_; grep -qiE "$re" u.txt && { case "$re" in *"Список каналов"*) lite_;; esac; } && { echo "  ok   $what"; shot "$what"; return 0; }; done; bad=$((bad+1)); echo "  FAIL $what | $(head -c 400 u.txt | tr '\n' '|')"; shot "FAIL-$what"; }
shot(){ n=$((n+1)); adb exec-out screencap -p > out/$(printf %02d $n)-$1.png; }
k(){ [ "$1" = --longpress ] && { adb shell input keyevent --longpress $2; return; }; for x in "$@"; do adb shell input keyevent $x; sleep 0.6; done; }
until_(){ local what=$1 re=$2 t=${3:-8}; for i in $(seq $t); do dump > u.txt; grep -qE "$re" u.txt && { echo "  ok   $what"; shot "$what"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $what | $(head -c 500 u.txt | tr '\n' '|')"; shot "FAIL-$what"; return 1; }
tap(){ dump >/dev/null; local xy=$(python3 - "$1" <<'Q'
import re,sys
for t in re.findall(r'<node [^>]*>',open('u.xml',encoding='utf8',errors='ignore').read()):
    a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
    if re.search(sys.argv[1],a,re.I):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',t)[1]))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
Q
); echo "  tap $1 -> ${xy:-none}"; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }
start(){ for i in 1 2 3 4 5 6 7 8; do adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p $P >/dev/null 2>&1 || true; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 4; adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | grep -q $P && return 0; sleep 5; done; echo "  FAIL приложение не запустилось"; bad=$((bad+1)); }
popups(){ for i in 1 2 3; do dump > u.txt; if grep -qE 'Больше не напоминать|not remind' u.txt; then tap 'Больше не напоминать|not remind'; elif grep -qE '^Позже$|^Later$' u.txt; then tap '^Позже|^Later'; else return 0; fi; sleep 1; done; }
gear(){ local y; for y in 693 766; do adb shell input tap 45 $y; sleep 3; dump > u.txt; grep -qE 'Вид экрана|Screen layout' u.txt && return 0; k 4; sleep 2; k 21 21; done; }
seen(){ local re=$2; for i in $(seq 15); do tail -1 seen.txt | grep -qE "$re" && { echo "  ok   $1"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $1 | $(tail -2 seen.txt)"; }
frames(){ adb exec-out screencap -p > a.png; sleep 1; adb exec-out screencap -p > b.png; cmp -s a.png b.png && { bad=$((bad+1)); echo "  FAIL $1: картинка стоит"; } || echo "  ok   $1: картинка идёт"; }
timeout 300 adb wait-for-device; for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; ok=0; for i in $(seq $([ "$(adb shell getprop ro.build.version.sdk | tr -d "\r")" = 24 ] && echo 8 || echo 60)); do if [ "$(adb shell getprop persist.sys.locale | tr -d '\r')" = ru-RU ] && adb shell pm path android 2>/dev/null | grep -q package && adb shell dumpsys window 2>/dev/null | grep -q mCurrentFocus; then ok=$((ok+1)); else ok=0; fi; [ $ok -ge 8 ] && break; sleep 3; done; echo "система спокойна: $ok"
adb shell dumpsys webviewupdate | head -8; adb shell pm list packages | grep -i webview
[ $PART = noview ] && for w in com.google.android.webview com.android.webview com.android.chrome; do adb shell pm uninstall --user 0 $w; adb shell pm disable-user --user 0 $w; done; [ $PART = noview ] && { adb root; sleep 3; adb wait-for-device; adb shell pm list packages | grep -iE "webview|chrome"; }
FIRST=f/old.apk; [[ $PART = eng-* ]] && echo off > engmode
for i in 1 2 3 4 5 6; do { adb install -r -g $FIRST || adb install -r $FIRST; } && break; sleep 10; done; adb shell pm path $P | grep -q package || { echo "нет приложения"; exit 1; }; adb root >/dev/null; sleep 4; adb wait-for-device; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r'); adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><string name=\"mode\">TV</string></map>' > /data/data/$P/shared_prefs/device_mode.xml; chown -R $U:$U /data/data/$P/shared_prefs; chmod 771 /data/data/$P/shared_prefs; chmod 660 /data/data/$P/shared_prefs/device_mode.xml; restorecon -R /data/data/$P/shared_prefs; cat /data/data/$P/shared_prefs/device_mode.xml"
adb logcat -c; start; sleep 8
for i in $(seq 8); do dump | grep -q 'Принять\|Accept\|Agree' && break; sleep 2; done; shot first
tap '^Принять|^Accept|^Agree'; sleep 2; tap 'Добавить плейлист|Add playlist'; dump | grep -qE 'Вручную|Manual' || { sleep 3; tap 'Добавить плейлист|Add playlist'; }; tap '^Вручную|^Manual'
adb shell settings put secure show_ime_with_hard_keyboard 1; k 20 20 23; sleep 2; adb shell input text $LIST; sleep 1; k 66; sleep 1; adb shell dumpsys input_method | grep -q 'mInputShown=true' && k 4
tap 'Начать импорт|Start import'; sleep 2; dump | grep -qE 'Начать импорт|Start import' && k 20 20 20 20 23; sleep 8; shot imported; tap '^Продолжить|^Continue'; sleep 4; tap 'Больше не напоминать|not remind'; popups; W='Канал 1'; [ $PART = zab ] && { W='Первый'; sleep 40; }; until_ skmate "$W" 40

TAG=OwnTV-LivePreviewEngine
W0="engine: tune"; plays(){ adb logcat -d -s $TAG:I | grep -c "$W0"; }
open_(){ local a=0 i; sleep 2; [ $(plays) -gt 0 ] && return 0; for i in 1 2 3; do k 23; sleep 3; [ $(plays) -gt $a ] && return 0; done; bad=$((bad+1)); echo "  FAIL канал не открылся"; }
lg(){ adb logcat -d -v time -s $TAG:I | sed 's/^[0-9-]* //' ; }
wp(){ echo "$2" > wp.xml; local f=/data/data/$P/shared_prefs/$1.xml; adb push wp.xml $f >/dev/null; adb shell "chown $U:$U $f; chmod 660 $f; restorecon $f"; }
# The system player, one channel after another: what stays in the app after every twenty.
adb shell am force-stop $P
# My build has its own signature: the app is put in anew and its data given back.
case $PART in old*) adb install -r f/new.apk || exit 1;; *) adb shell "tar -C /data/data/$P -cf /data/local/tmp/d.tar --exclude=./lib --exclude=./cache --exclude=./code_cache ."; adb uninstall $P; adb install f/mine.apk || exit 1; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r'); adb shell "tar -C /data/data/$P -xf /data/local/tmp/d.tar; chown -R $U:$U /data/data/$P; restorecon -R /data/data/$P";; esac
adb shell dumpsys package $P | grep versionName;  wp live_player '<map><string name="choice">SYSTEM</string></map>'; adb logcat -G 8M; adb logcat -c; start; sleep 14; popups; until_ again "$W" 20
tap '^Канал 1 '; open_; k 23; sleep 6; shot full
adb logcat -d | grep -q 'system player: opening' || { echo 'FAIL no player'; adb logcat -d > out/log.txt; exit 1; }
pid(){ adb shell pidof $P | tr -d '\r'; }
what(){ local p=$(pid); adb shell "cat /proc/$p/smaps" | tr -d '\r' > smaps.txt; adb shell "ls -l /proc/$p/fd" | tr -d '\r' > fd.txt; cp smaps.txt "out/smaps-$1.txt"; cp fd.txt "out/fd-$1.txt"
python3 - "$1" "$(adb logcat -d | grep -c 'setting surface generation')" "$(adb shell dumpsys meminfo $P | grep -E 'TOTAL|Ashmem|Native Heap|Unknown|Other dev' | tr -s ' ' | cut -c1-40 | tr '\n' ';' | tr -d '\r')" <<'Q'
import re,sys,collections
c=collections.Counter(); m=collections.Counter(); name=None
for l in open('smaps.txt',errors='ignore'):
    a=re.match(r'([0-9a-f]+)-([0-9a-f]+) \S+ \S+ \S+ (\d+)\s*(.*)',l)
    if a: name=(re.sub(r'\d+','#',a[4]) or 'anon', (int(a[2],16)-int(a[1],16))//1024)
    elif l.startswith('Pss:') and name:
        k=int(l.split()[1]); 
        if 'ashmem' in name[0] or 'dmabuf' in name[0] or 'memfd' in name[0] or 'anon_inode' in name[0]: c[name]+=1; m[name]+=k
f=collections.Counter(re.sub(r'\d+','#',l.split('-> ')[1].strip()) for l in open('fd.txt',errors='ignore') if '-> ' in l)
print('##',sys.argv[1],'codecs',sys.argv[2],'|',sys.argv[3])
for k,v in m.most_common(9): print('   %6d KB pss %4d x %6d KB %s'%(v,c[k],k[1],k[0]))
print('   fd',sum(f.values()),dict(f.most_common(9)))
Q
}
gc(){ adb shell "kill -10 $(pid)"; sleep 4; adb shell "kill -10 $(pid)"; sleep 4; }
back(){ adb shell dumpsys window | grep -q mShowingLockscreen=true && k 82; sleep 6; adb shell dumpsys window | grep mCurrentFocus; }
[[ $PART = *look ]] && { chips(){ dump | grep -E 'FPS|кадр|Передача' | tr '\n' '|'; echo; }
sleep 8; k 23; sleep 1; k 19; sleep 1; shot up; adb shell input keyevent 21 21 21; shot left3
adb shell input keyevent $(printf '21 %.0s' $(seq 50)); shot left50; sleep 14; shot rest; k 23; sleep 1; shot okafter; k 19; sleep 1; shot upafter; sleep 8; shot before
k 3; sleep 9; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 1; for i in 1 2 3 4 5 6; do shot back$i; done
adb logcat -d > out/log.txt; adb logcat -d | grep -E 'utc=|offset=|let go|picture ready' | cut -c1-200 | tail -8; exit 0; }
gc; what start
[ $PART = zap ] && { for r in 1 2 3; do for i in $(seq 20); do adb shell input keyevent 166; sleep 3.2; done; what "$((r*20))"; done; adb logcat -d > out/log.txt; adb logcat -d -s OwnTV-LivePreviewEngine:I | grep -oE 'first frame after [0-9]+' | awk '{print $4}' | sort -n | awk '{a[NR]=$1} END{print "первый кадр, половина:",a[int(NR/2)],"мс, всего",NR}'; exit 0; }
for r in $(seq 12); do
case $PART in
 *sleep) k 223; sleep 9; k 224; back;;
 *home) k 3; sleep 9; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; back;;
 *mini) k 4; sleep 7; k 23; sleep 7;;
esac
[ $((r%4)) = 0 ] && { what $r; shot r$r; }; done
gc; what gc; adb logcat -d > out/log.txt; adb logcat -d | grep -cE 'connecting to surface.*reason connectToSurface$'; adb logcat -d | grep -E 'let go|picture ready' | tail -4
echo done; exit 0
