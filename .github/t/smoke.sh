# smoke.sh <часть>: main | noview. Приложение ставится чистым, дальше только пульт.
export LC_ALL=C.UTF-8; set -u; P=uz.skmate.iptv; PART=$1; mkdir -p out; n=0; bad=0
adb(){ local t=90; case ${1:-} in install) t=240;; wait-for-device) t=300;; esac; timeout $t adb "$@"; } # зависший adb не держит сценарий
dump(){ adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml 2>/dev/null; grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | sort -u; }
read_(){ adb exec-out screencap -p > r.png; tesseract r.png - -l rus+eng --psm 11 2>/dev/null | grep -v '^ *$' > u.txt; }
seen_(){ local what=$1 re=$2 t=${3:-6}; for i in $(seq $t); do read_; grep -qiE "$re" u.txt && { echo "  ok   $what"; shot "$what"; return 0; }; done; bad=$((bad+1)); echo "  FAIL $what | $(head -c 400 u.txt | tr '\n' '|')"; shot "FAIL-$what"; }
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
quiet(){ for i in $(seq 15); do adb logcat -c; [ "$(adb logcat -d -s DrmDesign | grep -c 'DrmDesign:')" = 0 ] && return 0; sleep 1; done; echo '  журнал не очистился'; }
four(){ local re='(^| )(Кан|Kan|К?[аa]н[аa])\w* ?4( |$)'; grep -qE "$re" u.txt && return 0; ffmpeg -loglevel error -y -i r.png -vf negate,format=gray,scale=2880:-1 r2.png; tesseract r2.png - -l rus+eng --psm 11 2>/dev/null >> u.txt; grep -qE "$re" u.txt; } # выделенную строку распознаёт только на обращённом снимке
start(){ for i in 1 2 3 4 5 6 7 8; do adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p $P >/dev/null 2>&1 || true; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 4; adb shell dumpsys window | grep -E "mCurrentFocus|mFocusedApp" | grep -q $P && return 0; sleep 5; done; echo "  FAIL приложение не запустилось"; bad=$((bad+1)); }
popups(){ for i in 1 2 3; do dump > u.txt; if grep -qE 'Больше не напоминать|not remind' u.txt; then tap 'Больше не напоминать|not remind'; elif grep -qE '^Позже$|^Later$' u.txt; then tap '^Позже|^Later'; else return 0; fi; sleep 1; done; }
gear(){ dump > u.txt; if grep -qE '^(Настройки|Settings)$' u.txt; then tap '^(Настройки|Settings)[|]|[|](Настройки|Settings)$'; else for y in 693 766; do adb shell input tap 45 $y; sleep 3; dump | grep -qE 'Вид экрана|Screen layout' && return 0; done; fi; } # пока плейлист разбирается, в полосе есть «Фильмы» и «Сериалы», шестерёнка ниже
seen(){ local re=$2; for i in $(seq 15); do tail -1 seen.txt | grep -qE "$re" && { echo "  ok   $1"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $1 | $(tail -2 seen.txt)"; }
frames(){ adb exec-out screencap -p > a.png; sleep 1; adb exec-out screencap -p > b.png; cmp -s a.png b.png && { bad=$((bad+1)); echo "  FAIL $1: картинка стоит"; } || echo "  ok   $1: картинка идёт"; }
adb wait-for-device; for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; ok=0; for i in $(seq 60); do if [ "$(adb shell getprop persist.sys.locale | tr -d '\r')" = ru-RU ] && adb shell pm path android 2>/dev/null | grep -q package && adb shell dumpsys window 2>/dev/null | grep -q mCurrentFocus; then ok=$((ok+1)); else ok=0; fi; [ $ok -ge 8 ] && break; sleep 3; done; echo "система спокойна: $ok"
adb shell dumpsys webviewupdate | head -8; adb shell pm list packages | grep -i webview
[ $PART = noview ] && for w in com.google.android.webview com.android.webview com.android.chrome; do adb shell pm uninstall --user 0 $w; adb shell pm disable-user --user 0 $w; done; [ $PART = noview ] && { adb root; sleep 3; adb wait-for-device; adb shell pm list packages | grep -iE "webview|chrome"; }
FIRST=f/old.apk
for i in 1 2 3 4 5 6; do adb logcat -G 16M; adb install -r $FIRST && break; sleep 10; done; adb shell pm path $P | grep -q package || { echo "нет приложения"; exit 1; }; adb root >/dev/null; sleep 4; adb wait-for-device;
first(){
U=$(adb shell stat -c %u /data/data/$P | tr -d '\r'); adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><string name=\"mode\">TV</string></map>' > /data/data/$P/shared_prefs/device_mode.xml; chown -R $U:$U /data/data/$P/shared_prefs; chmod 771 /data/data/$P/shared_prefs; chmod 660 /data/data/$P/shared_prefs/device_mode.xml; restorecon -R /data/data/$P/shared_prefs; cat /data/data/$P/shared_prefs/device_mode.xml"
adb logcat -c; start; sleep 8
for i in $(seq 8); do dump | grep -q 'Принять\|Accept\|Agree' && break; sleep 2; done; shot first
tap '^Принять|^Accept|^Agree'; sleep 2; tap 'Добавить плейлист|Add playlist'; dump | grep -qE 'Вручную|Manual' || { sleep 3; tap 'Добавить плейлист|Add playlist'; }; tap '^Вручную|^Manual'
adb shell settings put secure show_ime_with_hard_keyboard 1; k 20 20 23; sleep 2; adb shell input text 'http://10.0.2.2:8000/pl.m3u'; sleep 1; k 66; sleep 1; adb shell dumpsys input_method | grep -q 'mInputShown=true' && k 4
tap 'Начать импорт|Start import'; sleep 2; dump | grep -qE 'Начать импорт|Start import' && k 20 20 20 20 23; sleep 8; shot imported; tap '^Продолжить|^Continue'; sleep 4; tap 'Больше не напоминать|not remind'; popups; until_ skmate 'Канал 1' 15
}
for try in 1 2 3; do first; grep -q 'Канал 1' u.txt && break; echo "  первый запуск заново, попытка $try"; bad=0; adb shell am force-stop $P; adb shell pm clear $P; adb shell input keyevent 3; sleep 20; done
if [ $PART = update ]; then
  adb install -r f/prev.apk && start; sleep 14; popups; sleep 6; popups; until_ prev 'Канал 1' 15; adb shell dumpsys package $P | grep versionName
  tap '^Канал 3'; sleep 2; shot old-list; adb shell dumpsys package $P | grep versionName; adb install -r f/new.apk || { bad=$((bad+1)); echo "  FAIL обновление не встало"; }
  adb shell dumpsys package $P | grep -q "versionName=2.9.24" && echo "  ok   версия 2.9.24" || { bad=$((bad+1)); echo "  FAIL версия"; }
  adb logcat -c; start; sleep 12; popups; until_ after-update 'Канал [1-5]' 20; k 20 20; k 23; sleep 6; k 23; seen "канал после обновления" '/live/'; sleep 9; shot playing; frames "после обновления"; k 4; sleep 2; shot backed
  adb shell am force-stop $P; start; sleep 10; shot second-start; adb shell pidof $P >/dev/null || { bad=$((bad+1)); echo "  FAIL нет процесса"; }
  adb logcat -d -b crash > out/crash.txt; adb logcat -d | grep -iE 'AndroidRuntime|ANR in|FATAL' | tail -100 > out/log.txt; grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=$((bad+1)); }; grep "ANR in $P" out/log.txt && bad=$((bad+1)); echo "bad=$bad"; exit $bad
fi
APK=${APK:-new}; adb install -r f/$APK.apk; adb logcat -c; start; sleep 14; popups; until_ updated 'Канал 1' 15
# Настройки › Вид экрана › Дизайн
A=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); for i in 1 2 3; do popups; [ $A -ge 31 ] && [ $i = 1 ] || k 21 21; gear; sleep 3; dump | grep -qE 'Вид экрана|Screen layout' && break; k 4; sleep 2; done; shot settings; for i in 1 2 3 4; do tap '^Вид экрана|Screen layout'; dump > u.txt; grep -qE '^Дизайн' u.txt && break; done; until_ design-row '^Дизайн' 5
if [ $PART = mem ] || [ $PART = why ]; then [ $DESIGN = lite ] && { tap '^Дизайн'; sleep 2; [ $APK = new ] && tap '^Lite версия'; sleep 4; }
else
tap '^Дизайн'; sleep 1; dump > u.txt; grep -q 'Обычная версия' u.txt && grep -q 'Lite версия' u.txt && echo '  ok   выбор версии' || { bad=$((bad+1)); echo '  FAIL выбора версии нет'; }; shot design-choice; tap '^Lite версия'; sleep 4; shot design-set
fi
if [ $PART = mem ]; then
  # Память: без видео через минуту, с видео через 1 и 10 минут. DESIGN lite | full, APK new | prev
  read_; shot chosen
  if [ $DESIGN = full ]; then :; fi
  M(){ { echo "### $1"; adb shell dumpsys meminfo $P; for w in $(adb shell ps -A 2>/dev/null | tr -d '\r' | awk '/webview|chrome|sandboxed/{print $2":"$NF}'); do echo "### $1 ${w#*:}"; adb shell dumpsys meminfo ${w%%:*}; done; } > m.txt; cat m.txt >> out/meminfo.txt; shot "$1"; python3 - "$1" <<'Q'
import re,sys
t=open('m.txt',encoding='utf8',errors='ignore').read(); r=[]
for b in t.split('### ')[1:]:
    g=lambda k:(re.search(r'^\s*'+k+r'[: ]\s*(\d+)',b,re.M) or [0,'0'])[1]
    r.append((b.split('\n')[0],{k:round(int(g(k))/1024,1) for k in ('Java Heap','Native Heap','Code','Stack','Graphics','Private Other','System','TOTAL')}))
print('  память',r)
Q
  }
  adb shell am force-stop $P; start; sleep 75; popups; M idle; adb shell ps -A | tail -40 > out/ps.txt
  if [ $DESIGN = lite ]; then k 20 20 20 23; else k 20 20 20 23; sleep 6; k 23; fi; sleep 60; M play1; tail -1 seen.txt | grep -q /live/ && echo '  ok   канал играет' || { bad=$((bad+1)); echo '  FAIL не играет'; }; frames "видео"
  if [ $R != 1 ]; then echo "bad=$bad"; exit $bad; fi; sleep 535; M play10; frames "видео через 10 минут"; echo "bad=$bad"; exit $bad
