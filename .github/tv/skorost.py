# One set of steps on several apks in turn: two cores, 2 GB. One line a measure in out/speed.txt.
import json,os,statistics
from dec26 import *
import dec26
OUTF=open('out/speed.txt','a',encoding='utf8'); HZ=100
def rec(v,k,x): print('NUM',v,k,json.dumps(x,ensure_ascii=False),flush=True); print(v,k,json.dumps(x,ensure_ascii=False),file=OUTF,flush=True)
def cpu():
    p=sh(f'pidof {P}').split(); p=p[0] if p else '0'; r=[]
    for f in (f'/proc/{p}/stat',f'/proc/{p}/task/{p}/stat'):
        s=sh(f'cat {f}').rpartition(')')[2].split(); r.append((int(s[11])+int(s[12]))*1000//HZ if len(s)>12 else 0)
    return r
def frames(secs,act):
    sh(f'dumpsys gfxinfo {P} reset >/dev/null'); c=cpu(); act(); time.sleep(secs); e=cpu(); g=sh(f'dumpsys gfxinfo {P} framestats'); num=lambda p:int((re.search(p,g) or [0,'-1'])[1])
    rows=[]; head=None
    for l in g.splitlines():
        c0=l.strip().rstrip(',').split(',')
        if c0[0]=='Flags': head=c0
        elif head and len(c0)==len(head) and c0[0].isdigit(): rows.append(dict(zip(head,map(int,c0))))
    ui=sorted((r['SyncQueued']-r['HandleInputStart'])/1e6 for r in rows if r['SyncQueued']>r['HandleInputStart']>0); q=lambda f:round(ui[min(len(ui)-1,int(len(ui)*f))],1) if ui else -1
    # Newer systems do not tell when the key came: from the first frame that answers it, then.
    inp=[r['OldestInputEvent'] for r in rows if 0<r.get('OldestInputEvent',0)<9e18] or [r['IntendedVsync'] for r in rows[:1]]; last=0
    if inp:
        t=inp[0]
        for r in sorted(rows,key=lambda r:r['FrameCompleted']):
            if r['FrameCompleted']<t: continue
            if last and (r['IntendedVsync']-t)/1e6-last>450: break
            last=(r['FrameCompleted']-t)/1e6
    n=num(r'Total frames rendered: (\d+)'); j=num(r'Janky frames: (\d+)')
    return {'frames':n,'janky%':round(100*j/n,1) if n>0 else -1,'p50':num(r'50th percentile: (\d+)'),'p95':num(r'95th percentile: (\d+)'),'ui50':q(.5),'ui95':q(.95),'settled':round(last),'cpu':e[0]-c[0],'main':e[1]-c[1]}
def hold(code,secs): sh(f'for e in /dev/input/event*; do sendevent $e 1 {code} 1; sendevent $e 0 0 0; done; sleep {secs}; for e in /dev/input/event*; do sendevent $e 1 {code} 0; sendevent $e 0 0 0; done')
def mid(v,k,rows): rec(v,k,{x:statistics.median([r[x] for r in rows]) for x in rows[0]})
def cold():
    sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); c=sh(f'cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {P} | tail -1').strip()
    m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {c}')); time.sleep(9); u=cpu(); l=sh("logcat -d | grep -aE 'OwnTVPerf|Skipped [0-9]+'"); return int(m[1]) if m else -1,u,sum(map(int,re.findall(r'Skipped (\d+)',l))),re.findall(r'OwnTVPerf\s*:\s*(.*)',l)
def memory(v,k):
    m=sh(f'dumpsys meminfo {P}'); g=lambda p:int((re.search(p,m) or [0,'-1024'])[1])//1024; rec(v,k,{'pss':g(r'TOTAL[: ]+(\d+)'),'java':g(r'Java Heap: +(\d+)'),'native':g(r'Native Heap: +(\d+)'),'graphics':g(r'Graphics: +(\d+)')})
