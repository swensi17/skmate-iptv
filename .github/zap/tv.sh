set +e
if [ "$1" = tv ]; then adb root; sleep 3; adb remount; echo '<permissions><feature name="android.software.leanback"/><feature name="android.hardware.type.television"/></permissions>' > tv.xml; adb push tv.xml /system/etc/permissions/tv.xml; adb shell stop; adb shell start; sleep 5; adb wait-for-device; until [ "$(adb shell getprop init.svc.bootanim | tr -d '\r')" = stopped ]; do sleep 2; done; sleep 15; adb shell wm size 1920x1080; adb shell wm density 320; fi
adb logcat -G 8M; python3 .github/zap/hod.py 2.9.30 2.9.31
