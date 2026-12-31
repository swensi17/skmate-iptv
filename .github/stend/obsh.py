import subprocess as S, re, sys, time, os, xml.etree.ElementTree as X
P='uz.skmate.iptv'; os.makedirs('out',exist_ok=True); n=[0]
def adb(*a,t=90):
    try: return S.run(['adb',*a],capture_output=True,timeout=t).stdout
    except S.TimeoutExpired: return b''
def sh(c,t=90): return adb('shell',c,t=t).decode('utf8','ignore')
def shot(name):
    n[0]+=1; open(f'out/{n[0]:02d}-{name}.png','wb').write(adb('exec-out','screencap','-p')); print('снимок',f'{n[0]:02d}-{name}')
def nodes():
    sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); t=adb('exec-out','cat','/sdcard/u.xml').decode('utf8','ignore')
    try: r=X.fromstring(t[t.index('<?xml'):])
    except Exception: return []
    o=[]
    for e in r.iter('node'):
        s=' '.join(x for x in (e.get('text'),e.get('content-desc')) if x).strip(); b=list(map(int,re.findall(r'-?\d+',e.get('bounds','0 0 0 0'))))
        if "isn't responding" in s: ANR.append(s)
        if s or 'EditText' in e.get('class','') or e.get('focused')=='true': o.append((s,b,e.get('class',''),e.get('focused')=='true'))
    if ANR:
        w=ANR.pop(); ANR.clear(); print('!!! ЗАВИСЛО' if 'SkMate' in w else 'чужое окно',w)
        for s,b,_,_ in o:
            if s.startswith('Close app' if 'SkMate' not in w else 'Wait'): hit(b); time.sleep(2); return nodes()
    return o
ANR=[]
def names(tag=''): print('экран',tag,[s+('*' if f else '') for s,_,_,f in nodes()])
def hit(b): sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}')
def tap(*words,wait=10,after=2,must=True,exact=False):
    end=time.time()+wait
    while time.time()<end:
        N=nodes()
        for w in words:
            for s,b,c,_ in N:
                if ('EditText' in c) if w=='#edit' else (w.lower()==s.lower() if exact else w.lower() in s.lower()):
                    hit(b); print('нажато',w,'->',s[:60]); time.sleep(after); return True
        time.sleep(1)
    if must: print('НЕТ',words); names('без '+words[0]); shot('net-'+re.sub(r'\W','',words[0]))
    return False
def key(k,gap=.4): sh(f'input keyevent {k}'); time.sleep(gap)
# Коды кнопок пульта.
OK,UP,DOWN,LEFT,RIGHT,BACK=23,19,20,21,22,4
def state():
    t=sh('dumpsys media_session'); m=re.search(r'state=PlaybackState \{state=(?:\w+\()?(\d)\)?, position=(-?\d+)[^}]*?updated=(\d+)',t); up=float(sh('cat /proc/uptime').split()[0] or 0)*1000
    if not m: return None
    s,p,u=map(int,m.groups()); return s,round((p+(up-u if s==3 else 0))/1000,1)
def say(tag):
    a=state(); print(f'  {tag}: '+('нет сеанса' if not a else {3:'играет',2:'ПАУЗА'}.get(a[0],f'состояние {a[0]}')+f' на {a[1]} c')); return a
def alive(tag):
    t=adb('logcat','-d').decode('utf8','ignore'); open(f'out/log-{tag}.txt','w').write(t); m=re.search(r'FATAL EXCEPTION[^\n]*\n[^\n]*uz\.skmate|ANR in uz\.skmate|Fatal signal[^\n]*skmate|lowmemorykiller[^\n]*uz\.skmate|OutOfMemoryError',t)
    if m: print('!!! ПАДЕНИЕ',tag,'\n'.join(t[m.start():].splitlines()[:30]))
    print('жив' if sh(f'pidof {P}').strip() else 'НЕ ЗАПУЩЕН',tag); adb('logcat','-c')
def start(wait=20): sh(f'am force-stop {P}'); sh(f'am start -n {P}/tv.own.owntv.MainActivity'); time.sleep(wait)
def keep(name,data):
    D=f'/data/data/{P}'; own=sh(f'stat -c %u:%g {D}').strip(); open('t.bin','wb').write(data); adb('push','t.bin','/data/local/tmp/t.bin')
    sh(f'mkdir -p {D}/shared_prefs {D}/files/datastore; cat /data/local/tmp/t.bin >> {D}/{name}; chown -R {own} {D}/shared_prefs {D}/files; restorecon -R {D}')
def pref(k,v):
    e=lambda tag,b: bytes([tag,len(b)])+b
    return e(0x0A,e(0x0A,k.encode())+e(0x12,e(0x2A,v.encode())))
