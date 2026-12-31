# Замедление вкладки: 1,2 мс работы и пауза; medl.py <часть пути> <во сколько раз>
import os, signal, sys, time
part, rate = sys.argv[1], float(sys.argv[2]); pids = []; seen = 0.0
def stop(*a): raise SystemExit
signal.signal(signal.SIGTERM, stop)
def find():
    out = []
    for p in os.listdir('/proc'):
        if not p.isdigit(): continue
        try: c = open('/proc/%s/cmdline' % p, 'rb').read().decode('utf8', 'replace')
        except OSError: continue
        if part in c.split('\0')[0] and '--type=renderer' in c: out.append(int(p))
    return out
def send(s):
    for p in pids:
        try: os.kill(p, s)
        except OSError: pass
try:
    while True:
        if time.time() - seen > 1: pids = find(); seen = time.time()
        if not pids: time.sleep(0.05); continue
        send(signal.SIGCONT); time.sleep(0.0012); send(signal.SIGSTOP); time.sleep(0.0012 * (rate - 1))
finally: send(signal.SIGCONT)
