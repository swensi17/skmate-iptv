# Weak devices, everything a viewer does: python3 slab.py <tv|phone> <apks>. Animations stay on. 20 000 channels, 3 000 films.
# TURNS times the apks in turn. STATES=1: one apk, four states of its compiled code. PROF=1: the main thread's time by function.
from osnova import *
import plavno, skorost, perf
from skorost import frames, memory
KIND,NAMES=sys.argv[1],sys.argv[2].split(','); ROUND=int(os.environ.get('ROUND','0')); TURNS=int(os.environ.get('TURNS','3')); PROF=os.environ.get('PROF'); TV=KIND=='tv'; M=None
def names_(): r=dump(); return '' if r is None else texts(r)
def spot(pat,least=10,tries=6):
    for i in range(tries):
        d=dump(); n=None if d is None else find(d,pat,least)
        if n is not None: b=box(n); return (b[0]+b[2])//2,(b[1]+b[3])//2
        time.sleep(1.5)
    say('no',pat,names_()[:400]); snap('no-'+re.sub(r'\W','',pat)[:12]); return None
def touch(p): sh(f'input tap {p[0]} {p[1]}')
def press(pat,after=3):
    p=spot(pat); p and touch(p); time.sleep(after); return p
def tag(v): return v
def step(v,name,act,secs=2.5):
    if PROF: perf.prof(v,f'{KIND} {name}',act,secs); return
    t=time.time(); g=int(sh(f"logcat -d | grep -c 'Skipped [0-9]* frames'") or 0); r=frames(secs,act); rec(v,KIND,name,json.dumps(r,ensure_ascii=False))
def begin():
    sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {launcher()}')); return int(m[1]) if m else -1
def cold(v,secs=12):
    ms=begin(); time.sleep(secs); r=threads(); l=sh("logcat -d | grep -aE 'OwnTVPerf|Skipped [0-9]+'"); rec(v,KIND,'cold start',json.dumps({'first frame':ms,'skipped':sum(map(int,re.findall(r'Skipped (\d+)',l))),**{k:r[k] for k in('all','main','work','gc','jit','render')},'log':re.findall(r'OwnTVPerf\s*:\s*(.*)',l)[:24]},ensure_ascii=False))
def swipes(n,up=True,x=540):
    a,b=(1500,600) if up else (600,1500); sh(''.join(f'input swipe {x} {a} {x} {b} 160; sleep 0.25; ' for _ in range(n)))
def two_minutes(v):
    begin(); time.sleep(118); r=threads(); r.update(collector(sh("logcat -d | grep -a 'GC freed'"))); rec(v,KIND,'cpu of 120 s',json.dumps(r)); memory(v,f'{KIND} memory at 120 s')
def tv(v,n):
    if not PROF: [cold(v) for _ in range(3)]
    begin(); time.sleep(14); key(20,20,wait=.7); n==0 and snap(f'{v}-tv-list'); step(v,'list steps',lambda:taps([DOWN]*8,.35)); step(v,'list held',lambda:hold(DOWN,4)); hold(UP,5)
    for i in range(2): step(v,'menu opened',lambda:key(21,wait=1.5)); step(v,'menu steps',lambda:taps([DOWN,DOWN,UP,UP],.4)); i==0 and n==0 and snap(f'{v}-tv-menu'); key(22,wait=1.5)
    if 'Медиатека' not in plavno.WAY: part(lambda:plavno.go('Медиатека')); plavno.scale(True)
    i=plavno.WAY.get('Медиатека')
    if i:
        for j in range(2):
            begin(); time.sleep(14); to_rail(i); step(v,'library opened',lambda:key(23,wait=0),6)
        n==0 and snap(f'{v}-tv-hall'); step(v,'library down',lambda:taps([DOWN]*5,.6)); step(v,'library right',lambda:taps([RIGHT]*5,.6))
        for j in range(2): step(v,'card opened',lambda:key(23,wait=0),5); j==0 and n==0 and snap(f'{v}-tv-card'); key(4,wait=3)
    for job,name in (('SETTINGS','settings opened'),('GUIDE','guide opened')):
        store('live_keys','OK='+job); full(); time.sleep(3); step(v,name,lambda:key(23,wait=0),5); n==0 and snap(f'{v}-tv-{job.lower()}')
        if job=='SETTINGS': step(v,'settings steps',lambda:taps([DOWN]*6,.4))
        else: step(v,'guide steps',lambda:taps([DOWN]*6,.4))
    store('live_keys',''); begin(); time.sleep(14); key(20,wait=1); step(v,'player opened',lambda:(key(23,wait=1.5),key(23,wait=3))); n==0 and snap(f'{v}-tv-player'); step(v,'player panel',lambda:key(23,wait=0)); PROF or memory(v,'tv memory with the player')
