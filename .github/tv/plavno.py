# Scrolling, frame by frame: python3 plavno.py <places> <apks>. Places: hall, genre, films, series. Each apk in a/ carries ScrollProbe.
# In turn, three times, on one emulator and one profile, with the system's animations and without.
from osnova import *
import numpy as np, statistics
WIDE=int(os.environ.get('WIDE','1920')); K=1920/WIDE; FAR=1080; v50=statistics.median; ALL=open('out/samples.txt','a',encoding='utf8')
def samples():
    r=collections.defaultdict(str)
    for m in re.finditer(r'ScrollProbe: ([^|\s]+)\|(\S*)',sh('logcat -d -s ScrollProbe:I')): r[m[1]]+=m[2]
    return {k:[tuple(map(int,x.split(','))) for x in v.split(';') if x.count(',')==2] for k,v in r.items()}
def steps(s,downs):
    # The frames after each press, up to the next one: (ms since the press, ms since the frame before, shift in pixels of 1920).
    fr=[(b[0],b[0]-a[0] if b[0]-a[0]<400 else 0,(lambda d:(FAR if d>0 else -FAR) if abs(d)>50000 else d*K)(b[1]-a[1])) for a,b in zip(s,s[1:])]
    fr=[(s[0][0],0,0)]+fr if s else []
    return [[(t-e,g,d) for t,g,d in fr if e<t<=n] for e,n in zip(downs,downs[1:]+[downs[-1]+1500 if downs else 0])]
def spring(m):
    # How far the way strays from the spring that fits it best (critically damped, as Compose's own), pixels.
    x=np.cumsum([d for _,_,d in m]); t=np.array([a for a,_,_ in m],float); t-=t[0]; D=x[-1]
    if len(m)<4 or abs(D)<40: return None
    w=np.arange(8,90,2)[:,None,None]/1000; s0=np.arange(0,60,4)[None,:,None]; q=w*(t[None,None,:]+s0); c=D*(1-(1+q)*np.exp(-q)); return float(np.abs(c-x).max(-1).min())
def told(lists,downs):
    ms=[]
    for s in lists:
        for f in steps(s,downs):
            on=[i for i,x in enumerate(f) if x[2]]
            if on: ms.append(f[on[0]:on[-1]+1])
    if not ms: return {'steps':0}
    r=collections.defaultdict(list); lost=back=stops=leaps=0
    for m in ms:
        d=[x[2] for x in m]; x=np.cumsum(d); end=x[-1]; far=sum(map(abs,d)); w=1 if end>=0 else -1
        r['net'].append(end); r['way'].append(far); r['swing'].append(float(max(0,x.max())-min(0,x.min()))); r['frames'].append(sum(1 for q in d if q)); r['biggest%'].append(max(map(abs,d))/far*100)
        r['starts'].append(m[0][0]); r['settles'].append(m[-1][0]); g=[a[1] for a in m[1:]]; r['gapmax'].append(max(g) if g else 0)
        # A frame is lost where the way is not over: the tail of a spring moves by less than a pixel.
        lost+=sum(max(0,round(b[1]/T)-1) for a,b,p in zip(m,m[1:],x) if abs(end-p)>5); stops+=sum(1 for a,p in zip(m,x) if a[2]==0 and abs(end-p)>5)
        back+=any(q*w<-2 for q in d); leaps+=any(abs(q)==FAR for q in d); y=spring(m); y is not None and r['off'].append(y)
    o={k:round(v50(a),1) for k,a in r.items()}; o.update({'steps':len(ms),'one':sum(1 for n in r['frames'] if n==1),'lost':lost,'stops':stops,'back':back,'leaps':leaps,'settles max':max(r['settles']),'off max':round(max(r['off']),1) if r['off'] else 0}); return o
def seg(v,scr,mode,name,act):
    time.sleep(1.5); sh('logcat -c'); fresh0(); ev=open('ev.txt','wb'); p=subprocess.Popen(['adb','shell','-tt',f'getevent -t {D}'],stdout=ev,stdin=subprocess.DEVNULL); time.sleep(.7); a=threads(); act(); b=threads(); r=minus(b,a); r.update(gfx()); time.sleep(1.2); p.terminate(); ev.close(); s=samples()
    downs=[int(float(m[1])*1000) for m in re.finditer(r'\[\s*([\d.]+)\] 0001 [0-9a-f]{4} 00000001',open('ev.txt',encoding='utf8',errors='replace').read())]; r['pressed']=len(downs)
    print(v,scr,mode,name,'keys',*downs,file=ALL)
    kinds=collections.defaultdict(list)
    for k,x in s.items(): print(v,scr,mode,name,k,';'.join('%d,%d,%d'%y for y in x),file=ALL,flush=True); kinds[k.rsplit('-',1)[0]].append(x)
    for k,xs in kinds.items(): r[k]=told(xs,downs)
    rec(v,scr,mode,name,json.dumps(r,ensure_ascii=False,default=float))
