# Walks the unshrunk app the way a viewer does and writes down what it ran: the start by itself, then everything.
from dec26 import *
import dec26
D=f'/data/misc/profiles/cur/0/{P}'; REF=f'/data/misc/profiles/ref/{P}'
def flush():
    p=sh(f'pidof {P}'); sh(f'kill -10 {p}'); time.sleep(6)
def dumpto(name):
    flush(); a=sh(f'pm path {P}').split(':')[1].strip(); say(sh(f'ls -l {D} {REF}'))
    t=sh(f'profman --dump-classes-and-methods --profile-file={D}/primary.prof --apk={a} --dex-location=base.apk > /data/local/tmp/p.txt 2>/data/local/tmp/e.txt; wc -l /data/local/tmp/p.txt; head -c 600 /data/local/tmp/e.txt'); say(name,t); adb('pull','/data/local/tmp/p.txt',f'out/{name}.txt')
def forget(): sh(f'am force-stop {P}'); time.sleep(1); sh(f': > {D}/primary.prof; : > {REF}/primary.prof'); sh(f'cmd package compile -m verify -f {P}')
still(False); fresh('http://10.0.2.2:8000/rich.m3u'); time.sleep(40); snap('pr-0')
forget()
for i in range(3): start(); time.sleep(8); key(20,20,19,wait=.4); flush(); sh(f'am force-stop {P}'); time.sleep(2)
start(); time.sleep(6); dumpto('startup'); full(); key(23,wait=2); key(20,wait=1); key(21,22,22,wait=.6); key(4,4,wait=1.5)
store('live_keys','OK=GUIDE,LEFT=CHANNEL_LIST,RIGHT=HISTORY'); full(); key(23,wait=4); key(*[20]*12,wait=.15); key(*[22]*6,wait=.3); snap('pr-guide'); key(4,wait=2); key(21,wait=2); key(*[20]*8,wait=.15); key(4,wait=1); key(22,wait=2); key(4,wait=1); key(*[166]*4,wait=2)
store('live_keys',''); start(); key(*[20]*40,wait=.12); key(21,wait=1.5); key(*[20]*5,wait=.3); key(23,wait=3); held(); key(4,wait=1); flush()
for n in range(1,9):
    start(); away(n); key(*[20]*4,wait=.4); key(*[22]*4,wait=.4); snap(f'pr-{n}'); key(23,wait=4); key(4,wait=1.5)
start(); away(-2); key(*[20]*30,wait=.2); key(23,wait=2); key(4,wait=1); snap('pr-set'); start(); key(*[20]*20,wait=.1); dumpto('all'); sys.exit(0)
