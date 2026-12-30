set +e; P=uz.skmate.iptv; mkdir -p out; adb logcat -G 8M
go(){ adb logcat -c; adb shell monkey -p $P -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true; sleep $2; adb exec-out screencap -p > out/$1.png; adb logcat -d > out/$1.txt; echo "== $1 pid=$(adb shell pidof $P)"; grep -aE -A28 "FATAL EXCEPTION|Fatal signal|VerifyError" out/$1.txt | head -60; }
if [ "$1" = poverh ]; then adb install -r 2.9.30.apk; go staroe-1 25; adb shell input keyevent 23; sleep 5; adb shell input keyevent 23; sleep 5; adb shell am force-stop $P; go staroe-2 12; adb shell am force-stop $P; fi
adb install -r 2.9.31.apk; go novoe-1 30; adb shell input keyevent 20; adb shell input keyevent 23; sleep 5; adb exec-out screencap -p > out/novoe-ok.png; adb shell am force-stop $P; go novoe-2 15
if grep -alE "FATAL EXCEPTION|Fatal signal" out/novoe-*.txt; then exit 1; fi; [ -n "$(adb shell pidof $P)" ]
