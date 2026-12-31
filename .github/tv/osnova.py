# What the measuring scripts share: the remote through sendevent, the cost by threads, the collector's log, frames of the video.
import collections,json,os,re,subprocess,sys,time
from feat import *
import dec26
from dec26 import focused
HZ=int(sh('getconf CLK_TCK') or 100); DOWN,UP,LEFT,RIGHT,OK=108,103,105,106,28; T=1000/60
OUTF=open('out/num.txt','a',encoding='utf8')
def rec(*a): print('NUM',*a,flush=True); print(*a,file=OUTF,flush=True)
def remote():
    dev=None
    for l in sh('getevent -lp').splitlines():
        m=re.search(r'add device \d+: (\S+)',l); dev=m[1] if m else dev
        if re.search(r'\bKEY_DOWN\b',l): return dev
BOX=f"{int(re.search(r'\d+',sh('grep MemTotal /proc/meminfo'))[0])/1048576:.1f} ГБ, ядер {sh('grep -c ^processor /proc/cpuinfo')}"
D=remote(); say('keys go through',D)
one=lambda k,v:f'sendevent {D} 1 {k} {v}; sendevent {D} 0 0 0; '
def tap1(k): return one(k,1)+'sleep 0.05; '+one(k,0)
def taps(ks,gap): sh(''.join(tap1(k)+f'sleep {gap}; ' for k in ks))
def hold(k,secs): sh(one(k,1)+f'sleep {secs}; '+one(k,0)); time.sleep(.5)
def pid(): p=sh(f'pidof {P}').split(); return p[0] if p else None
def ticks(l): a=l.rpartition(')')[2].split(); return (int(a[11])+int(a[12]))*1000//HZ if len(a)>12 else 0
def threads():
    # The process as a whole and its threads by kind, ms of processor since the start.
    p=pid(); r=collections.Counter()
    if not p: return r
    r['all']=ticks(sh(f'cat /proc/{p}/stat'))
    for l in sh(f'cat /proc/{p}/task/*/stat 2>/dev/null').splitlines():
        n=l[l.find('(')+1:l.rfind(')')]
        k='main' if l.startswith(p+' ') else 'render' if n=='RenderThread' else 'gc' if n in('HeapTaskDaemon','FinalizerDaemon','ReferenceQueueD') else 'work' if n.startswith(('DefaultDispatch','quiet-refresh')) else 'jit' if n.startswith('Jit') else 'other'
        r[k]+=ticks(l)
    return r
def minus(a,b): return {k:a[k]-b[k] for k in ('all','main','work','gc','jit','render')}
def collector(l):
    # "... GC freed ... paused 1.2ms total 180ms": ART tells of the long ones only.
    n=pause=total=0; ms=lambda x,u:float(x)*{'us':.001,'ms':1,'s':1000}[u]
    for m in re.finditer(r'GC freed .*?paused ([^t]*?) ?total ([\d.]+)(us|ms|s)\b',l): n+=1; total+=ms(m[2],m[3]); pause+=sum(ms(a,b) for a,b in re.findall(r'([\d.]+)(us|ms|s)',m[1]))
    return {'gc n':n,'gc paused':round(pause),'gc total':round(total)}
def gfx():
    g=sh(f'dumpsys gfxinfo {P}'); num=lambda p:int((re.search(p,g) or [0,'-1'])[1]); return {'drawn':num(r'Total frames rendered: (\d+)'),'p50':num(r'50th percentile: (\d+)'),'p95':num(r'95th percentile: (\d+)'),'p99':num(r'99th percentile: (\d+)')}
def fresh0(): sh(f'dumpsys gfxinfo {P} reset >/dev/null')
def video(secs):
    # When the frames of the picture came to the screen, asked for every 3 s: 128 of them are kept.
    t=time.time(); got=set(); name=''; up0=float(sh('cat /proc/uptime').split()[0]); looks=[]
    while time.time()-t<secs:
        if not name: name=next((l for l in sh('dumpsys SurfaceFlinger --list').splitlines() if l.startswith('SurfaceView') and P in l),'')
        if name:
            for l in sh(f"dumpsys SurfaceFlinger --latency '{name}'").splitlines()[1:]:
                x=l.split()
                if len(x)==3 and 0<int(x[1])<9e18: got.add(int(x[1]))
        looks.append(time.time()); time.sleep(2)
    s=sorted(got); g=[(b-a)/1e6 for a,b in zip(s,s[1:])]
    return {'video frames':len(s),'video gaps>100':sum(x>100 for x in g),'video gaps>500':sum(x>500 for x in g),'video worst':round(max(g)) if g else -1,'gaps at':[[round(a/1e9-up0,1),round((b-a)/1e6)] for a,b in zip(s,s[1:]) if b-a>5e8][:12],'longest between looks':round(max([b-a for a,b in zip(looks,looks[1:])] or [0]),1),'reconnects':re.findall(r'(\d\d:\d\d:\d\d)[^\n]*?(reconnect \d+[^\n]*|cannot show this channel[^\n]*)',sh("logcat -d | grep -a LivePreviewEngine"))[-12:]}
def launcher():
    # Android 7 has no resolve-activity.
    a=launcher_(); return a if a.startswith(P+'/') else (re.findall(re.escape(P)+r'/[\w.$]+',sh(f"dumpsys package {P} | grep -A3 'android.intent.action.MAIN'")) or [a])[0]
def launcher_(): return sh(f'cmd package resolve-activity --brief -c android.intent.category.LEANBACK_LAUNCHER {P} | tail -1').strip() or sh(f'cmd package resolve-activity --brief {P} | tail -1').strip()
def crash(tag):
    c=sh('logcat -d -b crash')
    if P in c: rec(tag,'CRASH',json.dumps(c[-3000:]))
