# The emulator has a touch panel, a battery and an accelerometer, so the app takes it for a phone: the choice "TV" is written as the settings would.
D=/data/data/uz.skmate.iptv; U=$(adb shell stat -c %U:%G $D | tr -d '\r')
printf "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"mode\">TV</string>\n</map>\n" > dm.xml
adb shell mkdir -p $D/shared_prefs; adb push dm.xml $D/shared_prefs/device_mode.xml; adb shell "chown $U $D/shared_prefs $D/shared_prefs/device_mode.xml; chmod 771 $D/shared_prefs; chmod 660 $D/shared_prefs/device_mode.xml; restorecon -R $D/shared_prefs"; adb shell ls -lZ $D/shared_prefs
