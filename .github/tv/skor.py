# How the channel list goes under a held arrow: what the main thread does in a frame, the processor time of a step,
# and how many rows go by in five seconds. The first number of a build's list is what a person sees.
import glob,json,lzma,os,statistics,subprocess
from dec26 import *
import dec26
T0=time.time(); LIMIT=float(os.environ.get('LIMIT_MIN','34'))*60
OUTF=open('out/speed.txt','a',encoding='utf8')
NAME=re.compile(r'(?:Первый канал|Россия 1 HD|Матч ТВ|ТНТ4 HD|Discovery Channel|Eurosport 2|Звезда|Кинохит) (\d+)')
def rec(v,k,x): print('NUM',v,k,x,flush=True); print(v,k,json.dumps(x,ensure_ascii=False),file=OUTF,flush=True)
def late(): return time.time()-T0>LIMIT
def device(code):
    # one device alone: the same key held on two of them repeats twice
    dev=None; h='%04x'%code
    for l in sh('getevent -p').splitlines():
        m=re.search(r'add device \d+: (\S+)',l)
        if m: dev=m[1]; on=False
        if 'KEY (0001)' in l: on=True
        elif re.match(r'\s+\w+ \(\d{4}\)',l): on=False
        if dev and on and re.search(rf'\b{h}\b',l.split(':',1)[-1]): return dev
def ev(dev,code,v): return f'sendevent {dev} 1 {code} {v}; sendevent {dev} 0 0 0; '
def hold(code,secs): d=device(code); sh(ev(d,code,1)+f'sleep {secs}; '+ev(d,code,0))
def taps(code,n): d=device(code); sh(f'for i in $(seq {n}); do '+ev(d,code,1)+'sleep 0.06; '+ev(d,code,0)+'sleep 0.14; done')
def page(way,n): sh('input keyevent '+' '.join(['166' if way=='up' else '167']*n))
def pid(): return sh(f'pidof {P}').split()[0]
def cpu(p):
    # processor time of every thread, ms
    a=sh(f"cd /proc/{p}/task && for f in *; do echo \"$f|$(cat $f/comm)|$(cat $f/schedstat)\"; done"); r={}
    for l in a.splitlines():
        x=l.split('|')
        if len(x)==3 and x[2]: r[x[0]]=(x[1],int(x[2].split()[0])/1e6)
    return r
def spent(a,b,p):
    s={'main':0,'RenderThread':0,'other':0}; top={}
    for t,(n,ms) in b.items():
        d=ms-a.get(t,(n,0))[1]; k='main' if t==p else 'RenderThread' if n=='RenderThread' else 'other'; s[k]+=d
        if k=='other': top[n]=top.get(n,0)+d
    s['top']=sorted(((round(x),n) for n,x in top.items()),reverse=True)[:6]; return s
PARTS=(('wait','IntendedVsync','HandleInputStart'),('input','HandleInputStart','AnimationStart'),('animation','AnimationStart','PerformTraversalsStart'),('layout','PerformTraversalsStart','DrawStart'),('draw','DrawStart','SyncQueued'),('main','HandleInputStart','SyncQueued'),('sync','SyncQueued','IssueDrawCommandsStart'),('render','IssueDrawCommandsStart','FrameCompleted'),('whole','IntendedVsync','FrameCompleted'))
def cut(g):
    rows=[]; head=None
    for l in g.splitlines():
        c=l.strip().rstrip(',').split(',')
        if c[0]=='Flags': head=c
        elif head and len(c)==len(head) and c[0].isdigit():
            r=dict(zip(head,map(int,c)))
            if r['Flags']==0 and r['FrameCompleted']>r['IntendedVsync']: rows.append(r)
    out={}
    for k,a,b in PARTS:
        z=sorted((r[b]-r[a])/1e6 for r in rows); out[k]=[round(statistics.median(z),1),round(z[int(len(z)*.95)],1)] if z else [-1,-1]
    out['listed']=len(rows); return out
def row():
    for i in range(3):
        r=dump()
        if r is None: time.sleep(1); continue
        for n in r.iter('node'):
            if n.get('focused')=='true':
                m=NAME.search(' '.join(label(x) for x in n.iter('node')))
                if m: return int(m[1])
        time.sleep(1)
def rows_on(): r=dump(); return 0 if r is None else len(NAME.findall(' '.join(label(n) for n in r.iter('node'))))
def once(act,settle=1):
    p=pid(); a=row(); t0=time.time(); c=cpu(p); sh(f'dumpsys gfxinfo {P} reset >/dev/null'); act(); took=time.time()-t0; time.sleep(settle); g=sh(f'dumpsys gfxinfo {P} framestats'); s=spent(c,cpu(p),p); b=row()
    m=re.search(r'Total frames rendered: (\d+)',g); x=cut(g); x.update(frames=int(m[1]) if m else -1,at=[a,b],secs=round(took,1),rows=abs(b-a) if a and b else None,cpu={k:(round(v) if k!='top' else v) for k,v in s.items()}); return x