def round_(v,t):
    c=[cold() for i in range(5)]; rec(v,t+'cold start, ms',[x[0] for x in c]); rec(v,t+'cold start cpu/main, ms',[x[1] for x in c]); rec(v,t+'cold skipped',[x[2] for x in c]); rec(v,t+'cold steps',c[-1][3][:16])
    time.sleep(6); key(20,20,wait=.5); snap(f'{v}-{t[:5]}list'); r=[frames(1,lambda:hold(108 if i%2==0 else 103,5)) for i in range(6)]; rec(v,t+'list first hold',r[0]); mid(v,t+'list held',r[1:])
    mid(v,t+'list steps',[frames(1,lambda:key(*[20 if i%2==0 else 19]*8,wait=.25)) for i in range(4)])
    memory(v,t+'memory after list')
    r=[]
    for i in range(6): r.append(frames(1.2,lambda:key(21 if i%2==0 else 22,wait=0)))
    snap(f'{v}-{t[:5]}side'); mid(v,t+'left and right',r); r=[]
    for i in range(4):
        key(21,wait=2); key(20,wait=.8); r.append(frames(2,lambda:key(23,wait=0)))
    snap(f'{v}-{t[:5]}cat'); mid(v,t+'category opened',r); r=[]
    for i in range(4):
        key(21,wait=1.5); r.append(frames(1.2,lambda:key(21,wait=0)));
        if i==0: snap(f'{v}-{t[:5]}menu'); mid(v,t+'menu held',[frames(1,lambda:key(*[20,20,19,19],wait=.25))])
        key(22,wait=1.2); key(22,wait=1.2)
    mid(v,t+'menu opened',r); start(); store('live_keys','OK=GUIDE'); full(); r=[]
    for i in range(4):
        r.append(frames(4,lambda:key(23,wait=0)))
        if i==0: snap(f'{v}-{t[:5]}guide'); rec(v,t+'guide held',frames(1,lambda:hold(108,5))); rec(v,t+'guide sideways',frames(1,lambda:(key(22,wait=.6),key(*[22]*8,wait=.25)))); key(4,wait=3); full()
        else: key(4,wait=3)
    mid(v,t+'guide opened',r); store('live_keys',''); start(); r=[]
    for i in range(3): r.append(frames(3,lambda:(key(23,wait=1.5),key(23,wait=3)))); key(4,wait=3)
    mid(v,t+'channel on full screen',r); memory(v,t+'memory at the end')
def setup(v):
    if not v.endswith('-dm'): return adb('install',f'a/{v}.apk')
    import shutil; b=v[:-3]; os.makedirs('dm',exist_ok=True); shutil.copy(f'a/{b}.apk','dm/base.apk'); shutil.copy(f'a/{b}.0.dm','dm/base.dm')
    return adb('install-multiple','dm/base.apk','dm/base.dm')
def measure(v,n):
    adb('uninstall',P); say(v,setup(v)); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); sh('logcat -c'); t=time.time(); dec26.WARM=False
    fresh('http://10.0.2.2:8000/big.m3u'); see('^(Ваши каналы|Все каналы)[|]',240); rec(v,'import: wizard to list, s',round(time.time()-t))
    for i in range(50):
        l=sh("logcat -d | grep -aE 'EPG channel prune|EPG analyze|EPG prune|M3U phase end|parse end|ensureContentIndexes end'")
        if re.search(r'EPG channel prune|EPG analyze|EPG prune',l): break
        time.sleep(5)
    time.sleep(25); rec(v,'import steps',re.findall(r'(parse end.*|M3U phase end.*|ensureContentIndexes end.*)',l))
    say(sh(f'dumpsys package dexopt | grep -A4 "\\[{P}\\]"'))
    if n!=1: round_(v,'fresh: ')
    if n==2: return
    sh(f'cmd package compile -m speed-profile -f {P}'); say(sh(f'dumpsys package dexopt | grep -A4 "\\[{P}\\]"')); round_(v,'')
    c=sh('logcat -d -b crash'); P in c and rec(v,'CRASH',c[:1500])
if __name__=="__main__": still(True); HZ=int(sh("getconf CLK_TCK") or 100)
if __name__=="__main__":
    for v in sys.argv[1].split(","):
        if os.environ.get("FRESH")=="prof": import skorprof; part(lambda:skorprof.go(v))
        else: part(lambda:measure(v,{"1":0,"only":2}.get(os.environ.get("FRESH"),1)))