def phone(v,n):
    if not PROF: [cold(v) for _ in range(3)]
    begin(); time.sleep(16); press('^Позже',1) if 'Позже' in names_() else None
    c=spot('^Прямой эфир|^Каналы|^Эфир',10); c and touch(c); time.sleep(4); n==0 and snap(f'{v}-phone-list'); say('list',names_()[:500]); step(v,'list swiped',lambda:swipes(6)); step(v,'list swiped back',lambda:swipes(6,False))
    p=spot(r'Первый канал \d')
    if p:
        step(v,'player opened',lambda:touch(p),6); n==0 and snap(f'{v}-phone-player'); say('player',names_()[:500]); q=spot('Программа|Телепрограмма|Передачи',tries=2)
        if q: step(v,'programme opened',lambda:touch(q),4); n==0 and snap(f'{v}-phone-programme')
        PROF or memory(v,'phone memory with the player')
    for j in range(2):
        begin(); time.sleep(16); h=spot('^Медиатека')
        if h: step(v,'library opened',lambda:touch(h),8)
    if h:
        n==0 and snap(f'{v}-phone-hall'); step(v,'library swiped',lambda:swipes(5)); step(v,'library swiped back',lambda:swipes(6,False)); time.sleep(2); f=spot(r'(19|20)\d\d',20)
        if f: step(v,'card opened',lambda:touch((f[0],f[1])),6); n==0 and snap(f'{v}-phone-card'); step(v,'card swiped',lambda:swipes(3))
    begin(); time.sleep(14); s=spot('^Ещё|^Настройки|^Меню|^Профиль',10)
    if s: step(v,'settings opened',lambda:touch(s),4); n==0 and snap(f'{v}-phone-more'); say('more',names_()[:400])
def setup(v):
    say('install',adb('install','-g',f'a/{v}.apk'))
    if TV: os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); dec26.fresh('http://10.0.2.2:8000/vse.m3u'); dec26.see('^(Ваши каналы|Все каналы)[|]',300)
    else:
        sh('settings put system accelerometer_rotation 0; settings put secure immersive_mode_confirmations confirmed'); put('device_mode','<string name="mode">PHONE</string>') if sh(f'ls -d /data/data/{P}/shared_prefs') .startswith('/data') else (begin(),time.sleep(8),put('device_mode','<string name="mode">PHONE</string>'))
        begin(); time.sleep(25)
        for w in ('Принять','Добавить плейлист','Ссылка на плейлист'): press(w,3)
        d=next((x for x in (dump() for _ in range(6)) if x is not None),None); e=next((n for n in d.iter('node') if 'EditText' in n.get('class','')),None); e is not None and tap(e); sh("input text 'http://10.0.2.2:8000/vse.m3u'"); time.sleep(2); snap('phone-link'); touch((540,906)); time.sleep(60)  # the cursor blinks, so the screen cannot be read here: the button by its place
    plavno.scale(True); time.sleep(150); snap(f'{KIND}-begin'); say('begin',names_()[:300])
def dex(how):
    sh(f'am force-stop {P}'); o=sh(f'cmd package compile --reset {P}' if how=='reset' else f'cmd package compile -m {how} -f {P}'); say(how,o,sh(f'dumpsys package dexopt | grep -A6 "\\[{P}\\]"')); time.sleep(3)
def go(v,n): (tv if TV else phone)(v,n)
if __name__=='__main__':
    still(False); setup(NAMES[0]); STATES=['reset','speed-profile','speed','everything']; order=lambda x,n:x[n%len(x):]+x[:n%len(x)]
    if PROF: perf.ready(); dex('speed'); part(lambda:go(NAMES[0],0))
    elif os.environ.get('STATES'):
        plavno.go('Медиатека') if TV else None; plavno.scale(True)
        for s in order(STATES,ROUND): dex(s); part(lambda:go(s,ROUND))
    else:
        for n in range(TURNS):
            for v in order(NAMES,n): say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile'); part(lambda:go(v,n)); part(lambda:two_minutes(v)); crash(v)
    crash('end')
