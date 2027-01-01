set -u; P=uz.skmate.iptv; mkdir -p out
up() { timeout 900 adb wait-for-device; for i in $(seq 300); do [ "$(timeout 20 adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && break; sleep 2; done; sleep 20; adb root; sleep 4; adb wait-for-device; }
up
# Now and then the kernel does not find the fast clock at the start: then the whole measurement would count the reading of the slow one.
for i in 1 2 3 4 5 6 7 8; do c=$(adb shell cat /sys/devices/system/clocksource/clocksource0/current_clocksource | tr -d '\r'); [ "${c:-tsc}" = tsc ] && break; echo "slow clock $c, once more"; adb emu kill; sleep 15; pkill -9 qemu-system; sleep 3; bash .github/tv/emu.sh; up; done
[ "${c:-tsc}" = tsc ] || { echo slow clock left > out/clock.txt; [ "${ANYCLOCK:-}" = 1 ] || exit 3; }
adb remount; [ "${GITHUB_OPEN:-}" = 1 ] || adb shell 'for h in github.com api.github.com raw.githubusercontent.com objects.githubusercontent.com skmate.uz www.skmate.uz; do echo 127.0.0.1 $h >> /system/etc/hosts; done'; adb logcat -G 16M; adb shell settings put secure show_ime_with_hard_keyboard 0
# Reading the clock costs tens of microseconds with the emulator's own source of it (hpet), and a million readings hide the app's work.
adb shell 'cd /sys/devices/system/clocksource/clocksource0; echo clocks: $(cat available_clocksource), was $(cat current_clocksource); for c in kvm-clock tsc; do grep -qw $c available_clocksource && echo $c > current_clocksource && break; done; echo clock now: $(cat current_clocksource)' | tee out/clock.txt; adb shell 'dmesg | grep -iE "clocksource|tsc" | head -12' >> out/clock.txt; adb logcat -c
adb shell wm size ${SIZE:-1920x1080}; adb shell wm density ${DENS:-285}; adb shell 'grep -E "MemTotal|MemAvail" /proc/meminfo; nproc; getprop ro.build.version.sdk' | tee out/box.txt
timeout 60 python3 -c "import numpy,cv2,PIL"; timeout ${LIMIT:-9600} python3 .github/tv/$SCRIPT.py $1; r=$?; adb logcat -d > out/log.txt; cp w/srv.log out/srv.txt; sed -i -E 's/(api_key|token|password|username)=[^& "]+/\1=X/g' out/*.txt; gzip -f out/log.txt out/samples.txt out/srv.txt 2>/dev/null; exit $r
