# smoke.sh <часть>: main | noview. Приложение ставится чистым, дальше только пульт.
set -u; LIST=http://10.0.2.2:8000/pl.m3u; ENG=$1; APK=new; case $1 in eng-*) ENG=$(echo $1 | cut -d- -f2); APK=new; LIST=http://10.0.2.2:8000/pl5.m3u;; pair-*) ENG=$(echo $1 | cut -d- -f2); APK=p21; LIST=http://10.0.2.2:8000/pl5.m3u;; zap-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl5.m3u;; long-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl4.m3u;; slow-*) ENG=$(echo $1 | cut -d- -f2); APK=$(echo $1 | cut -d- -f3); LIST=http://10.0.2.2:8000/pl3.m3u;; esac; [ $1 = arch ] && LIST=http://10.0.2.2:8000/pl2.m3u; [ $1 = zab ] && LIST=https://raw.githubusercontent.com/CrocoUser/zabava-project/refs/heads/main/zabava-full.m3u; P=uz.skmate.iptv; PART=$1; mkdir -p out; n=0; bad=0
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
[[ $PART = eng-* ]] && { adb install -r f/p21.apk || exit 1; adb shell am force-stop $P; HU=$(printf 'http://10.0.2.2:8007/iptv/K7F3A9QX21/2/index.m3u8' | sha256sum | cut -c1-24)
[ $ENG = vlc ] && wp live_player '<map><string name="choice">VLC</string></map>'; [ $ENG = one ] && { wp live_player '<map><string name="choice">SYSTEM</string></map>'; wp live_player_channel "<map><string name=\"$HU\">VLC</string></map>"; }; adb logcat -c; start; sleep 15; popups; until_ v21 "$W" 20; tap '^Канал 1 '; k 23; sleep 8; k 166; sleep 6; echo "  2.9.21: играет $(plays), кадр $(adb logcat -d -s $TAG:I | grep -oE 'first frame [0-9]+' | tr '\n' ' ')"; }
adb install -r f/$APK.apk || exit 1
echo "count STEP updated" >> srv.txt
[ $ENG = system ] && adb shell "echo '<map><string name=\"choice\">SYSTEM</string></map>' > /data/data/$P/shared_prefs/live_player.xml; chown $U:$U /data/data/$P/shared_prefs/live_player.xml; chmod 660 /data/data/$P/shared_prefs/live_player.xml; restorecon /data/data/$P/shared_prefs/live_player.xml"
DS=$(adb shell ls /data/data/$P/files/datastore | tr -d '\r'); echo "$DS"; F=/data/data/$P/files/datastore/owntv_settings.preferences_pb; adb shell am force-stop $P; adb pull $F ds.pb >/dev/null; [[ $PART = slow-* || $PART = long-* || $PART = arch ]] || printf '\x0a\x12\x0a\x0clive_preview\x12\x02\x08\x01' >> ds.pb; [ $PART = eng-mv ] && printf '\x0a\x17\x0a\x11multiview_enabled\x12\x02\x08\x01' >> ds.pb; adb push ds.pb $F >/dev/null; adb shell "chown $U:$U $F; chmod 600 $F; restorecon $F"
adb logcat -G 8M; adb logcat -c; start; sleep 14; popups; until_ updated "$W" 20
for d in $(adb shell ls /data/data/$P/databases | tr -d '\r' | grep -vE 'wal|shm|journal'); do echo "$d: $(adb shell "sqlite3 /data/data/$P/databases/$d 'select count(*) from channels'" 2>&1 | head -1)"; done
if [[ $PART = long-* ]]; then
  tap '^Канал 1 '; open_
  for m in 40 80 120 160 200; do sleep 37; shot "loop$m"; frames "петля, $m с"; done
  k 166; for m in 40 80; do sleep 37; shot "real$m"; frames "Dvojka, $m с"; done
  k 166; for m in 40 80 120 160 200; do sleep 37; shot "good$m"; frames "петля с верным номером, $m с"; done
elif [[ $PART = slow-* ]]; then
  tap '^Канал 1 '; open_; sleep 5; k 166; sleep 4; k 166; sleep 1; k 166; sleep 13; shot slow4; frames "медленный 4"
  k 166; sleep 14; shot slow5; frames "медленный 5"; k 166; sleep 20; shot slow6; frames "медленный 6"