def told(v,tag,r):
    for x in r: rec(v,tag+' . one',x)
    z=[x for x in r if x['rows']]
    if not z: rec(v,tag+': rows not read',len(r)); return
    med=lambda f:round(statistics.median(f(x) for x in z),1); worst=lambda f,g:round(g(f(x) for x in z),1)
    rec(v,tag+': rows in 5 s',[med(lambda x:x['rows']),worst(lambda x:x['rows'],min),[x['rows'] for x in z]])
    rec(v,tag+': frames a row',med(lambda x:x['frames']/x['rows'])); rec(v,tag+': frames',med(lambda x:x['frames']))
    for k,_,_ in PARTS: rec(v,f'{tag}: {k}, ms a frame [median, p95]',[med(lambda x:x[k][0]),med(lambda x:x[k][1])])
    for k in ('main','RenderThread','other'): rec(v,f'{tag}: processor, {k}, ms a row [median, worst]',[med(lambda x:x['cpu'][k]/x['rows']),worst(lambda x:x['cpu'][k]/x['rows'],max)])
def profile(v,tag):
    # who takes the main thread: java by samples, native by the processor clock
    p=pid(); f=f'/data/local/tmp/{tag}.trace'; sh(f'touch {f}; chmod 666 {f}'); SP or say(sh(f'am profile start --sampling 1000 {p} {f}'))
    if not SP: hold(108,6); say(sh(f'am profile stop {p}')); time.sleep(5); adb('pull',f,f'out/{v}-{tag}.trace')
    if SP:
        sh('rm -f /data/local/tmp/*.data'); q=subprocess.Popen(['adb','shell',f'cd /data/local/tmp; ./simpleperf record -t {p} -e cpu-clock -f 2000 --call-graph dwarf,16384 --duration 6 -o g.data 2>&1 | tail -3'],stdout=subprocess.PIPE); time.sleep(.5); hold(108,6); say(q.communicate(timeout=170)[0].decode()[-300:])
        try: open(f'out/{v}-{tag}-tree.txt.xz','wb').write(lzma.compress(subprocess.run(['adb','exec-out','cd /data/local/tmp; ./simpleperf report-sample --show-callchain -i g.data 2>/dev/null'],capture_output=True,timeout=240).stdout,preset=2))
        except Exception as e: say('no tree',repr(e))
        q=subprocess.Popen(['adb','shell',f'cd /data/local/tmp; ./simpleperf record -p {p} -e cpu-clock -f 1000 --duration 7 -o p.data 2>&1 | tail -3'],stdout=subprocess.PIPE); time.sleep(.5); hold(103,6); say(q.communicate(timeout=100)[0].decode()[-300:])
        open(f'out/{v}-{tag}-native.txt','w',encoding='utf8').write(sh('cd /data/local/tmp; ./simpleperf report -i p.data --sort comm 2>&1 | head -40; ./simpleperf report -i p.data --sort comm,dso 2>&1 | head -60; ./simpleperf report -i p.data --sort comm,dso,symbol 2>&1 | head -260'))
SP=None
def tools():
    global SP
    z=sorted(glob.glob(os.environ.get('ANDROID_HOME','')+'/ndk/*/simpleperf/bin/android/x86_64/simpleperf'))
    if z: adb('push',z[-1],'/data/local/tmp/simpleperf'); sh('chmod 755 /data/local/tmp/simpleperf; setprop security.perf_harden 0'); SP=z[-1]
    say('simpleperf',SP)
def compiled(): sh(f'am force-stop {P}'); say(sh(f'cmd package compile -m speed-profile -f {P}'),sh(f'dumpsys package {P} | grep -E "status=|compilation" | head -3'))
def ready(v,first):
    adb('uninstall',P); say(v,adb('install',f'a/{v}.apk')); sh('logcat -c'); t=time.time(); dec26.WARM=False
    fresh('http://10.0.2.2:8000/big.m3u'); see('^(Ваши каналы|Все каналы)[|]',200)
    for i in range(40):
        if re.search(r'EPG channel prune|EPG analyze|EPG prune',sh("logcat -d | grep -a EPG | tail -200")): break
        time.sleep(5)
    time.sleep(15); compiled(); rec(v,'ready, s',round(time.time()-t))
def panel():
    store('live_keys','OK=CHANNEL_LIST'); full(); time.sleep(3)
    for i in range(4):
        key(23,wait=4); n=rows_on(); say('panel, rows on it',n); shot(f'f-panel-try{i}')
        if n>=5: return True
