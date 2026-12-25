set -u; P=uz.skmate.iptv; mkdir -p out
timeout 500 adb wait-for-device; for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15
adb root; sleep 4; adb wait-for-device; adb remount
printf '<?xml version="1.0" encoding="utf-8"?>\n<permissions><feature name="android.hardware.type.television"/><feature name="android.software.leanback"/></permissions>\n' > tv.xml
adb push tv.xml /system/etc/permissions/tv.xml; adb shell chmod 644 /system/etc/permissions/tv.xml; adb reboot; sleep 10; timeout 300 adb wait-for-device
for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20; adb root; sleep 4
adb shell pm list features | grep -E 'television|leanback'; adb shell settings put secure show_ime_with_hard_keyboard 0; adb logcat -G 8M
adb install f/new.apk; adb shell cmd package compile -m speed-profile -f $P; adb shell setprop persist.sys.locale ru-RU; adb shell "setprop sys.boot_completed 0; stop; sleep 3; start"
for i in $(seq 100); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 15
adb shell monkey -p $P -c android.intent.category.LEANBACK_LAUNCHER 1 >/dev/null; sleep 20
python3 .github/tv/drive.py http://10.0.2.2:8000/rich.m3u; echo "walk $?"; adb exec-out screencap -p > out/00-in.png; sleep 45
timeout 3000 python3 .github/tv/tour.py $1; adb logcat -d | tail -4000 > out/log.txt; grep -c . out/bad.txt; exit 0
