# qr.sh: окно «с телефона» при выключенном интернете. Телефон это Chrome на раннере, адрес он берёт из QR на снимке экрана
set -u; P=uz.skmate.iptv; mkdir -p out; n=0; bad=0
OCR=0
dump(){ if [ $OCR = 1 ]; then python3 .github/qr/ocr.py; grep -oE 'text="[^"]+"' u.xml | cut -d'"' -f2; return; fi; adb shell rm -f /sdcard/u.xml; timeout 20 adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb exec-out cat /sdcard/u.xml > u.xml 2>/dev/null; grep -q '<node' u.xml || python3 .github/qr/ocr.py; grep -oE '(text|content-desc)="[^"]+"' u.xml | cut -d'"' -f2 | sort -u; }
shot(){ n=$((n+1)); adb exec-out screencap -p > out/$(printf %02d $n)-$1.png; }
k(){ for x in "$@"; do adb shell input keyevent $x; sleep 0.6; done; }
until_(){ local what=$1 re=$2 t=${3:-8}; for i in $(seq $t); do dump > u.txt; grep -qE "$re" u.txt && { echo "  ok   $what"; shot "$what"; return 0; }; sleep 1; done; bad=$((bad+1)); echo "  FAIL $what | $(head -c 500 u.txt | tr '\n' '|')"; shot "FAIL-$what"; return 1; }
tap(){ local xy= i; for i in 1 2 3 4; do find_ "$1"; [ -n "$xy" ] && break; sleep 1; done; echo "  tap $1 -> ${xy:-none}"; [ -n "$xy" ] && adb shell input tap $xy; sleep 1.5; }
find_(){ dump >/dev/null; xy=$(python3 - "$1" <<'Q'
import re,sys
for t in re.findall(r'<node [^>]*>',open('u.xml',encoding='utf8',errors='ignore').read()):
    a=re.search(r' text="([^"]*)"',t)[1]+'|'+re.search(r'content-desc="([^"]*)"',t)[1]
    if re.search(sys.argv[1],a,re.I):
        b=list(map(int,re.findall(r'\d+',re.search(r'bounds="([^"]*)"',t)[1]))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break
Q
); }
start(){ for i in 1 2 3 4 5 6 7 8; do adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p $P >/dev/null 2>&1 || true; adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null 2>&1; sleep 4; adb shell dumpsys window windows | grep -E "mCurrentFocus|mFocusedApp" | grep -q $P && return 0; sleep 5; done; echo "  FAIL приложение не запустилось"; bad=$((bad+1)); }
popups(){ for i in 1 2 3; do dump > u.txt; if grep -qE 'Больше не напоминать|not remind' u.txt; then tap 'Больше не напоминать|not remind'; elif grep -qE '^Позже$|^Later$' u.txt; then tap '^Позже|^Later'; else return 0; fi; sleep 1; done; }
# Полоса слева прячется, пока выделен канал: влево возвращает её
open_(){ dump > u.txt; grep -qE 'Вид экрана|Резервн|Язык' u.txt; }
gear(){ OCR=0; popups; OCR=1; for y in 660 660 693 766; do k 21 21; sleep 1; shot rail; dump > u.txt; if grep -qE '^.{0,4}Настройки$' u.txt; then tap 'Настройки'; else adb shell input tap 47 $y; fi; sleep 3; open_ && return 0; done; }
# Кнопка окна бывает ниже края: прокрутить и нажать
low(){ for i in 1 2 3; do dump > u.txt; grep -qE "$1" u.txt && { tap "(?-i:$1)"; return 0; }; adb shell input swipe 960 850 960 250 400; sleep 1.5; done; echo "  нет кнопки $1"; shot no-button; }
ok(){ echo "  ok   $1"; }; no(){ bad=$((bad+1)); echo "  FAIL $1"; }
is(){ [ "$2" = "$3" ] && ok "$1" || no "$1: $2 вместо $3"; }
listens(){ adb shell netstat -ltn 2>/dev/null | grep -E '[:.](8089|8090|8091) .*LISTEN'; }
# Закрыт на деле: и система не держит порт, и подключиться нельзя
shut(){ local c; c=$(code http://$HP/); [ -z "$(listens)" ] && [ "$c" = 000 ] && ok "порт закрыт $1" || { no "порт открыт $1: $c"; adb shell netstat -tan | grep 80[89]; }; }
qr(){ URL=; for i in $(seq 12); do adb exec-out screencap -p > q.png; URL=$(zbarimg -q --raw q.png 2>/dev/null | head -1); [ -n "$URL" ] && return 0; sleep 1; done; return 1; }
# Адрес телевизора виден только в его сети: здесь он ведёт на раннер, а оттуда через adb forward в эмулятор
way(){ HP=${URL#http://}; HP=${HP%%/*}; IP=${HP%:*}; PORT=${HP#*:}; KEY=${URL#*#}
  adb shell "iptables -t nat -F OUTPUT; iptables -t nat -A OUTPUT -o lo -p tcp -d 127.0.0.1 --dport 18089 -j DNAT --to-destination $IP:$PORT"
  adb forward tcp:18089 tcp:18089 >/dev/null; sudo ip addr add $IP/32 dev lo 2>/dev/null; sudo pkill socat; sudo socat TCP-LISTEN:$PORT,bind=$IP,fork,reuseaddr TCP:127.0.0.1:18089 & sleep 1; }
code(){ curl -s -m 10 -o /dev/null -w '%{http_code}' "$@"; }
timeout 300 adb wait-for-device; for i in $(seq 150); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; ok=0; for i in $(seq 60); do if [ "$(adb shell getprop persist.sys.locale | tr -d '\r')" = ru-RU ] && adb shell pm path android 2>/dev/null | grep -q package && adb shell dumpsys window windows 2>/dev/null | grep -q mCurrentFocus; then ok=$((ok+1)); else ok=0; fi; [ $ok -ge 8 ] && break; sleep 3; done; echo "система спокойна: $ok"
for i in 1 2 3 4 5 6; do adb install -r f/new.apk && break; sleep 10; done; adb shell pm path $P | grep -q package || { echo "нет приложения"; exit 1; }
adb root >/dev/null; sleep 4; adb wait-for-device; U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
adb shell "mkdir -p /data/data/$P/shared_prefs; echo '<map><string name=\"mode\">TV</string></map>' > /data/data/$P/shared_prefs/device_mode.xml; chown -R $U:$U /data/data/$P/shared_prefs; chmod 771 /data/data/$P/shared_prefs; chmod 660 /data/data/$P/shared_prefs/device_mode.xml; restorecon -R /data/data/$P/shared_prefs"
# Интернета нет: наружу не уходит ничего, адрес в сети остаётся
adb shell 'iptables -I OUTPUT ! -o lo -j REJECT; iptables -I OUTPUT -p tcp --sport 5555 -j ACCEPT; ip6tables -I OUTPUT ! -o lo -j REJECT; ip -4 addr | grep inet'
adb shell ping -c 1 -W 2 8.8.8.8 >/dev/null 2>&1 && no "интернет не выключен" || ok "интернет выключен"
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 0; done
adb logcat -G 16M; adb logcat -c; start; sleep 8
# Первый запуск: условия, язык, масштаб, профиль, потом карточки способов
first(){ for i in $(seq 16); do dump > u.txt; grep -qE 'Через телефон' u.txt && { tap 'Через телефон'; return 0; }
  for b in '^Принять' '^Начать' '^Создать профиль' '^Новый профиль' '^Продолжить' '^Добавить плейлист'; do grep -qE "$b" u.txt && { tap "$b"; break; }; done; sleep 1; done; no "нет карточки телефона"; shot no-card; }
first; OCR=1; sleep 2; until_ lan-window 'откройте адрес' 15 || { adb logcat -d | grep -iE "Lan|Companion|AndroidRuntime" | tail -40; exit 1; }; qr && ok "QR прочитан" || no "QR не читается"
echo "$URL" | grep -qE '^http://(10|192\.168|172)\.[0-9.]+:[0-9]+/#[A-Za-z0-9_-]{43}$' && ok "в QR адрес в сети и ключ" || no "в QR не то"
way; listens; listens | grep -qE '(0\.0\.0\.0|:::|127\.0\.0\.1)[:.]?8089' && no "слушает не только домашний адрес" || ok "слушает только домашний адрес"
is "страница" "$(code http://$HP/)" 200; curl -s http://$HP/ | grep -qE '(src|href)="?http|@import|url\(http' && no "страница грузит чужое" || ok "страница сама по себе"
is "чужой Host" "$(code -H 'Host: evil.example' http://$HP/)" 403; is "чужой Origin" "$(code -X POST -H 'Origin: https://evil.example' http://$HP/send -d '{}')" 403
is "чужой ключ" "$(code -X POST -H 'X-Skmate-Key: AAAAAAAAAAAAAAAAAAAAAA' http://$HP/send -d '{}')" 403
OLD=$KEY; adb shell input keyevent 3; sleep 4; shut "когда приложение свёрнуто"
start; until_ lan-again 'откройте адрес' 10; qr; way; [ -n "$KEY" ] && [ "$KEY" != "$OLD" ] && ok "после возврата новый ключ" || no "ключ прежний"
shot lan-full; tap 'другой сети'; until_ no-service 'не отвечает' 15; shut "при другом способе"
tap 'той же сети'; until_ lan-back 'откройте адрес' 10; qr; way
node .github/qr/phone.mjs m3u "$URL" out/add && ok "телефон отправил" || no "телефон не отправил"
OCR=0; until_ form-filled '10\.0\.2\.2:8000' 10
sleep 1; shut "после отправки"; SECRETS="$OLD $KEY parol1"
# Дальше нужен плейлист: открыт только он, на раннере
adb shell 'iptables -I OUTPUT -p tcp -d 10.0.2.2 --dport 8000 -j ACCEPT'
mkdir -p www; printf '#EXTM3U\n#EXTINF:-1 group-title="Все",Канал 1\nhttp://10.0.2.2:8000/1.ts\n#EXTINF:-1 group-title="Все",Канал 2\nhttp://10.0.2.2:8000/2.ts\n' > www/pl.m3u; (cd www; nohup python3 -m http.server 8000 >/dev/null 2>&1 &)
tap 'Начать импорт|Start import'; sleep 2; dump | grep -qE 'Начать импорт' && k 20 20 20 20 23; sleep 8; shot imported; tap '^Продолжить|^Continue'; sleep 4; popups; until_ skmate 'Канал 1' 20; adb exec-out "cat /data/data/$P/databases/*" | grep -aq 'Тест QR' && ok 'имя с телефона' || no 'имя с телефона'
# Страницы настроек лежат в окне поверх, uiautomator отдаёт то, что под ним: читаем снимок экрана
page(){ local re=$1; for t in 1 2 3; do OCR=1; dump > u.txt; grep -qE "$re" u.txt || gear
  for i in $(seq 10); do dump > u.txt; grep -qE "$re" u.txt && { shot backup-page; tap "$re"; return 0; }; if grep -qE 'на этом ТВ|копии ещ' u.txt; then sleep 2; elif grep -qE 'Резервн' u.txt; then tap 'Резервн'; else k 20 20 20; fi; done
  shot settings; adb shell am force-stop $P; start; sleep 8; done; no "нет страницы копии"; }
# Сохранить копию на телефон
page 'Отправить копию'; for i in $(seq 8); do dump > u.txt; grep -qE 'откройте адрес|Загрузка на|введите PIN' u.txt && break; grep -qE 'Подготовить без' u.txt && tap 'Подготовить без' || low 'Продолжить'; shot save-step; sleep 1; done
until_ save-window 'откройте адрес|введите PIN|Загрузка на' 20; qr && ok "QR копии" || no "QR копии не читается"; way; SECRETS="$SECRETS $KEY"
is "копия без ключа" "$(code -X POST http://$HP/take)" 403
node .github/qr/phone.mjs take "$URL" out/save copy.own && ok "копия скачана" || no "копия не скачана"
k 4; sleep 2; shut "после сохранения"
# Восстановить её же с телефона, сначала подбирая PIN
page 'Восстановить с'; until_ restore-window 'откройте адрес|введите PIN|Восстановление с' 20; qr && ok "QR восстановления" || no "QR восстановления не читается"; way; SECRETS="$SECRETS $KEY"
SEEN=$(tr -d ' ' < u.txt | grep -oE '^[0-9]{6}$' | head -1); PIN=; for i in 1 2 3 4 5; do adb shell rm -f /sdcard/p.xml; adb shell uiautomator dump /sdcard/p.xml >/dev/null 2>&1; PIN=$(adb exec-out cat /sdcard/p.xml 2>/dev/null | grep -oE 'text="[0-9]{6}"' | grep -oE '[0-9]{6}' | head -1); [ -n "$PIN" ] && break; sleep 1; done
[ -n "$PIN" ] && echo "  PIN из дерева окна, на снимке $([ "$PIN" = "$SEEN" ] && echo тот же || echo прочитан иначе)" || { echo "  PIN только со снимка"; PIN=$SEEN; }
echo "  PIN виден: ${#PIN}"; is "верный PIN" "$(code -X POST http://$HP/pin -d "{\"pin\":\"$PIN\"}")" 200
W=$([ "$PIN" = 000000 ] && echo 111111 || echo 000000); for i in 1 2 3 4; do is "неверный PIN $i" "$(code -X POST http://$HP/pin -d "{\"pin\":\"$W\"}")" 403; done
is "пятая ошибка" "$(code -X POST http://$HP/pin -d "{\"pin\":\"$W\"}")" 429; is "верный PIN после блокировки" "$(code -X POST http://$HP/pin -d "{\"pin\":\"$PIN\"}")" 429
sleep 1; dump > u.txt; grep -qE 'введите PIN' u.txt && no "PIN остался на экране" || ok "PIN убран с экрана"; shot pin-locked
node .github/qr/phone.mjs restore "$URL" out/restore copy.own && ok "копия отправлена" || no "копия не отправлена"
until_ what-restore 'Что восстановить' 15; shut "после восстановления"
low 'Восстановить'; until_ restored 'Восстановлено' 20; adb shell pidof $P >/dev/null || no "нет процесса"
adb logcat -d > log.txt; for x in $SECRETS; do grep -qF -- "$x" log.txt && no "секрет в журнале"; done; ok "журнал просмотрен"
adb logcat -d -b crash > out/crash.txt; grep -iE 'LanServer|CompanionCtrl|AndroidRuntime|ANR in|FATAL' log.txt | tail -100 > out/log.txt
grep -q "$P" out/crash.txt && { head -40 out/crash.txt; bad=$((bad+1)); }; grep "ANR in $P" out/log.txt && bad=$((bad+1)); echo "bad=$bad"; exit $bad