def measure(v,n,last):
    ready(v,n==0); still(False); start(); key(20,20,wait=.6); say('cursor',row())
    hold(108,2); r=[once(lambda:hold(108 if i%2==0 else 103,5)) for i in range(8)]; told(v,'list',r); snap(f'sp-{v}{n}-list')
    r=[once(lambda:page('down' if i%2==0 else 'up',25)) for i in range(4)]; told(v,'page key, 25 presses',r)
    a=row(); page('down',1); time.sleep(1); rec(v,'one press of the page key, from and to',[a,row()]); page('up',1); time.sleep(1); rec(v,'and one up',row())
    if late(): return
    if panel():
        snap(f'sp-{v}{n}-over'); hold(108,2); r=[]
        for i in range(6): r.append(once(lambda:hold(108 if i%2==0 else 103,5)))
        told(v,'over the picture',r); snap(f'sp-{v}{n}-over2')
    store('live_keys','')
# --- nothing lost: the cursor is where the presses took it, and every row on the screen is there
def press(codes,gap=.07):
    d=device(108); sh(''.join(ev(d,c,1)+'sleep 0.04; '+ev(d,c,0)+f'sleep {gap}; ' for c in codes)); time.sleep(1.5)
def seen():
    r=dump(); return [] if r is None else [int(x) for x in NAME.findall(' '.join(label(n) for n in r.iter('node') if NAME.match(label(n)) and 'Передача' not in label(n)))]
def moving(tag,code,secs):
    # pictures taken while the key is still held
    import threading
    t=threading.Thread(target=hold,args=(code,secs)); t.start(); time.sleep(1)
    for i in range(3):
        b=adb('exec-out','screencap -p',out=True); im=cv2.imdecode(np.frombuffer(b,np.uint8),1)
        if im is not None: cv2.imwrite(f'out/m-{tag}-{i}.jpg',cv2.resize(im,None,fx=.5,fy=.5,interpolation=cv2.INTER_AREA),[1,82])
    t.join(); time.sleep(1.5)
def state(v,k,want=None):
    a=row(); z=seen(); whole=len(z)>=7 and all(y-x==1 for x,y in zip(z,z[1:])); good=a is not None and (want is None or a==want) and whole
    say('PASS' if good else 'FAIL',v,k,'row',a,'want',want,'rows on screen',z,'' if a else 'focus: '+focused()[:150]); print('PASS' if good else 'FAIL',v,k,a,want,z,file=OUTF,flush=True); shot(f'f-c-{v}-{re.sub("[^a-z0-9]+","-",k)}'); return a
def walk_list(v,where):
    import random
    rnd=random.Random(7); hold(108,2.5); time.sleep(1.5); a=state(v,where+' start') or 0
    for i in range(3):
        c=[rnd.choice((108,108,103)) for _ in range(24)]+[103,108]*6; press(c,.03 if i==2 else .07); a=state(v,f'{where} quick presses {i}',a+c.count(108)-c.count(103)) or a
    for i in range(3): hold(108,1.2); hold(103,.8)
    time.sleep(1.5); state(v,where+' turned round')
    moving(f'{v}-{where}-down',108,5); state(v,where+' after down'); moving(f'{v}-{where}-up',103,3); state(v,where+' after up')
def check(v):
    ready(v,False); still(False); store('cyclic_scroll',False); start(); walk_list(v,'list')
    hold(103,9); time.sleep(1.5); say(v,'top, held up: focus',focused()[:120]); shot(f'f-c-{v}-top'); key(20,wait=1.5); state(v,'list from the top down',None)
    store('cyclic_scroll',True); start(); key(20,wait=1); hold(103,2); time.sleep(1); say(v,'over the list',focused()[:120])
    key(19,wait=3); a=state(v,'list circle to the last',20000)
    if a==20000: key(20,wait=2); state(v,'list circle to the first',1); hold(103,1); key(19,wait=3); state(v,'list last again',20000)
    moving(f'{v}-end-up',103,4); b=state(v,'list up from the end'); hold(108,7); time.sleep(1.5); state(v,'list held down stops at the end',20000)
    if panel():
        walk_list(v,'over'); hold(103,9); time.sleep(1.5); state(v,'over top, held up',1); key(19,wait=3); a=state(v,'over circle to the last'); moving(f'{v}-over-end-up',103,3); state(v,'over up from the end'); hold(108,6); time.sleep(1.5); state(v,'over held down stops at the end',a); key(20,wait=3); state(v,'over circle to the first',1)
    c=sh('logcat -d -b crash'); say('CRASH' if P in c else 'no crash',v); P in c and open(f'out/crash-{v}.txt','w').write(c)
def main(order):
    os.environ.get('TV')=='speed-2' and os.path.exists('g/mapping.txt') and subprocess.run('xz -T0 -3 -c g/mapping.txt > out/mapping.xz',shell=True)
    f='.github/tv/order.txt'; order=open(f).read().split() if os.path.exists(f) else order
    for v in {x for x in order if x.isdigit()}: subprocess.run(['gh','run','download',v,'-R',os.environ['GITHUB_REPOSITORY'],'-n','apk','-D','h'+v]); os.replace(f'h{v}/new.apk',f'a/{v}.apk')
    tools()
    for n,v in enumerate(order):
        if late(): say('out of time before',v); break
        part(lambda:check(v) if os.environ.get('TV')=='speed-4' else measure(v,n,False))