def mode(m):
    sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/device_mode.xml')
    keep('shared_prefs/device_mode.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"mode\">{m}</string>\n</map>\n".encode())


import json
W,H=1080,2280
def ready():
    """Эмулятор готов: права, окна о зависших чужих программах не мешают."""
    adb('logcat','-G','8M'); adb('root'); time.sleep(4); adb('wait-for-device')
    sh('settings put global hide_error_dialogs 1; settings put system accelerometer_rotation 0; settings put system user_rotation 0; settings put secure immersive_mode_confirmations confirmed; settings put system screen_off_timeout 1800000; input keyevent 82')
    print('ВЕРСИЯ',sh('getprop ro.build.version.release; head -1 /proc/meminfo; nproc; wm size').split())
def put(apk,compiled=False):
    adb('uninstall',P); r=adb('install','-g',apk,t=280); print('установка',apk,r[-60:])
    if compiled: print('готовый код',sh(f'cmd package compile -m speed -f {P}',t=300).strip())
def see(word,wait):
    end=time.time()+wait
    while time.time()<end:
        if any(word in s for s,_,_,_ in nodes()): return True
        time.sleep(1.5)
    print('НЕ ВИДНО',word); names('ждал '+word); shot('net-'+word); return False
def bring(url,wait=60):
    """Первый запуск и плейлист."""
    mode('PHONE'); start(18)
    tap('Принять',wait=40); tap('Добавить плейлист',wait=25); tap('Ссылка на плейлист'); tap('#edit'); sh(f'input text {url}'); time.sleep(1); key(BACK); time.sleep(1)
    if not tap('Начать импорт',after=4): sh('input tap 540 955'); print('импорт нажат по месту'); time.sleep(4)
    a=time.time(); ok=see('Меню',wait); print('ИМПОРТ',round(time.time()-a),'с',ok); tap('Позже',wait=3,must=False); return ok
def cold():
    sh(f'am force-stop {P}'); time.sleep(1.5); t=sh(f'am start -W -n {P}/tv.own.owntv.MainActivity'); m=re.search(r'TotalTime: (\d+)',t); return int(m[1]) if m else None
def begin(wait=12): start(wait); tap('Позже',wait=2,must=False)
def note(**k):
    k.setdefault('t',round(time.time())); open('out/zamer.jsonl','a',encoding='utf8').write(json.dumps(k,ensure_ascii=False)+'\n'); print('ЗАМЕР',json.dumps(k,ensure_ascii=False))
def cpu(pid):
    """Сколько главный поток занимал процессор, мс. Не зависит от окон и кадров."""
    x=sh(f'cat /proc/{pid}/task/{pid}/schedstat').split(); return int(x[0])/1e6 if x and x[0].isdigit() else 0
def spans():
    """Когда главный поток собирал кадры, во всех окнах приложения сразу: наложения считаются один раз."""
    t=sh(f'dumpsys gfxinfo {P} framestats'); o=set()
    for block in t.split('---PROFILEDATA---')[1::2]:
        L=[l.strip().rstrip(',').split(',') for l in block.strip().splitlines()]
        if not L or 'HandleInputStart' not in L[0]: continue
        a,b,q=L[0].index('HandleInputStart'),L[0].index('SyncQueued'),L[0].index('Flags')
        o|={(int(r[a]),int(r[b])) for r in L[1:] if len(r)>b and r[q].isdigit() and int(r[q])%2==0 and int(r[b])>int(r[a])>0}
    return o
def frames(kto,name,steps,times=5):
    """Один круг = все шаги подряд. Первый круг не считается."""
    steps=steps if isinstance(steps,(list,tuple)) else [steps]
    for s in steps: s()
    for _ in range(times):
        sh(f'dumpsys gfxinfo {P} reset'); pid=sh(f'pidof {P}').strip(); S,c=set(),0
        for s in steps: c0=cpu(pid); s(); c+=cpu(pid)-c0; S|=spans()
        m=[]
        for a,b in sorted(S):
            if m and a<m[-1][1]: m[-1][1]=max(b,m[-1][1])
            else: m.append([a,b])
        ms=[(b-a)/1e6 for a,b in m]
        note(kto=kto,chto=name,cpu=round(c),kadrov=len(ms),vsego=round(sum(ms)),dolshe16=sum(x>16 for x in ms),dolshe32=sum(x>32 for x in ms),hudshiy=round(max(ms or [0])))
def mem():
    sh(f'kill -10 $(pidof {P})'); time.sleep(2); t=sh(f'dumpsys meminfo {P}'); g=lambda w: int((re.search(w+r':?\s+(\d+)',t) or [0,0])[1])
    return dict(java=g('Java Heap')//1024,native=g('Native Heap')//1024,graphics=g('Graphics')//1024,vsego=g('TOTAL')//1024)
def part(f,*a):
    try: f(*a)
    except Exception as e: print('СБОЙ',f.__name__,repr(e)[:300])
    alive(f.__name__)
def menus(): return [b for s,b,_,_ in nodes() if s=='Меню']
def nav(i): sh(f'input tap {int(W*(i+.5)/5)} 2090')
def swipe(a,b,ms=250,x=540): sh(f'input swipe {x} {a} {x} {b} {ms}')
def films(): return [(s,b) for s,b,_,_ in nodes() if re.search(r'(19|20)\d\d, ',s) and b[1]>650 and b[3]<2080]
def turned(on):
    for _ in range(4):
        sh(f'settings put system accelerometer_rotation 0; settings put system user_rotation {0 if on else 1}'); time.sleep(1); sh(f'settings put system user_rotation {1 if on else 0}'); time.sleep(3.5)
        p=adb('exec-out','screencap','-p'); w,h=int.from_bytes(p[16:20],'big'),int.from_bytes(p[20:24],'big')
        if (w>h)==on: return True
    print('НЕ ПОВЕРНУЛСЯ',on); return False
def look(v):
    sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/look.xml')
    keep('shared_prefs/look.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"interface_look\">{v}</string>\n</map>\n".encode())
