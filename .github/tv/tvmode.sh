# The emulator says it is a TV, as the boxes do.
adb root; sleep 4; adb wait-for-device; adb remount
printf '<?xml version="1.0" encoding="utf-8"?>\n<permissions><feature name="android.hardware.type.television"/><feature name="android.software.leanback"/></permissions>\n' > tv.xml
adb push tv.xml /system/etc/permissions/tv.xml; adb shell chmod 644 /system/etc/permissions/tv.xml; adb reboot; sleep 10; timeout 300 adb wait-for-device
for i in $(seq 200); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20; adb root; sleep 4
adb shell pm list features | grep -E 'television|leanback'; adb shell settings put secure show_ime_with_hard_keyboard 0
