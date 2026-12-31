# medl.py <часть пути браузера> <во сколько раз>: процессы вкладки работают 1 мс из каждых N (SIGSTOP / SIGCONT).
import os, signal, sys, time
part, rate = sys.argv[1], float(sys.argv[2]); pids = []; seen = 0.0; go = True
def stop(*a):
    global go
    go = False
signal.signal(signal.SIGTERM, stop); signal.signal(signal.SIGINT, stop)
def find():
    out = []
    for p in os.listdir('/proc'):
        if not p.isdigit(): continue
        try: c = open('/proc/%s/cmdline' % p, 'rb').read().decode('utf8', 'replace')
        except OSError: continue
        if part in c and '--type=renderer' in c and 'python' not in c and 'docker' not in c and 'xvfb' not in c: out.append(int(p))
    return out
def send(s):
    for p in pids:
        try: os.kill(p, s)
        except OSError: pass
try:
    while go:
        if time.time() - seen > 1: pids = find(); seen = time.time()
        if not pids: time.sleep(0.05); continue
        send(signal.SIGCONT); time.sleep(0.001); send(signal.SIGSTOP); time.sleep(0.001 * (rate - 1))
finally: send(signal.SIGCONT)