WAY={}
def go(section):
    # Found by its words once, by its place in the menu after that.
    scale(False)
    if section in WAY: start(); to_rail(WAY[section]); key(23,wait=10); scale(True); return True
    for i in range(1,9):
        start(); to_rail(i); key(23,wait=20); r=dump(); t='' if r is None else texts(r); say('menu',i,t[:160]); hall='Медиатека' in t[:200]
        if hall if section=='Медиатека' else t.startswith(section) and not hall: WAY[section]=i; scale(True); return True
    say('not found',section); return False
def scale(on): x=1 if on else 0; sh(f'settings put global animator_duration_scale {x}; settings put global transition_animation_scale {x}; settings put global window_animation_scale {x}')
def flag(k,on):
    # a boolean of the settings
    k=k.encode(); e=b'\x0a'+var(len(k))+k+b'\x12\x02\x08'+bytes([1 if on else 0]); e=b'\x0a'+var(len(e))+e
    f=f'/data/data/{P}/files/datastore/owntv_settings.preferences_pb'; sh(f'am force-stop {P}'); time.sleep(1); o=sh(f'stat -c %U:%G {f}')
    b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
def film(name,act):
    # A recording for the eye: what flashes at the edge is not in the places of the list.
    sh('rm -f /sdcard/v.mp4'); p=subprocess.Popen(['adb','shell','screenrecord --time-limit 7 --bit-rate 12000000 /sdcard/v.mp4']); time.sleep(1.5); act(); p.wait(); time.sleep(1); adb('pull','/sdcard/v.mp4',f'out/{name}.mp4')
def scenario(v,place,mode,n):
    g=lambda name,f:seg(v,place,mode,name,f); say('at',v,place,mode,'|',focused()[:80])
    if place=='genre':
        g('вниз по шагу',lambda:taps([DOWN]*6,.55)); g('вверх по шагу',lambda:taps([UP]*6,.55)); g('вправо по шагу',lambda:taps([RIGHT]*4,.55))
        if n==0: film(f'{v}-{place}-{mode[:3]}',lambda:taps([DOWN]*4,.9))
        return
    g('вниз по шагу',lambda:taps([DOWN]*8,.55)); g('вверх по шагу',lambda:taps([UP]*8,.55)); say('at',v,place,mode,'|',focused()[:80])
    g('первый ряд вправо',lambda:taps([RIGHT]*10,.55)); g('первый ряд влево',lambda:taps([LEFT]*9,.55))
    taps([DOWN],1); say('at',v,place,mode,'|',focused()[:80]); g('второй ряд вправо',lambda:taps([RIGHT]*10,.55)); n==0 and snap(f'{v}-{place}-{mode[:3]}-right'); g('второй ряд влево',lambda:taps([LEFT]*9,.55))
    if n==0: film(f'{v}-{place}-{mode[:3]}',lambda:taps([RIGHT]*4,.9))
    g('зажата вправо',lambda:hold(RIGHT,1.5)); g('зажата вниз',lambda:hold(DOWN,1.5)); g('зажата вверх',lambda:hold(UP,1.5))
def genre():
    # The chip Genre on the line of tools, the third of its list.
    key(19,wait=1.5)
    for i in range(8):
        if 'Жанр' in focused(): break
        key(22,wait=1)
    else: say('no chip',focused()); return False
    key(23,wait=3); key(20,20,20,wait=.7); key(23,wait=5); key(20,wait=2); return True
TITLE={'hall':'Медиатека','genre':'Медиатека','films':'Фильмы','series':'Сериалы'}
def turn(v,n,places):
    say(v,'install',adb('install','-r','-d',f'a/{v}.apk')); sh(f'cmd package compile -m speed -f {P}'); sh('setprop log.tag.ScrollProbe DEBUG'); modes=['с анимацией','без анимации']
    for place in places:
        for mode in (modes if n%2==0 else modes[::-1]):
            if not go(TITLE[place]) or place=='genre' and not genre(): snap(f'{v}-{n}-{place}-lost'); continue
            # The pictures are in the cache and the code is warm before anything is counted; the cursor is back on its card.
            k=6 if place=='genre' else 8; taps([DOWN]*k,.5); time.sleep(1); taps([UP]*k,.5)
            if place!='genre': taps([RIGHT]*10+[LEFT]*10,.4)
            scale(mode==modes[0]); time.sleep(3); snap(f'{v}-{n}-{place}-{mode[:3]}'); part(lambda:scenario(v,place,mode,n))
    crash(v)
if __name__=='__main__':
    places=sys.argv[1].split(','); names=sys.argv[2].split(','); still(True); adb('install',f'a/{names[0]}.apk'); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1')
    dec26.fresh('http://10.0.2.2:8000/films.m3u'); time.sleep(20); flag('nav_films_apart',True)
    # The judge of frames would switch the app's motion off halfway on an emulator; a weak box has it off as it is.
    if WIDE==960: put('motion','<boolean name="auto" value="false" />'); sh('wm size 960x540; wm density 142')
    start(); time.sleep(20); snap('begin')
    for n in range(3):
        for v in (names if n%2==0 else names[::-1]): part(lambda:turn(v,n,places))