fi
if [ $PART = tiles ]; then
  # Снимает само устройство: нажатие, затем кадры через 0,3, 1, 3 и 6 секунд
  cat > tl.sh <<'D'
now(){ read u z < /proc/uptime; a=${u%.*}; b=${u#*.}; b=${b#0}; echo $((a * 100 + b)); }
n=$1; shift; for x in "$@"; do input keyevent $x; done; s=$(now)
for t in 30 100 300 600; do w=$((t - $(now) + s)); [ $w -gt 0 ] && sleep $((w / 100)).$(printf %02d $((w % 100))); echo "$n $t на деле $(($(now) - s))"; screencap /data/local/tmp/t-$n-$t.raw; done
D
  adb push tl.sh /data/local/tmp/tl.sh >/dev/null; T(){ adb shell sh /data/local/tmp/tl.sh "$@"; for q in 30 100 300 600; do adb pull /data/local/tmp/t-$1-$q.raw raw.bin >/dev/null; python3 - out/$1-$q.png <<'Q'
import struct,sys,zlib
b=open('raw.bin','rb').read(); w,h,f=struct.unpack('<3I',b[:12]); o=len(b)-w*h*4; r=memoryview(b)[o:]
def c(k,d): return struct.pack('>I',len(d))+k+d+struct.pack('>I',zlib.crc32(k+d))
rows=[]
for y in range(0,h-1,2):
    s=r[y*w*4:(y+1)*w*4].cast('I'); rows.append(b'\0'+s[::2].tobytes())
open(sys.argv[1],'wb').write(b'\x89PNG\r\n\x1a\n'+c(b'IHDR',struct.pack('>IIBBBBB',(w+1)//2,len(rows),8,6,0,0,0))+c(b'IDAT',zlib.compress(b''.join(rows),6))+c(b'IEND',b''))
Q
  done; }
  read_; k 20 20 20 23; seen "канал открыт" '/live/3\.'; sleep 8
  for z in "1920x1080 1.0" "1280x720 1.0" "1024x576 1.3"; do set -- $z; [ $1 = 1920x1080 ] || { adb shell wm size $1; adb shell settings put system font_scale $2; sleep 7; }; k 23; sleep 2
    for r in 1 2 3; do T $1-r$r-menu 185; T $1-r$r-info 4 4 165; k 4; sleep 1; k 23; sleep 2; done; k 4; done
  adb logcat -d -v epoch | gzip > out/full.gz; adb logcat -d -b crash > out/crash.txt; grep -q "$P" out/crash.txt && bad=$((bad+1)); echo "bad=$bad"; exit $bad
fi
if [ $PART = rest ]; then
  # Страница уходит из памяти при нехватке, канал идёт, первая кнопка возвращает её; счётчик подключений у провайдера
  LIST='Список каналов|Меню канала|Все каналы.{1,4}120'; no(){ bad=$((bad+1)); echo "  FAIL $1"; }; yes(){ echo "  ok   $1"; }
  # Смена движка (libVLC теряет кадры на загруженном эмуляторе) открывает канал сама: это плеер, из счёта вычитается и печатается
  eng(){ adb logcat -d -s OwnTV-LivePreviewEngine | grep -cE "$1"; }; moved(){ eng 'moves to the system player|back to libVLC'; }
  opens(){ sleep 1; echo $(($(grep -c ' + ' conn.txt) - $(moved))); }; now_(){ sleep 1; tail -1 conn.txt | cut -d' ' -f3; }; most(){ tail -n +$base conn.txt | awk '{print $3}' | sort -n | tail -1; }
  web(){ adb shell ps -A 2>/dev/null | tr -d '\r' | grep -E 'webview|sandboxed' | grep -v -E 'webview_zygote|zygote' | awk '{print $2}'; }
  M(){ { echo "### $1"; adb shell dumpsys meminfo $P; for w in $(web); do echo "### $1 page"; adb shell dumpsys meminfo $w; done; } > m.txt; cat m.txt >> out/meminfo.txt; echo "  память $1: $(grep -E '^ *TOTAL' m.txt | awk '{printf "%.0f ", $2/1024}')МБ"; }
  log_(){ adb logcat -d -s DrmDesign | grep -c "$1"; }
  put(){ adb shell am send-trim-memory $P RUNNING_LOW; local b=$(log_ 'put away'); for i in $(seq 90); do [ $(log_ 'put away') -gt $1 ] && return 0; sleep 1; done; return 1; }
  read_; k 20 20 20 23; seen "канал открыт" '/live/3\.'; base=$(wc -l < conn.txt); sleep 15; M есть; a=$(opens); echo "  подключений: открыто $a, сейчас $(now_)"; c=0
  adb shell am send-trim-memory $P RUNNING_LOW; sleep 12; [ $(log_ 'put away') = 0 ] && yes "сразу не уходит" || no "ушла раньше минуты"
  for r in 1 2 3; do
    put $c && yes "ушла $r" || no "не ушла $r"; c=$((c+1)); sleep 4; M "нет$r"; frames "без страницы $r"; [ "$(opens)" = "$a" ] && yes "канал не переоткрыт $r" || no "канал переоткрыт $r: $(tail -3 conn.txt)"; [ "$(now_)" = 1 ] || no "подключений $(now_)"
    k 23; seen_ "список вернулся $r" "$LIST"; four && yes "канал 4 в списке" || no "канала 4 нет: $(head -c 300 u.txt | tr '\n' '|')"; cp r.png out/back-$r.png; [ "$(opens)" = "$a" ] && yes "канал тот же $r" || no "канал открыт заново $r: $(tail -3 conn.txt)"; sleep 5; M "снова$r"; k 4; sleep 2
  done
  put $c && yes "ушла для переключения" || no "не ушла"; c=$((c+1)); k 19; seen "следующий канал с пустого места" '/live/(2|4)\.'; sleep 4; [ "$(now_)" = 1 ] && yes "одно подключение" || no "подключений $(now_)"; shot switched
  put $c && yes "ушла для Назад" || no "не ушла"; c=$((c+1)); k 4; seen_ "Назад открыл список" "$LIST"
  # Система убила процесс страницы при открытом списке: Lite остаётся, канал идёт
  a=$(opens); w=$(adb shell ps -A | tr -d '\r' | grep sandboxed | awk '{print $2}' | head -1); if [ -n "$w" ]; then adb shell kill -9 $w; sleep 8; frames "без процесса страницы"; k 23; seen_ "список после гибели страницы" "$LIST"; [ "$(opens)" = "$a" ] && yes "канал не переоткрыт" || no "канал переоткрыт после гибели"; [ $(log_ "own design") = 0 ] && yes "Lite на месте" || no "вышел из Lite"; else echo "  процесса страницы нет (старый WebView)"; fi; k 4; sleep 1
  # Смена дизайна туда и обратно: старое подключение закрывается, больше одного не бывает
  : > mark; at=$(wc -l < conn.txt); for r in 1 2 3; do k 185; seen_ "меню $r" 'Меню'; k 19 19 23; sleep 8; shot "full-$r"; echo "  обычная: сейчас $(now_), открыто всего $(opens)"
    for i in 1 2 3; do popups; k 4; sleep 1; k 21 21; gear; sleep 3; dump | grep -qE 'Вид экрана' && break; k 4; sleep 2; done; for i in 1 2 3 4; do tap '^Вид экрана'; dump > u.txt; grep -qE '^Дизайн' u.txt && break; done; tap '^Дизайн'; sleep 1; tap '^Lite версия'; sleep 8; shot "lite-$r"; echo "  Lite: сейчас $(now_), открыто всего $(opens)"; read_; grep -qE "$LIST" u.txt && { k 23; sleep 6; }; done
  tail -n +$at conn.txt; echo "  больше всего сразу: $(most)"; echo "  плеер сменил движок раз: $(moved)"; [ "$(most)" -le 1 ] && yes "второго подключения не было" || { [ "$(moved)" -gt 0 ] && [ "$(most)" = 2 ] && echo "  второе подключение при смене движка (код плеера)" || no "было $(most) подключения сразу"; }
  # 200 быстрых переключений
  a=$(opens); for i in $(seq 40); do adb shell input keyevent 19 19 19 19 19; done; sleep 12; frames "после 200 переключений"; echo "  открыто за 200 нажатий: $(($(opens) - a)), сейчас $(now_), больше всего $(most)"; [ "$(now_)" = 1 ] && yes "осталось одно" || no "осталось $(now_)"; M "после200"; k 165; shot after200
  cp conn.txt out/; adb logcat -d -v epoch | gzip > out/full.gz; adb logcat -d -s DrmDesign | tail -40
elif [ $PART = why ]; then
  # Из-за чего канал открывается заново: каждый шаг со временем, рядом подключения и журнал плеера. DESIGN lite | full
  T(){ echo "$(date +%s%3N) = $1" >> conn2.txt; adb shell log -t STEP "$1"; }; : > conn2.txt
  if [ $DESIGN = lite ]; then read_; k 20 20 20 23; else k 4; adb shell am force-stop $P; start; sleep 14; popups; k 20 20 20 23; sleep 6; k 23; fi
  T open; sleep 90; shot open; T "ok"; k 23; sleep 15; shot list; T "back"; k 4; sleep 60
  T "trim-low"; adb shell am send-trim-memory $P RUNNING_LOW; sleep 90; shot after-trim; T "ok"; k 23; sleep 15; T "back"; k 4; sleep 60
  T "meminfo"; adb shell dumpsys meminfo $P >/dev/null; sleep 40; T "channel up"; k 4; sleep 7; k 19; sleep 100; T "trim-low"; adb shell am send-trim-memory $P RUNNING_LOW; sleep 60; T "screens"; for i in $(seq 8); do read_; done; sleep 30; T end; sleep 1
  cat conn.txt conn2.txt | sort -n > out/steps.txt; sed -n '/= open/,$p' out/steps.txt; tail -4 conn.txt; adb logcat -d -v epoch > out/logcat.txt; ls -l out/logcat.txt
elif [ $PART = leak ]; then
  # Растёт ли память от выгрузок страницы: те же кнопки и то же время, с нехваткой памяти (cycles) и без неё (calm). Перед замером сборка мусора.
  adb root >/dev/null; sleep 5; adb reverse --list >/dev/null 2>&1
  G(){ local w=$(adb shell pidof $P | tr -d '\r'); adb shell kill -10 $w; sleep 3; adb shell kill -10 $w; sleep 5; adb shell dumpsys meminfo $P > m.txt; { echo "### $1"; cat m.txt; } >> out/meminfo.txt; echo "  $1: всего $(grep -E '^ *TOTAL' m.txt | head -1 | awk '{printf "%.0f", $2/1024}') МБ, $(grep -E 'Java Heap:|Native Heap:|Code:' m.txt | awk '{printf "%s%s ", $1, int($3/1024)}'), $(grep -oE 'WebViews: +[0-9]+' m.txt)"; }
  read_; k 20 20 20 23; seen "канал открыт" '/live/3\.'; sleep 20; G "0"
  for r in 1 2 3 4 5 6; do [ $DESIGN = cycles ] && adb shell am send-trim-memory $P RUNNING_LOW; sleep 85; k 23; sleep 12; k 4; sleep 3; G "$r"; done
  echo "  выгрузок: $(adb logcat -d -s DrmDesign | grep -c 'put away')"; k 19; sleep 20; G "другой канал"
  for r in 1 2 3; do k 185; sleep 4; k 19 19 23; sleep 8; for i in 1 2 3; do popups; k 4; sleep 1; k 21 21; gear; sleep 3; dump | grep -qE 'Вид экрана' && break; k 4; sleep 2; done; for i in 1 2 3 4; do tap '^Вид экрана'; dump > u.txt; grep -qE '^Дизайн' u.txt && break; done; tap '^Дизайн'; sleep 1; tap '^Lite версия'; sleep 10; read_; grep -qE 'Список каналов|Меню канала|Все каналы.{1,4}120' u.txt && { k 23; sleep 6; }; G "смена $r"; shot "design-$r"; done
  adb logcat -d -v epoch | gzip > out/full.gz
elif [ $PART = site ]; then
  # Страница Lite с сайта: берётся, проверяется, ставится со следующего открытия, при сбое сразу встроенная
  no(){ bad=$((bad+1)); echo "  FAIL $1"; }; yes(){ echo "  ok   $1"; }; D=/data/data/$P/no_backup/lite; LIST='Список каналов|Меню канала|Все каналы.{1,4}120'
  L(){ adb logcat -d -s DrmDesign; }; has(){ for i in $(seq ${3:-1}); do L | grep -qE "$2" && { yes "$1"; return 0; }; sleep 1; done; no "$1 | $(L | tail -3 | cut -c1-200 | tr '\n' '|')"; return 1; }
  go(){ adb shell am force-stop $P; for i in $(seq 10); do sleep 1; [ -z "$(adb shell pidof $P | tr -d '\r')" ] && break; done; [ -n "${1:-}" ] && adb shell "[ -f $D/state.json ] && sed 's/\"asked\":[0-9]*/\"asked\":0/' $D/state.json > /data/local/tmp/s && cat /data/local/tmp/s > $D/state.json"; quiet; : > site.txt; start; for i in $(seq 40); do L | grep -q 'up after\|own design' && break; sleep 1; done; L | grep -oE 'up after [0-9]+ ms' | tail -1; }
  asked(){ for i in $(seq 110); do grep -q page.json site.txt && break; sleep 1; done; grep -q page.json site.txt && yes "сайт спрошен" || no "сайт не спрошен"; sleep 5; }
  pub(){ node .github/t/page.mjs site f/test.pem "$@"; }; kept(){ adb shell cat $D/state.json 2>/dev/null; echo; adb shell ls -l $D; }
  list_(){ popups; read_; grep -qE "$LIST" u.txt || k 23; seen_ "$1" "$LIST"; }
  mkdir -p site; go; has "без сайта Lite открыт" 'up after' 5; echo "  ждём запрос без сети"; has "нет ответа: тихо" 'no answer from the site' 110; list_ offline
  nohup node .github/t/site.mjs > /dev/null 2>&1 & sleep 1
  pub 2 good; go ask; L | grep -q 'page 2 of the site$' && no "открыта рано"; [ -s site.txt ] && no "запрос во время открытия" || yes "при открытии сайт не спрашивается"; asked; has "страница 2 сохранена" 'page 2 of the site is kept' 10; cat site.txt; kept
  go; has "страница 2 открыта" 'page 2 of the site$' 5; has "страница 2 готова" 'up after' 5; list_ page2; k 4; sleep 1; k 19; sleep 4; frames "страница 2"; adb logcat -d | grep -oE 'SKMATE (inline|net) [a-z]+' | sort | uniq -c
  adb logcat -d | grep -q 'SKMATE inline shut' && yes "запреты страницы на месте: вставки" || no "вставка сработала"; adb logcat -d | grep -q 'SKMATE net shut' && yes "запреты страницы на месте: сеть" || no "сеть открыта"
  echo "### скорость: вперемешку, скрипт тот же"; off(){ adb shell am force-stop $P; adb shell mv $1 $2; }
  rm -rf site/2; pub 2 plain; off $D $D.x; go ask >/dev/null; asked; sleep 5; for r in $(seq 12); do echo "  с сайта $(go)"; off $D $D.off; echo "  встроенная $(go)"; adb shell am force-stop $P; adb shell rm -rf $D; adb shell mv $D.off $D; done; go; has "после замера снова с сайта" 'page 2 of the site$' 5
  for v in "3 stranger" "4 bridge" "5 damaged" "1 good"; do set -- $v; pub $v; go ask; asked; L | grep -q 'is kept' && no "$v принята" || yes "$v не принята"; adb shell ls $D | tr -d '\r' | tr '\n' ' '; echo; done; set --
  pub 6 good; : > cut; go ask; asked; has "обрыв: ошибка сети" 'no answer from the site' 10; adb shell cat $D/state.json | grep -q '"asked":0' && yes "после обрыва спросит снова" || no "обрыв засчитан за день"; rm -f cut
  go; has "после обрыва прежняя страница 2" 'page 2 of the site$' 5
  pub 6 good; room=$(adb shell df -k /data | tr -d '\r' | tail -1 | awk '{print $4}'); echo "  свободно $((room/1024)) МБ"; adb shell "fallocate -l $(( (room-153600)*1024 )) /data/local/tmp/fill || dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count=$(( (room-153600)/1024 ))" 2>&1 | tail -1
  go ask; adb shell 'i=0; while [ $i -lt 400 ] && [ ! -f /data/local/tmp/stop ]; do i=$((i+1)); dd if=/dev/zero of=/data/local/tmp/fill$i bs=65536; dd if=/dev/zero of=/data/local/tmp/fillb$i bs=4096; sleep 0.3; done' >/dev/null 2>&1 & fl=$!
  sleep 25; adb shell df -k /data | tail -1; asked; has "мало места: страница не записана" 'ENOSPC|No space|could not be kept' 15; adb shell 'touch /data/local/tmp/stop; sleep 1; rm -f /data/local/tmp/fill*'; wait $fl; adb shell 'rm -f /data/local/tmp/fill* /data/local/tmp/stop'; adb shell ls -l $D; adb shell ls $D | grep -q part && no "остался обрывок" || yes "обрывка нет"
  go; has "мало места: прежняя страница 2" 'page 2 of the site$' 5; has "мало места: готова" 'up after' 20; sleep 15; k 4 3; sleep 3; go; list_ after-full
  # Закрыли сразу после открытия: страница исправна и остаётся
  for r in 1 2 3 4; do adb shell am force-stop $P; quiet; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; while read -r l; do case "$l" in *'up after'*) break;; esac; done < <(timeout 60 adb logcat -s DrmDesign 2>/dev/null); adb shell "kill -9 \$(pidof $P)"; sleep 2; done; go; has "закрыта сразу после открытия: страница 2 на месте" 'page 2 of the site$' 5
  pub 7 throws; go ask; asked; has "7 сохранена" 'page 7 of the site is kept' 10; go; has "7 с ошибкой: отказ" 'page 7 of the site is given up' 15; has "7: встроенная готова" 'up after' 20; L; list_ after7; go; L | grep -q 'page 7' && no "7 вернулась" || yes "7 больше не берётся"
  pub 7 good; go ask; asked; L | grep -q 'is kept' && no "7 взята снова" || yes "7 не взята снова"; pub 6 good; go ask; asked; L | grep -q 'is kept' && no "6 взята" || yes "номер не понижается"
  pub 8 silent; go ask; asked; go; has "8 молчит: отказ" 'page 8 of the site is given up: not ready' 15; has "8: встроенная" 'up after' 20; L; list_ after8
  pub 9 late; go ask; asked; go; has "9 открыта" 'up after' 5; k 23; has "9 упала позже: отказ" 'page 9 of the site is given up' 30; L; sleep 6; popups; k 23; seen_ after9 "$LIST"; L | grep -q "own design" && no "вышли из Lite" || yes "Lite на месте"
  pub 10 good; go ask; asked; adb shell am force-stop $P; adb shell "echo zz >> $D/10.js"; go; has "10 испорчена на диске: отказ" 'page 10 of the site is given up: kept page is damaged' 10; has "10: встроенная" 'up after' 20
  pub 11 good; go ask; asked; adb shell am force-stop $P; adb logcat -c; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; while read -r l; do case "$l" in *'page 11 of the site'*) break;; esac; done < <(timeout 60 adb logcat -s DrmDesign 2>/dev/null); adb shell "kill -9 \$(pidof $P)"; sleep 1; L; adb shell cat /data/data/$P/shared_prefs/drm_design.xml; go; has "11 оборвана при открытии: отказ" 'page 11 of the site is given up: cut off' 5; has "11: встроенная" 'up after' 20; list_ after11
  pub 12 good; go ask; asked; go; has "12 открыта после всех отказов" 'page 12 of the site$' 5; list_ page12; kept; cp site.txt out/; adb logcat -d -v epoch | gzip > out/full.gz
elif [ $PART = noview ]; then
  read_; grep -qE 'Меню канала|Все каналы ·' u.txt && { bad=$((bad+1)); echo "  FAIL дизайн открылся без WebView"; }; seen_ back-to-skmate 'Ваши каналы|Настройки'; adb shell pidof $P >/dev/null || { bad=$((bad+1)); echo "  FAIL нет процесса"; }
  adb logcat -d | grep -q "back to the app's own design" && echo "  ok   запись о возврате" || { bad=$((bad+1)); echo "  FAIL нет записи о возврате"; }
else
  for i in 1 2 3 4; do read_; grep -qE 'Список каналов|Меню канала|Все каналы.{1,4}120' u.txt && break; k 4; sleep 2; done
  seen_ drm-list 'Список каналов|Меню канала|Все каналы.{1,4}120'; k 20 20 20; shot cursor; k 23; seen "канал открыт" '/live/3\.'; sleep 2; shot info; sleep 7; frames "канал 4"
  k 23; seen_ list-over 'Список каналов|Меню канала|Все каналы.{1,4}120'; adb emu event send EV_KEY:KEY_ENTER:1 >/dev/null; sleep 1.2; adb emu event send EV_KEY:KEY_ENTER:0 >/dev/null; sleep 1; seen_ channel-menu "Скрыть"; k 23; adb exec-out screencap -p > out/favourite-note.png; tesseract out/favourite-note.png - -l rus --psm 11 2>/dev/null | grep -qi 'избранном' && echo '  ok   сообщение об избранном' || echo '  нет сообщения на снимке'
  k 165; seen_ about 'Второе предложение'; k 165; seen_ about-back 'Список каналов|Меню канала|Все каналы.{1,4}120'; k 21; seen_ categories 'История'; k 19 19 19 23; seen_ favourites-list 'Избранное.{0,4}[0-9]'; four && echo '  ok   канал 4 в избранном' || { bad=$((bad+1)); echo '  FAIL канала 4 нет в избранном'; }; k 21; sleep 1; k 20 20 20 23; k 4; sleep 1; k 183; seen_ programme 'Программа.{0,4}Канал 4'; [ "$(adb shell date +%H | tr -d '\r')" = 01 ] && k 19; k 19 19 23; seen "архив открыт" 'utc='; sleep 3; shot archive; sleep 6; frames "архив"; c0=$(wc -l < seen.txt)
  k 23; seen_ "список над архивом" 'Список каналов|Меню канала|Все каналы.{1,4}120'; k 19 19 19 19; seen_ "конец списка" '(Кан|Kan)\w+ ?119'; k 4; sleep 8; [ "$(wc -l < seen.txt)" = "$c0" ] && tail -1 seen.txt | grep -q utc= && echo "  ok   назад из списка: тот же архив" || { bad=$((bad+1)); echo "  FAIL назад из списка: $(tail -3 seen.txt | tr '\n' ' ')"; }; shot archive-back; frames "архив после списка"
  k 184; seen_ records 'Записи архива'; k 4; k 172; seen_ guide 'Телегид'; k 22 20; sleep 1; shot guide-moved; k 4
  adb emu event send EV_KEY:KEY_BACK:1 >/dev/null; sleep 1.6; adb emu event send EV_KEY:KEY_BACK:0 >/dev/null; seen_ hold-back 'Все настройки'; k 4; sleep 1
  k 185; seen_ menu-search 'Поиск'; k 20 20 20 20 20 23; sleep 4; seen_ app-search 'Поиск|Найти|Недавние запросы'; k 4; sleep 2; read_; grep -qE 'Список каналов|Меню' u.txt || k 4; sleep 4; read_; grep -qE 'Список каналов|Меню' u.txt || k 23; seen_ search-back 'Список каналов|Меню'; k 4 4
  k 185; seen_ menu 'Меню'
  k 23; sleep 1; k 23; sleep 2; seen_ app-settings 'Быстрые настройки'; k 4; sleep 2; seen_ after-settings 'Все настройки|Видео при списке|Строк на странице'; k 4 4; sleep 7; for i in 1 2 3; do read_; grep -qE 'Список каналов|Меню канала|Все каналы.{1,4}120' u.txt && break; k 4; sleep 7; done; seen_ back-list 'Список каналов|Меню канала|Все каналы.{1,4}120'; k 4; adb exec-out screencap -p > out/back-ask.png; tesseract out/back-ask.png - -l rus --psm 11 2>/dev/null | grep -qi 'ещ. раз' && echo '  ok   спросил о выходе' || { bad=$((bad+1)); echo '  FAIL не спросил о выходе'; }; adb shell pidof $P >/dev/null || { bad=$((bad+1)); echo '  FAIL вышло сразу'; }; sleep 4
  # Низкие и маленькие экраны, крупный текст системы: снимки смотрим глазами, список должен открыться
  for z in "1280x720 1.0" "1280x526 1.0" "1024x576 1.3" "1920x1080 1.45"; do set -- $z; adb shell wm size $1; adb shell settings put system font_scale $2; sleep 7; read_; grep -qE 'Список каналов|Меню канала|Все каналы.{1,4}120' u.txt || { k 23; sleep 2; }; seen_ "size-$1-$2" 'Список каналов|Меню канала|Все каналы.{1,4}120'; k 185; sleep 1; shot "size-$1-$2-menu"; k 4 4; k 165; shot "size-$1-$2-info"; k 4; done
  adb shell wm size reset; adb shell settings put system font_scale 1.0; sleep 5
  adb shell am force-stop $P; start; sleep 6; seen "после перезапуска играет" '/live/3\.'; k 165; seen_ restart '(Кан|Kan)\w+ 4' 4; sleep 6; frames "после перезапуска"
  k 185; seen_ menu2 'Меню'; k 19 19 23; sleep 5; shot left; read_; grep -qE 'Выход|Обычная версия' u.txt && { bad=$((bad+1)); echo "  FAIL дизайн не ушёл"; }; frames "в SkMate"
  k 4; sleep 2; seen_ skmate-list 'Ваши каналы|осталось'; adb shell am force-stop $P; start; sleep 12; shot restart-skmate; read_; grep -qE 'Список каналов|Меню канала|Все каналы.{1,4}120' u.txt && { bad=$((bad+1)); echo "  FAIL после перезапуска снова DRM"; }
fi
adb logcat -d -v epoch | gzip > out/full.gz; adb logcat -d -b crash > out/crash.txt; adb logcat -d | grep -iE 'DrmDesign|chromium|AndroidRuntime|ANR in|FATAL' | tail -200 > out/log.txt; grep -E 'DrmDesign|Uncaught' out/log.txt | tail
grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=$((bad+1)); }; grep "ANR in $P" out/log.txt && bad=$((bad+1)); cp seen.txt out/; echo "bad=$bad"; exit $bad
