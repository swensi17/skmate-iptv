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
        if s or 'EditText' in e.get('class','') or e.get('focused')=='true': o.append((s,b,e.get('class',''),e.get('focused')=='true'))
    return o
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
    t=adb('logcat','-d').decode('utf8','ignore'); open(f'out/log-{tag}.txt','w').write(t); m=re.search(r'FATAL EXCEPTION[^\n]*\n[^\n]*uz\.skmate',t)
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

def scroll(n=1):
    for _ in range(n): sh('input swipe 540 1700 540 700 350'); time.sleep(1.2)
def theme(t): sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode',t))
def begin(wait=18): start(wait); tap('Позже',wait=2,must=False)
adb('logcat','-G','8M'); print(adb('root')); time.sleep(4); adb('wait-for-device')
print(adb('install','-r','-g','apk/a.apk',t=250)); sh('settings put system accelerometer_rotation 0; settings put secure immersive_mode_confirmations confirmed')
print(sh('getprop ro.build.version.release; cat /proc/meminfo | head -1; nproc; wm size; wm density'))
mode('PHONE'); start(25)
tap('Принять'); tap('Добавить плейлист'); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); key(BACK); time.sleep(1)
tap('Начать импорт',after=25); tap('Позже',wait=3,must=False); names('после импорта'); time.sleep(20)
def part(f,*a):
    try: f(*a)
    except Exception as e: print('СБОЙ',f.__name__,repr(e)[:300])
    alive(f.__name__)
def channels(tag):
    begin(); tap('Прямой эфир','Каналы',wait=4,must=False); shot(f'{tag}-kanaly'); names('каналы')
def sheet():
    tap('Категории',wait=5,after=1); shot('kategorii'); key(BACK,1.5)
    N=nodes(); m=[b for s,b,_,_ in N if s in('Меню','Ещё')]
    if m: hit(m[0]); time.sleep(1.5); shot('menu-kanala'); key(BACK,1.5)
def player():
    tap('Первый',after=8); shot('pleer-malyi'); names('плеер'); sh('input tap 540 400'); time.sleep(.6); shot('pleer-knopki'); say('эфир')
    if not tap('Полный экран','На весь экран',wait=3,must=False): sh('input tap 540 400'); time.sleep(.5); tap('На весь экран',wait=3)
    time.sleep(2); sh('settings put system user_rotation 1'); time.sleep(4); sh('input tap 1000 500'); time.sleep(.7); shot('pleer-lezha'); sh('settings put system user_rotation 0'); time.sleep(3); key(BACK,1.5)
def hall(tag):
    begin(); tap('Кино',after=16,exact=True); shot(f'{tag}-mediateka'); names('медиатека')
def grid():
    scroll(2); shot('mediateka-vniz')
    sh('input swipe 540 700 540 1700 200'); time.sleep(1); sh('input swipe 540 700 540 1700 200'); time.sleep(1.5)
    if tap('Студии','От студий','Кино от студий',wait=4,must=False,after=5): shot('mediateka-studii')
def film(tag):
    N=[(s,b) for s,b,_,_ in nodes() if re.search(r'(19|20)\d\d',s) and b[1]>700 and b[3]<2100]
    if not N: names('фильм?'); return
    hit(N[0][1]); time.sleep(10); shot(f'{tag}-film'); names('фильм')
