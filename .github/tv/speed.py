# The same steps on several apks in turn, on a weak box: two cores, 1 GB. Prints one line a measure.
import json,os,statistics
from dec26 import *
import dec26
LIGHT=os.environ.get('TV')=='speed-2'
OUTF=open('out/speed.txt','a',encoding='utf8')
def rec(v,k,x): print('NUM',v,k,x,flush=True); print(v,k,json.dumps(x,ensure_ascii=False),file=OUTF,flush=True)
def frames(secs,act):
    # what the frames cost while act runs, and how long after the first press the picture last changed
    sh(f'dumpsys gfxinfo {P} reset >/dev/null'); act(); time.sleep(secs); g=sh(f'dumpsys gfxinfo {P} framestats'); num=lambda p:(re.search(p,g) or [0,'-1'])[1]
    rows=[]; head=None
    for l in g.splitlines():
        c=l.strip().rstrip(',').split(',')
        if c[0]=='Flags': head=c
        elif head and len(c)==len(head) and c[0].isdigit(): rows.append(dict(zip(head,map(int,c))))
    inp=[r['OldestInputEvent'] for r in rows if 0<r['OldestInputEvent']<9e18]; last=0
    if inp:
        t=inp[0]; last=0
        for r in sorted(rows,key=lambda r:r['FrameCompleted']):
            if r['FrameCompleted']<t: continue
            if last and (r['IntendedVsync']-t)/1e6-last>450: break
            last=(r['FrameCompleted']-t)/1e6
    return {'frames':int(num(r'Total frames rendered: (\d+)')),'janky':int(num(r'Janky frames: (\d+)')),'p50':int(num(r'50th percentile: (\d+)')),'p90':int(num(r'90th percentile: (\d+)')),'p95':int(num(r'95th percentile: (\d+)')),'p99':int(num(r'99th percentile: (\d+)')),'settled':round(last)}
def hold(code,secs): sh(f'for e in /dev/input/event*; do sendevent $e 1 {code} 1; sendevent $e 0 0 0; done; sleep {secs}; for e in /dev/input/event*; do sendevent $e 1 {code} 0; sendevent $e 0 0 0; done')
def logs(): return sh("logcat -d | grep -aE 'OwnTVPerf|parse end|M3U phase end|totalMs|EpgRepository|ensureContentIndexes end|Skipped [0-9]+' | tail -400")
def cold():
    sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); c=sh(f'cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {P} | tail -1').strip()
    m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {c}')); time.sleep(8); l=logs(); p=re.findall(r'OwnTVPerf\s*:\s*(.*)',l); return int(m[1]) if m else -1,p[:12],sum(map(int,re.findall(r'Skipped (\d+)',l)))
def words(n):
    r=dump(); return [] if r is None else [label(x)[:30] for x in r.iter('node') if label(x)!='|'][:n]
def measure(v,n,first):
    adb('uninstall',P); say(v,adb('install',f'a/{v}.apk')); sh(f'cmd package compile -m speed-profile -f {P}'); sh('logcat -c'); t=time.time(); dec26.WARM=False
    fresh('http://10.0.2.2:8000/big.m3u'); see('^(Ваши каналы|Все каналы)[|]',200); rec(v,'import: from the wizard to the list, s',round(time.time()-t))
    for i in range(40):
        l=logs()
        if re.search(r'EPG channel prune|EPG analyze|EPG prune',l): break
        time.sleep(5)
    time.sleep(20); l=logs(); open(f'out/log-{v}-{n}.txt','w',encoding='utf8').write(l)
    for k,p in (('m3u parse, ms',r'parse end entries=\d+ totalMs=(\d+)'),('m3u whole, ms',r'M3U phase end .*?ms=(\d+)'),('indexes, ms',r'ensureContentIndexes end ms=(\d+)')): m=re.findall(p,l); rec(v,k,list(map(int,m)))
    if LIGHT:
        # only what the remote feels, many times over: the arrow held down the list and up again
        rec(v,'cold start, ms',[cold()[0] for i in range(6)]); start(); key(20,20,wait=.5); r=[frames(1,lambda:hold(108 if i%2==0 else 103,5)) for i in range(10)]
        def out(tag,r):
            for x in r: x['janky %']=round(100*x['janky']/max(1,x['frames']),1)
            for k in ('p50','p90','p95','p99','janky %','frames'): z=[x[k] for x in r]; rec(v,f'{tag}, {k}',[statistics.median(z),(min if k=='frames' else max)(z),z])
        out('arrow held on the list',r); snap(f'sp-{v}-list')
        out('page key held on the list',[frames(1,lambda:hold(109 if i%2==0 else 104,3)) for i in range(6)])
        store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); key(20,20,wait=.5); snap(f'sp-{v}-over')
        out('arrow held over the live picture',[frames(1,lambda:hold(108 if i%2==0 else 103,5)) for i in range(8)]); snap(f'sp-{v}-over2'); store('live_keys',''); return
    c=[cold() for i in range(6)]; rec(v,'cold start, ms',[x[0] for x in c]); rec(v,'cold start steps',c[-1][1]); rec(v,'cold start skipped frames',[x[2] for x in c])
    put('owntv_locale','<string name="ui_language">de</string>'); c=[cold() for i in range(6)]; rec(v,'cold start in German, ms',[x[0] for x in c]); rec(v,'words on it',words(4)); snap(f'sp-{v}-german'); put('owntv_locale','<string name="ui_language"></string>'); start()
    snap(f'sp-{v}-list'); m=sh(f'dumpsys meminfo {P} | grep -m1 -E "TOTAL"').split(); rec(v,'memory on the list, MB',int(m[1])//1024 if len(m)>1 and m[1].isdigit() else -1)
    rec(v,'arrow held on the list 6 s',frames(1,lambda:hold(108,6)))
    rec(v,'page keys on the list',frames(1,lambda:key(*[166]*6,wait=.35)))
    r=[]
    for i in range(5):
        key(21,wait=2.5); key(20,wait=.8); r.append(frames(2,lambda:key(23,wait=0)))
    snap(f'sp-{v}-cat'); rec(v,'category opened, settled ms',[x['settled'] for x in r]); rec(v,'category opened, p95 ms',[x['p95'] for x in r])
    start(); store('live_keys','OK=GUIDE'); full(); r=[]
    for i in range(4): r.append(frames(4,lambda:key(23,wait=0))); (snap(f'sp-{v}-guide') if i==0 else None); g=frames(1,lambda:hold(108,4)) if i==3 else None; key(4,wait=3)
    rec(v,'guide opened, settled ms',[x['settled'] for x in r]); rec(v,'guide opened, p95 ms',[x['p95'] for x in r]); rec(v,'arrow held in the guide 4 s',g); store('live_keys','')
still(True); over=int(sh('grep MemTotal /proc/meminfo').split()[1])//1024-1000
say('hog',sh(f'mkdir -p /data/local/hog; mount -t tmpfs -o size={over+20}m tmpfs /data/local/hog && dd if=/dev/zero of=/data/local/hog/z bs=1048576 count={over} 2>&1 | tail -1') if over>30 else '')
vs=sys.argv[1].split(',')
if LIGHT: import skor; skor.main(vs); sys.exit(0)
for n in range(1):
    for v in vs: part(lambda:measure(v,n,n==0))
sys.exit(0)