elif [[ $PART = eng-* ]]; then
  D=/data/data/$P/no_backup/engine; EXT=/sdcard/Android/data/$P/files
  ls_(){ echo "  файлы $1: $(adb shell "ls -lR $D 2>/dev/null" | tr -d '\r' | grep -E 'so|part' | awk '{print $1,$5,$NF}' | tr '\n' ';')"; }
  who(){ adb logcat -d -s $TAG:I | tr -d '\r' | grep -oE 'system player: opening|open timing: queue' | tail -1; }
  go(){ adb shell am force-stop $P; echo "count STEP $1" >> srv.txt; echo "== $1 ($(cat engmode))"; adb logcat -c; start; sleep ${2:-10}; popups; [ $(plays) -gt 0 ] || { tap '^Канал 1 '; open_; }; sleep 3; k 166; sleep 6; k 166; sleep 7; shot "$1"; frames "$1"; echo "  плеер: $(who) | кадр: $(adb logcat -d -s $TAG:I | grep -oE 'zap key press to first frame [0-9]+' | grep -oE '[0-9]+$' | tr '\n' ' ')"; adb logcat -d | grep -iE 'libVLC (is not|has come|would|download)|subtitle fonts' | cut -c1-260 | tail -5; ls_ "$1"; adb logcat -d -b crash | grep -A12 "$P" | head -20; }
  want(){ [[ "$(who)" = $2* ]] && echo "  ok   $1" || { bad=$((bad+1)); echo "  FAIL $1: $(who)"; }; }
  here(){ local i; for i in $(seq 90); do adb shell "ls $D/*[4a]/libvlcjni.so" 2>/dev/null | grep -q '^/' && { echo "  ok   файл на месте, $((i*3)) с"; return 0; }; sleep 3; done; bad=$((bad+1)); echo "  FAIL файл не пришёл"; ls_ late; }
  adb shell "mkdir -p $EXT; echo http://10.0.2.2:8010/a/ > $EXT/engine-test-url.txt; echo http://10.0.2.2:8010/b/ >> $EXT/engine-test-url.txt; chmod 777 $EXT; chmod 666 $EXT/engine-test-url.txt; chown $U $EXT/engine-test-url.txt; ls -l $EXT" | tail -3
  views(){ grep -c 'count view' srv.txt; }
  halves(){ adb exec-out screencap > a.raw; sleep 1.5; adb exec-out screencap > b.raw; python3 - "$1" <<'Q'
import sys,struct
a=open('a.raw','rb').read(); b=open('b.raw','rb').read(); w,h=struct.unpack('<II',a[:8]); o=len(a)-w*h*4
d=[0,0]
for y in range(0,h,3):
    r=o+y*w*4; q=w*2
    d[0]+=a[r:r+q]!=b[r:r+q]; d[1]+=a[r+q:r+2*q]!=b[r+q:r+2*q]
print('  половины',sys.argv[1],'левая',d[0],'правая',d[1],'строк изменилось из',h//3)
Q
  }
 if [ $ENG = vlc ]; then
  adb shell cat /data/data/$P/shared_prefs/live_player.xml | grep string; echo ok > engmode
  go before 8; want 'VLC для всех: до файла системный' 'system player'
  a=$(views); for i in 1 2 3 4 5 6 7 8 9 10 11 12; do frames "просмотр во время закачки $i"; adb shell "ls $D/*[4a]/libvlcjni.so" 2>/dev/null | grep -q '^/' && break; sleep 5; done; here; for i in 1 2 3 4; do frames "просмотр после прихода $i"; sleep 3; done; b=$(views)
  [ $a = $b ] && echo "  ok   канал не переоткрывался ($a)" || { bad=$((bad+1)); echo "  FAIL канал переоткрылся: $a -> $b"; }; shot arrived
  k 166; sleep 7; want 'VLC для всех: после файла libVLC' 'open timing'; frames 'libVLC'; adb shell cat /data/data/$P/shared_prefs/live_player.xml | grep string
  adb shell am force-stop $P; adb shell "rm -rf $D"; echo "== выход посреди закачки"; echo "count STEP leave" >> srv.txt; start
  for i in $(seq 40); do Z=$(adb shell "stat -c %s $D/*.part 2>/dev/null" | tr -d '\r'); [ "${Z:-0}" -gt 3000000 ] 2>/dev/null && break; sleep 1; done; k 3; sleep 2; adb shell am force-stop $P; Z=$(adb shell "stat -c %s $D/*.part" | tr -d '\r'); echo "  при выходе скачано $Z"; start; here; grep 'engine ask' srv.txt | tail -2; grep -q "range bytes=$Z-" srv.txt && echo "  ok   продолжено с $Z" || { bad=$((bad+1)); echo "  FAIL продолжено не с того места"; }
 elif [ $ENG = one ]; then
  echo ok > engmode; go before 8; adb logcat -c; k 167; sleep 7; want 'VLC у канала 2: до файла системный' 'system player'; here; k 166; sleep 7; want 'канал 3 на системном' 'system player'; adb logcat -c; k 167; sleep 8; want 'канал 2 после файла на libVLC' 'open timing'; frames 'канал 2'; adb shell cat /data/data/$P/shared_prefs/live_player.xml /data/data/$P/shared_prefs/live_player_channel.xml | grep string
 elif [ $ENG = arm ]; then
  # The same channels on the same slow machine: 2.9.21 with libVLC inside, then the new build with the fetched one, and back.
  echo ok > engmode; adb shell am force-stop $P; start; here
  meas(){ local c=$1 v=$2 i s=0; wp live_player "<map><string name=\"choice\">$c</string></map>"; adb shell cmd package compile -m speed-profile -f $P >/dev/null 2>&1; adb logcat -c; start; sleep 14; popups; [ $(plays) -gt 0 ] || { tap '^Канал 1 '; open_; }; sleep 3; k 23; sleep 10
    for z in 1 2 3; do k 166; sleep 12; for i in 1 2 3 4; do adb exec-out screencap -p > a.png; sleep 1; adb exec-out screencap -p > b.png; cmp -s a.png b.png && s=$((s+1)); done; done; shot "$c-$v"
    echo "ПАРА arm $c $v: одинаковых пар $s из 12, libVLC $(adb logcat -d -s $TAG:I | grep -c 'open timing: queue'), системный $(adb logcat -d -s $TAG:I | grep -c 'system player: opening')"; adb logcat -d -s $TAG:I | tr -d '\r' | grep -E 'lost [0-9]+ of|moves to|picture ready|first frame|cannot show' | sed 's/.*Engine([ 0-9]*): /ПАРА   /' | cut -c1-150 | head -14; }
  for v in p21 new p21 new; do adb shell am force-stop $P; adb install -r -d f/$v.apk >/dev/null; adb shell am force-stop $P; meas VLC $v; adb shell am force-stop $P; done
  for v in p21 new; do adb install -r -d f/$v.apk >/dev/null; adb shell am force-stop $P; meas AUTO $v; adb shell am force-stop $P; done
 elif [ $ENG = real ]; then
  printf 'https://skmate.uz/engine/\nhttps://github.com/swensi17/skmate-iptv/releases/download/none/\n' > t.url; adb push t.url $EXT/engine-test-url.txt >/dev/null; go tls 14
  adb logcat -d | grep 'not here yet' | grep -q 'http 404.*http 404' && echo "  ok   сертификаты приняты" || { bad=$((bad+1)); echo "  FAIL сертификаты"; }
  adb shell rm -f $EXT/engine-test-url.txt; go real 10; want 'до файла системный' 'system player'; here; go realvlc; want 'настоящий файл, играет libVLC' 'open timing'
 elif [ $ENG = mv ]; then
  echo slow > engmode
  go before 8
  # A slow box hides the panel before the screen is read: the button's place is known, so it is pressed by place, up to six times.
  # The grid with one channel: the picture on the left, an almost black tile on the right.
  dark_(){ adb exec-out screencap > a.raw; python3 -c "
import struct
a=open('a.raw','rb').read(); w,h=struct.unpack('<II',a[:8]); o=len(a)-w*h*4
f=lambda x0,x1: sum(sum(a[o+(y*w+x)*4:o+(y*w+x)*4+3]) for y in range(h//3,2*h//3,20) for x in range(x0,x1,20))/(len(range(h//3,2*h//3,20))*len(range(x0,x1,20))*3)
l,r=f(60,w//2-60),f(w//2+60,w-60); print('  яркость слева %d справа %d'%(l,r)); raise SystemExit(not(r<30 and l>60))"; }
  open=0; for t in 1 2 3 4 5 6; do k 23; sleep 1.5; k 20; sleep 0.7; shot tiles$t; adb shell input tap 1144 995; sleep 9; shot try$t; dark_ && { open=1; break; }; k 4; sleep 3; [ $(adb shell dumpsys window | grep mCurrentFocus | grep -c $P) = 1 ] || { start; sleep 8; }; done
  [ $open = 1 ] && echo '  ok   мультиэкран открыт' || { bad=$((bad+1)); echo '  FAIL мультиэкран не открылся'; }
  shot grid1; halves 'одна плитка'; dump > u.txt; grep -E 'Добавить канал|Канал' u.txt | head -4
  add(){ k 22; k 23; sleep 5; shot pick$1; k 20; k 23; sleep 5; shot list$1; k 20; k 23; sleep 12; shot grid$1; halves "две плитки $1"; }
  echo ok > engmode; for i in $(seq 30); do sleep 10; halves "закачка $i"; adb shell "ls $D/*[4a]/libvlcjni.so" 2>/dev/null | grep -q '^/' && break; done; here; halves 'файл пришёл'; adb logcat -c
  sleep 5; add 2; echo "  плеер второй плитки: $(who)"; want 'вторая плитка на libVLC' 'open timing'; for i in 1 2 3; do sleep 8; halves "обе плитки $i"; done; shot grid3; echo "  открытий: $(views)"
 else
  go none; want 'без файла играет системный' 'system player'
  echo cut > engmode; go cut 30; sleep 25; ls_ "после обрыва"; want 'при обрыве играет системный' 'system player'
  echo bad > engmode; go bad 12; sleep 35; ls_ "битый"; adb shell "ls $D/*[4a]/libvlc.so" 2>/dev/null | grep -q '^/' && { bad=$((bad+1)); echo "  FAIL битый файл встал на место"; } || echo "  ok   битый файл не принят"
  echo ok > engmode; go good 10; frames 'пока качается'; here; sleep 25; shot come; frames 'после закачки'
  go vlc; want 'файл на месте, играет libVLC' 'open timing'
  adb shell 'for i in 1 2 3 4 5 6; do input keyevent 167; done'; sleep 9; frames 'листание на libVLC'
  J=$(adb shell "ls $D/*[4a]/libvlcjni.so" | tr -d '\r'); Z=$(adb shell stat -c %s $J | tr -d '\r'); adb shell "chmod 600 $J; dd if=/dev/zero of=$J bs=$Z count=1 2>/dev/null; chown $U:$U $J; chmod 400 $J; restorecon $J"; echo off > engmode
  go spoiled; want 'испорчен на диске, играет системный' 'system player'
  adb shell am force-stop $P; adb shell "rm -rf $D"; F=$(adb shell df -k /data | tail -1 | awk '{print $4}' | tr -d '\r'); echo "  свободно ${F}K"; adb shell "fallocate -l $(( (F-160000)*1024 )) /data/local/tmp/fill || dd if=/dev/zero of=/data/local/tmp/fill bs=1048576 count=$(( F/1024-156 )) 2>/dev/null"; adb shell df -k /data | tail -1; echo ok > engmode
  go nospace 25; want 'мало места, играет системный' 'system player'; adb shell rm -f /data/local/tmp/fill
 fi
  grep -E 'engine|STEP' srv.txt | sed 's/^/  /' | head -60
elif [[ $PART = pair-* ]]; then
  # The same emulator, the versions in turn and back, so a slow machine is slow for all of them.
  sleep 75
  D=/data/data/$P/no_backup/engine; EXT=/sdcard/Android/data/$P/files; adb shell "mkdir -p $EXT; echo http://10.0.2.2:8010/a/ > $EXT/engine-test-url.txt; chmod 777 $EXT; chmod 666 $EXT/engine-test-url.txt"; echo ok > engmode
  adb shell am force-stop $P; adb install -r -d f/new.apk >/dev/null; start; for i in $(seq 60); do adb shell "ls $D/*[4a]/libvlcjni.so" 2>/dev/null | grep -q '^/' && { echo "  ok   движок на месте"; break; }; sleep 3; done
  for v in p20 p21 new new p21 p20; do
    adb shell am force-stop $P; adb install -r -d f/$v.apk >/dev/null 2>inst.txt || { cat inst.txt; bad=$((bad+1)); continue; }
    adb shell cmd package compile -m speed-profile -f $P >/dev/null 2>&1; adb logcat -c; start; sleep 12; popups; [ $(plays) -gt 0 ] || { tap '^Канал 1 '; open_; }; sleep 3; k 23; sleep 5
    for i in 1 2 3 4 5 6 7 8; do k 166; sleep 4.4; done
    echo "  первый канал $v: $(adb logcat -d -s $TAG:I | grep 'first frame' | head -1 | cut -c20-170)"; echo "  движок: $(adb logcat -d -s $TAG:I | grep -c 'open timing: queue') libVLC, $(adb logcat -d -s $TAG:I | grep -c 'system player: opening') системный"; echo "ПАРА $ENG $v: $(adb logcat -d -s $TAG:I | grep -oE 'zap key press to first frame [0-9]+' | grep -oE '[0-9]+$' | tr '\n' ' ')"; shot "$v"
  done
elif [[ $PART = zap-* ]]; then
  say(){ echo "count STEP $1" >> srv.txt; }
  say window; tap '^Канал 1 '; open_; sleep 6; shot window; say full; k 23; sleep 5; shot full; say ordinary
  for i in 2 3 4 5 6 7 8 9; do k 166; sleep 6.5; done; shot ordinary; frames "обычный 9"; say slow
  for i in 10 11 12 13; do k 166; sleep 10; done; shot slow; frames "небыстрый 13"; say rapid
  adb shell 'for i in 1 2 3 4 5 6 7 8; do input keyevent 167; done'; sleep 9; shot rapid; frames "после листания"; say watch; sleep 25; say leave; k 4; sleep 6; shot leave; say home; k 3; sleep 8; say end
  adb logcat -d -s $TAG:I | grep -oE 'zap key press to first frame [0-9]+' | grep -oE '[0-9]+$' > t.txt; echo "ВРЕМЯ $PART: $(tr '\n' ' ' < t.txt)"
  grep count srv.txt | sed 's/^/  /'
  adb logcat -d | grep -E 'ConnectionLimits|ConnectionMeasure|ConnectionProbe' | cut -c1-200 | tail -20
elif [ $PART = arch ]; then
  for i in 1 2 3 4; do dump >/dev/null; tap '^Канал 1 '; sleep 4; b=$(plays); k 166; sleep 5; [ $(plays) -gt $b ] && { echo "  ok   пульт слушается, попытка $i"; break; }; shot "deaf$i"; k 4; sleep 3; k 22; sleep 3; shot "list$i"; done
  sleep 6; shot full2; frames "шифр"
  for w in 1.2 0.4 2; do
    k 23; sleep $w; k 23; sleep 4; shot "guide$w"; k 23; sleep 1; k 21; sleep 1; shot "left$w"; k 23; sleep 9; shot "archive$w"
    grep -q 'offset=-' srv.txt && break; sleep 8
  done
  if ! grep -q 'offset=-' srv.txt; then k 89; k 89; k 89; sleep 9; shot rewind; fi
  if grep -q 'offset=-' srv.txt; then echo "  ok   архив запрошен"; frames "архив"; sleep 20; shot archive-later; frames "архив, 20 с"; else bad=$((bad+1)); echo "  FAIL архив не запрошен"; fi
elif [ $PART = zab ]; then
  tap '^Первый'; k 23; sleep 1; k 20; sleep 1; k 23; sleep 12; shot full; frames "zabava 1"
  for i in 1 2 3; do k 166; sleep 11; shot "zab-up$i"; frames "zabava ещё $i"; done
  k 89; sleep 1; k 89; sleep 1; k 89; sleep 12; shot rewind; frames "архив"; k 23; sleep 2; shot archive-bar
else
  tap '^Канал 1 '; open_; sleep 9; shot full; frames "канал 1"
  for i in 2 3 4 5 6 7 8 9 10; do k 166; case $i in 4) w=16;; 5) w=22;; 10) w=32;; *) w=13;; esac; sleep $w; shot "ch$i"; [ $i = 5 ] && { echo "  повтор после ошибки"; k 23; sleep 14; shot ch5-again; }; [ $i = 10 ] || frames "канал $i"; done
  k 23; sleep 18; shot dumb-again
  k 167; sleep 12; shot back9; frames "назад на 9"
  k 23; sleep 9; a=$(plays); k 167; sleep 6; [ $(plays) -gt $a ] && echo "  ok   CH- после панели" || echo "  ВНИМАНИЕ CH- после панели не сработал"; shot afterpanel
  k 4; sleep 4; shot pane0; frames "окошко после выхода"; k 19; sleep 9; shot pane; frames "окошко соседнего"
  echo "pane restart" ; adb shell am force-stop $P; start; sleep 14; popups; tap '^Канал 1 '; k 23; sleep 5; [ $(adb shell dumpsys window | grep -c mCurrentFocus) -gt 0 ]; k 20; sleep 13; shot pane-silent; frames "окошко, сервер молчит"
fi
grep 'offset=' srv.txt | head -6 | sed 's/^/  srv /'; lg > out/live.txt; cut -c1-230 out/live.txt | head -260; grep offset= srv.txt | head -5
echo ------ server; cp srv.txt out/ 2>/dev/null; grep -v ':8000' srv.txt | awk '!/ask .live.*m3u8/ || c[$2 $5 $6]++<4' | head -90
adb logcat -d -b crash > out/crash.txt; grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=$((bad+1)); }
echo "bad=$bad"; exit $bad