def size(w,h,d): sh(f'wm size {w}x{h}; wm density {d}'); time.sleep(3)
def frames(name,act,times=3):
    """Время главного потока на кадр одного действия, без первого круга. Рисует эмулятор программно, его время не считается."""
    act(); rows=[]
    for _ in range(times):
        sh(f'dumpsys gfxinfo {P} reset'); act(); t=sh(f'dumpsys gfxinfo {P} framestats'); ms=[]
        for block in t.split('---PROFILEDATA---')[1::2]:
            L=[l.strip().rstrip(',').split(',') for l in block.strip().splitlines()]
            if not L or 'IntendedVsync' not in L[0]: continue
            a,b=L[0].index('HandleInputStart'),L[0].index('SyncQueued'); q=L[0].index('Flags')
            ms+=[(int(r[b])-int(r[a]))/1e6 for r in L[1:] if len(r)>b and r[q]=='0' and int(r[b])>int(r[a])]
        ms.sort(); k=len(ms)
        if k: rows.append((k,round(sum(ms)),round(100*sum(m>16 for m in ms)/k),round(ms[k//2],1),round(ms[-1],1)))
    print('КАДРЫ',name,'| кадров, всего мс, % дольше 16 мс, медиана, худший:',rows)
def pace(tag):
    begin(); N=nodes(); m=[b for s,b,_,_ in N if s=='Меню'][:1]; cat=[b for s,b,_,_ in N if 'Категории' in s][:1]
    def again(b):
        def f(): hit(b[0]); time.sleep(1); key(BACK,1)
        return f
    if m: frames(tag+' лист',again(m))
    if cat: frames(tag+' страница',again(cat))
    def roll(): sh('input swipe 540 1600 540 700 250'); time.sleep(.8); sh('input swipe 540 700 540 1600 250'); time.sleep(.8)
    frames(tag+' список',roll)
    if m:
        hit(m[0]); time.sleep(1.2)
        frames(tag+' лист под пальцем',lambda:(sh('input swipe 540 1300 540 1450 500'),time.sleep(.8))); key(BACK,1)
    if cat:
        hit(cat[0]); time.sleep(1.2)
        frames(tag+' страница под пальцем',lambda:(sh('input swipe 200 1500 420 1500 700'),time.sleep(.8))); key(BACK,1)
    begin(); tap('Первый',after=6)
    def away(): key(BACK,1.2); N=[b for s,b,_,_ in nodes() if s.startswith('Первый')]; N and hit(N[-1]); time.sleep(1.2)
    frames(tag+' плеер вниз и обратно',away,2); key(BACK,1.5)
    frames(tag+' полоса под пальцем',lambda:(sh('input swipe 450 1930 600 1930 700'),time.sleep(.8)))
    shot('polosa')
def level(a): sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',pref('animation_level',a))
part(pace,'движение'); level('OFF'); part(pace,'без движения'); level('FULL')
part(channels,'tema'); part(sheet); part(player); part(hall,'tema'); part(film,'tema'); part(hall,'snova'); part(grid)
for t in ('LIGHT','OLED'):
    theme(t); part(channels,t); part(hall,t); part(film,t)
theme('DARK'); sh('settings put system font_scale 1.3'); part(channels,'krupno'); part(hall,'krupno'); part(film,'krupno'); sh('settings put system font_scale 1.0')
def tongue(t):
    sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/owntv_locale.xml')
    keep('shared_prefs/owntv_locale.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"ui_language\">{t}</string>\n</map>\n".encode())
def arab():
    begin(); shot('arab-kanaly'); m=[b for s,b,c,_ in nodes() if b[2]<200 and 300<b[1]<900 and s]
    if m: hit(m[0]); time.sleep(1.5); shot('arab-list'); key(BACK,1.5)
    sh('input tap 756 2090'); time.sleep(16); shot('arab-mediateka'); film('arab')
tongue('ar'); part(arab); tongue('ru')
def aside():
    begin()
    for _ in range(4):
        sh('settings put system accelerometer_rotation 0; settings put system user_rotation 0'); time.sleep(1); sh('settings put system user_rotation 1'); time.sleep(3)
        if 'ROTATION_90' in sh('dumpsys window displays | grep -i mCurrentRotation'): break
    shot('lezha-kanaly'); tap('Кино',after=16,exact=True); shot('lezha-mediateka')
    N=[b for s,b,_,_ in nodes() if re.search(r'(19|20)\d\d',s) and b[1]>300]
    if N: hit(N[0]); time.sleep(10); shot('lezha-film')
part(aside); sh('settings put system user_rotation 0')
size(1600,2560,320); part(channels,'planshet'); part(hall,'planshet'); part(film,'planshet')
