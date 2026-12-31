# Which clock the kernel took, and what a reading of it costs.
from osnova import *
print(sh('cat /proc/cmdline')[:160],flush=True)
rec('clock',sh('cat /sys/devices/system/clocksource/clocksource0/current_clocksource'),BOX); rec('dmesg',json.dumps(sh('dmesg | grep -iE "tsc|clocksource: Switched"')[:900]))
rec('100 dates, s',sh('time (for i in $(seq 1 300); do read x < /proc/uptime; done)')[:200])
