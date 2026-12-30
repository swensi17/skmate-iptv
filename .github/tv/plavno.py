# Scrolling of the hall (Медиатека) and of Films: how the lists move frame by frame and what it costs, with animations and
# without. python3 plavno.py p31,p32 ; a/<name>.apk carry ScrollProbe. In turn, three times, on one emulator and one profile.
import collections,json,os,re,statistics,sys,time
from feat import *
import dec26
from dec26 import focused
HZ=int(sh('getconf CLK_TCK') or 100); DOWN,UP,LEFT,RIGHT=108,103,105,106; T=1000/60; WIDE=int(os.environ.get('WIDE','1920')); K=1920/WIDE
OUTF=open('out/plavno.txt','a',encoding='utf8'); ALL=open('out/samples.txt','a',encoding='utf8')
def rec(*a): print('NUM',*a,flush=True); print(*a,file=OUTF,flush=True)
def remote():
    dev=None
    for l in sh('getevent -lp').splitlines():
        m=re.search(r'add device \d+: (\S+)',l); dev=m[1] if m else dev
        if re.search(r'\bKEY_DOWN\b',l): return dev
D=remote(); say('keys go through',D)
one=lambda k,v:f'sendevent {D} 1 {k} {v}; sendevent {D} 0 0 0; '
def tap1(k): return one(k,1)+'sleep 0.05; '+one(k,0)
def taps(ks,gap): sh(''.join(tap1(k)+f'sleep {gap}; ' for k in ks))
def hold(k,secs): sh(one(k,1)+f'sleep {secs}; '+one(k,0)); time.sleep(.5)
def load():
    pid=sh(f'pidof {P}').split()[0]; ms=lambda s:(lambda a:(int(a[11])+int(a[12]))*1000//HZ)(s.rpartition(')')[2].split()); r={}
    r['cpu']=ms(sh(f'cat /proc/{pid}/stat')); r['main']=ms(sh(f'cat /proc/{pid}/task/{pid}/stat')); r['render']=sum(ms(l) for l in sh(f'cat /proc/{pid}/task/*/stat 2>/dev/null').splitlines() if '(RenderThread)' in l); return r
def samples():
    r=collections.defaultdict(str)
    for m in re.finditer(r'ScrollProbe: ([^|\s]+)\|(\S*)',sh('logcat -d -s ScrollProbe:I')): r[m[1]]+=m[2]
    return {k:[tuple(map(int,x.split(','))) for x in v.split(';') if x.count(',')==2] for k,v in r.items()}
FAR=1080
def moves(s):
    # One movement: from the first changed place till the list rests. The steps of its frames, in pixels of 1920.
    out=[]; cur=[]
    for a,b in zip(s,s[1:]):
        dt=b[0]-a[0]; d=b[1]-a[1]; d=(FAR if d>0 else -FAR) if abs(d)>50000 else d*K
        if cur and dt>400: out.append(cur); cur=[]
        if d or cur: cur.append((dt,d))
        if not b[2] and not d and cur: out.append(cur[:-1]); cur=[]
    if cur: out.append(cur)
    return [m for m in out if sum(abs(d) for _,d in m)>4]
def told(xs):
    ms=[m for s in xs for m in moves(s)]; v=statistics.median
    if not ms: return {'moves':0}
    far=[sum(abs(d) for _,d in m) for m in ms]; big=[max(abs(d) for _,d in m)/f*100 for m,f in zip(ms,far)]; n=[sum(1 for _,d in m if d) for m in ms]
    way=[1 if sum(d for _,d in m)>0 else -1 for m in ms]
    back=sum(1 for m,w in zip(ms,way) for _,d in m if d*w<-2); stops=0; bump=[]
    for m in ms:
        for a,b,c in zip(m,m[1:],m[2:]):
            if a[1] and c[1]: stops+=b[1]==0
            if a[1] and b[1] and c[1] and b[0]>0<a[0]>0 and c[0]>0: bump.append(abs(b[1]/b[0]-(a[1]/a[0]+c[1]/c[0])/2)*T)
    gaps=[dt for m in ms for dt,_ in m[1:]]; bump.sort()
    return {'moves':len(ms),'px':round(v(far)),'frames':v(n),'biggest%':round(v(big)),'oneframe':sum(1 for x in n if x==1),'max px':round(max(abs(d) for m in ms for _,d in m)),'ms':v([sum(dt for dt,_ in m[1:]) for m in ms]),
            'gap50':v(gaps) if gaps else 0,'gapmax':max(gaps) if gaps else 0,'lost':sum(max(0,round(g/T)-1) for g in gaps),'stops':stops,'back':back,'leaps':sum(1 for m in ms for _,d in m if abs(d)==FAR),'bump95':round(bump[int(len(bump)*.95)],1) if bump else 0}
def seg(v,scr,mode,name,act):
    time.sleep(1.5); sh(f'logcat -c; dumpsys gfxinfo {P} reset >/dev/null'); a=load(); act(); b=load(); g=sh(f'dumpsys gfxinfo {P}'); time.sleep(1.2); s=samples()
    num=lambda p:int((re.search(p,g) or [0,'-1'])[1]); r={k:b[k]-a[k] for k in a}; r.update(drawn=num(r'Total frames rendered: (\d+)'),p50=num(r'50th percentile: (\d+)'),p95=num(r'95th percentile: (\d+)'))
    for k,x in s.items(): print(v,scr,mode,name,k,';'.join('%d,%d,%d'%y for y in x),file=ALL,flush=True)
    kinds=collections.defaultdict(list)
    for k,x in s.items(): kinds[k.rsplit('-',1)[0]].append(x)
    for k,xs in kinds.items(): r[k]=told(xs)
    rec(v,scr,mode,name,json.dumps(r,ensure_ascii=False))
def cursor(): sh(f'rm -f /sdcard/u.xml'); return focused()[:70]
def scenario(v,scr,mode):
    g=lambda n,f:seg(v,scr,mode,n,f)
    g('вниз по шагу',lambda:taps([DOWN]*8,.42)); g('вверх по шагу',lambda:taps([UP]*8,.42)); a=cursor()
    g('вправо по шагу',lambda:taps([RIGHT]*12,.42)); b=cursor(); snap(f'{v}-{TURN}-{scr[:3]}-{mode[:3]}-right'); g('влево по шагу',lambda:taps([LEFT]*10,.42)); g('зажата вправо',lambda:hold(RIGHT,2)); c=cursor()
    g('вниз и сразу вправо',lambda:sh(''.join(tap1(DOWN)+'sleep 0.03; '+tap1(RIGHT)+'sleep 0.6; ' for _ in range(5)))); d=cursor()
    g('зажата вниз',lambda:hold(DOWN,4)); e=cursor(); g('зажата вверх',lambda:hold(UP,3)); g('покой',lambda:time.sleep(4)); say('cursor',v,scr,mode,'|',a,'|',b,'|',c,'|',d,'|',e)
WAY={}
def go(section):
    # Found by its words once, by its place in the menu after that.
    scale(False)
    if section in WAY: start(); to_rail(WAY[section]); key(23,wait=10); scale(True); return True
    for i in range(1,9):
        start(); to_rail(i); key(23,wait=20); r=dump(); t='' if r is None else texts(r); say('menu',i,t[:160])
        hall='Медиатека' in t[:200]
        if hall if section=='Медиатека' else t.startswith(section) and not hall: WAY[section]=i; scale(True); return True
    say('not found',section); return False
def scale(on): x=1 if on else 0; sh(f'settings put global animator_duration_scale {x}; settings put global transition_animation_scale {x}; settings put global window_animation_scale {x}')
def flag(k,on):
    # a boolean of the settings
    k=k.encode(); e=b'\x0a'+var(len(k))+k+b'\x12\x02\x08'+bytes([1 if on else 0]); e=b'\x0a'+var(len(e))+e
    f=f'/data/data/{P}/files/datastore/owntv_settings.preferences_pb'; sh(f'am force-stop {P}'); time.sleep(1); o=sh(f'stat -c %U:%G {f}')
    b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
def turn(v,n):
    global TURN; TURN=n
    say(v,'install',adb('install','-r','-d',f'a/{v}.apk')); sh(f'cmd package compile -m speed -f {P}'); sh('setprop log.tag.ScrollProbe DEBUG')
    modes=['с анимацией','без анимации']
    for section in ('Медиатека','Фильмы'):
        for i,mode in enumerate(modes if n%2==0 else modes[::-1]):
            if not go(section): snap(f'{v}-{n}-lost'); continue
            # The pictures are in the cache and the code is warm before anything is counted; the cursor is back on its card.
            taps([DOWN]*8,.5); time.sleep(1); taps([UP]*8,.5); taps([RIGHT]*12+[LEFT]*12,.4); scale(mode==modes[0]); time.sleep(3); snap(f'{v}-{n}-{section[:3]}-{mode[:3]}')
            part(lambda:scenario(v,section,mode))
    c=sh('logcat -d -b crash'); P in c and rec(v,'CRASH',json.dumps(c[:3000]))
if __name__=='__main__':
    names=sys.argv[1].split(','); still(True); adb('install',f'a/{names[0]}.apk'); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1')
    dec26.fresh('http://10.0.2.2:8000/films.m3u'); time.sleep(20); flag('nav_films_apart',True); start(); time.sleep(20); snap('begin')
    # The judge of frames would switch the app's motion off halfway on an emulator; a weak box has it off as it is.
    if WIDE==960: put('motion','<boolean name="auto" value="false" />')
    for n in range(3):
        for v in (names if n%2==0 else names[::-1]): part(lambda:turn(v,n))
