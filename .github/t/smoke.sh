# smoke.sh <часть>: main | noview. Приложение ставится чистым, дальше только пульт.
set -u; P=uz.skmate.iptv; PART=$1; mkdir -p out; n=0; bad=0
dump(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml 2>/dev/null; grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | sort -u; }
shot(){ n=$((n+1)); adb exec-out screencap -p > out/$(printf %02d $n)-$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.6; done; }
until_(){ local what=$1 re=$2 t=${3:-8}; for i in $(seq $t); do dump > u.txt; grep -qE "$re" u.txt && { echo "  ok   $what"; shot "$what"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $what | $(head -c 500 u.txt | tr '\n' '|')"; shot "FAIL-$what"; return 1; }
tap(){ dump >/dev/null; local xy=$(python3 - "$1" <<'Q'
import re,sys
for t in re.findall(r'<node [^>]*>',open('u.xml',encoding='utf8',errors='ignore').read()):
    a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
    if re.search(sys.argv[1],a,re.I):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',t)[1]))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
Q
); echo "  tap $1 -> ${xy:-none}"; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }
start(){ adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; }
seen(){ local re=$2; for i in $(seq 15); do tail -1 seen.txt | grep -qE "$re" && { echo "  ok   $1"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $1 | $(tail -2 seen.txt)"; }
frames(){ adb exec-out screencap -p > a.png; sleep 1; adb exec-out screencap -p > b.png; cmp -s a.png b.png && { bad=$((bad+1)); echo "  FAIL $1: картинка стоит"; } || echo "  ok   $1: картинка идёт"; }
timeout 300 adb wait-for-device; for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 8
adb shell dumpsys webviewupdate | head -8; adb shell pm list packages | grep -i webview
[ $PART = noview ] && for w in com.google.android.webview com.android.webview com.android.chrome; do adb shell pm disable-user --user 0 $w; done
for i in 1 2 3 4 5 6; do adb install -r f/new.apk && break; sleep 10; done; adb shell pm path $P | grep -q package || { echo "нет приложения"; exit 1; }; adb logcat -c; start; sleep 8
for i in $(seq 8); do dump | grep -q 'Принять\|Accept\|Agree' && break; sleep 2; done; shot first
tap '^Принять|^Accept|^Agree'; sleep 2; tap 'Добавить плейлист|Add playlist'; dump | grep -qE 'Вручную|Manual' || { sleep 3; tap 'Добавить плейлист|Add playlist'; }; tap '^Вручную|^Manual'
adb shell settings put secure show_ime_with_hard_keyboard 1; k 20 20 23; sleep 2; adb shell input text 'http://10.0.2.2:8000/pl.m3u'; sleep 1; k 66; sleep 1; adb shell dumpsys input_method | grep -q 'mInputShown=true' && k 4
tap 'Начать импорт|Start import'; sleep 2; dump | grep -qE 'Начать импорт|Start import' && k 20 20 20 20 23; sleep 8; shot imported; tap '^Продолжить|^Continue'; sleep 4; tap 'Больше не напоминать|not remind'; until_ skmate 'Канал 1' 15
# Настройки › Вид экрана › Дизайн
adb shell input tap 45 766; sleep 3; shot settings; for i in 1 2 3 4; do tap '^Вид экрана|Screen layout'; dump > u.txt; grep -qE '^Дизайн' u.txt && break; done; until_ design-row '^Дизайн' 5
for i in 1 2 3; do tap '^Дизайн'; sleep 1; dump > u.txt; grep -qE '^DRM|Категория: Все|не открылся' u.txt && break; [ $PART = noview ] && [ $i = 2 ] && break; done; shot design-set
for i in 1 2 3 4; do dump > u.txt; grep -qE 'Категория: Все' u.txt && break; [ $PART = noview ] && break; k 4; sleep 1; done
if [ $PART = noview ]; then
  k 4 4; sleep 3; until_ back-to-skmate 'Канал 1' 10; adb shell pidof $P >/dev/null || { bad=$((bad+1)); echo "  FAIL нет процесса"; }
else
  until_ drm-list 'Категория: Все' 12; k 20 20 20 23; seen "канал открыт" '/live/3\.'; sleep 4; shot info; frames "канал 4"
  k 23; until_ list-over 'Каналы|Канал 4' ; adb shell input keyevent --longpress 23; until_ favourite 'избранн' 5
  k 21; until_ categories 'Категории'; k 4; k 4; sleep 1; k 183; until_ programme 'Программа|Новости'; k 19 19 23; seen "архив открыт" 'utc='; sleep 3; shot archive; frames "архив"
  k 184; until_ records 'архив|Записи'; k 4; k 185; until_ menu 'Все настройки SkMate|Меню'
  tap 'Все настройки SkMate'; k 4; sleep 1; shot after-tap; k 185; until_ menu2 'Меню'
  for i in $(seq 24); do k 20; done; shot menu-end
  adb shell am force-stop $P; start; sleep 3; until_ restart 'Канал 4|Категория' 20; seen "после перезапуска играет" '/live/3\.'; frames "после перезапуска"
  k 185; until_ menu3 'Дизайн SkMate' 6; for i in $(seq 24); do dump > u.txt; python3 - <<'Q' && break
import re,sys
s=open('u.xml',encoding='utf8',errors='ignore').read(); m=[t for t in re.findall(r'<node [^>]*>',s) if 'Дизайн SkMate' in t]
sys.exit(0 if m and ('selected="true"' in m[0] or 'focused="true"' in m[0]) else 1)
Q
  k 20; done; shot leave-pick; k 23; sleep 3; until_ left 'Канал 4|Программа' 8; frames "в SkMate"
fi
adb logcat -d -b crash > out/crash.txt; adb logcat -d | grep -iE 'DrmDesign|chromium|AndroidRuntime|ANR in|FATAL' | tail -200 > out/log.txt; grep -E 'DrmDesign|Uncaught' out/log.txt | tail
grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=$((bad+1)); }; grep "ANR in $P" out/log.txt && bad=$((bad+1)); cp seen.txt out/; echo "bad=$bad"; exit $bad
