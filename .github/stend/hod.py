import subprocess as S, re, sys, time, os, xml.etree.ElementTree as X
P='uz.skmate.iptv'; os.makedirs('out',exist_ok=True); n=[0]
def adb(*a,t=90):
    try: return S.run(['adb',*a],capture_output=True,timeout=t).stdout
    except S.TimeoutExpired: return b''
def sh(c,t=90): return adb('shell',c,t=t).decode('utf8','ignore')
def shot(name):
    n[0]+=1; open(f'out/{n[0]:02d}-{name}.png','wb').write(adb('exec-out','screencap','-p')); print('снимок',f'{n[0]:02d}-{name}')
def nodes():
    for _ in range(4):
        o=dump(); w=next((b for t,b,_,_ in o if t in ('Wait','Close app')),None)
        if not w or not any("responding" in t for t,_,_,_ in o): return o
        print('окно зависания закрыто'); hit(w); time.sleep(3)
    return o
def dump():
    sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); t=adb('exec-out','cat','/sdcard/u.xml').decode('utf8','ignore')
    try: r=X.fromstring(t[t.index('<?xml'):])
    except Exception: return []
    o=[]
    for e in r.iter('node'):
        s=' '.join(x for x in (e.get('text'),e.get('content-desc')) if x).strip(); b=list(map(int,re.findall(r'-?\d+',e.get('bounds','0 0 0 0'))))
        if s or 'EditText' in e.get('class','') or e.get('focused')=='true': o.append((s,b,e.get('class',''),e.get('focused')=='true'))
    return o
def names(tag=''): print('экран',tag,[s+('*' if f else '') for s,_,_,f in nodes()][:45])
def hit(b): sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}')
def tap(*words,wait=10,after=2,must=True,exact=False):
    end=time.time()+wait
    while time.time()<end:
        N=nodes()
        for w in words:
            for s,b,c,_ in N:
                if exact and s.isdigit() and b[1]<200: continue
                if ('EditText' in c) if w=='#edit' else (w.lower()==s.lower() if exact else w.lower() in s.lower()):
                    hit(b); print('нажато',w,'->',s[:60]); time.sleep(after); return True
        time.sleep(1)
    if must: print('НЕТ',words); names('без '+words[0]); shot('net-'+re.sub(r'\W','',words[0]))
    return False
def key(k,gap=.4): sh(f'input keyevent {k}'); time.sleep(gap)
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
isTv=sys.argv[1]=='tv'
adb('logcat','-G','8M'); print(adb('root')); time.sleep(4); adb('wait-for-device')
print(adb('install','-r','-g','a.apk',t=200)); sh('settings put system accelerometer_rotation 0'); sh('settings put secure immersive_mode_confirmations confirmed'); sh('settings put global hide_error_dialogs 1')
mode('PHONE')
for raz in range(3):
    start(25); shot('pervyi'); tap('Принять',must=False); 
    if not any('Канал 1' in t for t,_,_,_ in nodes()):
        tap('Добавить плейлист'); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); key(BACK); time.sleep(1); shot('adres'); tap('Начать импорт',after=20); tap('Позже',wait=3,must=False)
    if any('Канал 1' in t for t,_,_,_ in nodes()): break
    print('импорт ещё раз')
shot('import'); names('после импорта')
sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',pref('metadata_server_url','http://10.0.2.2:8000')+pref('skip_parts','ask'))
if isTv: mode('TV'); sh('wm size 1920x1080'); sh('wm density 320'); time.sleep(4)

def home():
    start(16)
    if isTv and any('Больше не напоминать' in t for t,_,_,_ in nodes()): key(DOWN); key(DOWN); shot('chat'); key(OK); time.sleep(2)
    if isTv: return
    tap('Больше не напоминать',wait=1,must=False); tap('Позже',wait=1,must=False)
home(); shot('dom'); names('дом'); alive('dom')
STEPS={'Поиск':3,'Медиатека':2}
def goto(*w):
    if isTv:
        for _ in range(5): key(LEFT)
        time.sleep(1); shot('menu')
        for _ in range(STEPS[w[0]]): key(DOWN,.6)
        shot('menu-'+w[0]); key(OK); time.sleep(6); return
    if not tap(*w,wait=3,after=4,must=False,exact=True):
        for _ in range(3): key(LEFT)
        time.sleep(1); shot('menu'); names('меню'); tap(*w,wait=5,after=4)
def watch(e,wait=0):
    """Серия e с начала: поиск, страница сериала, серия."""
    print(f'--- серия {e}'); home()
    if isTv:
        print(sh(f"am start -a android.intent.action.VIEW -d 'owntv://play/episode?seriesSourceId=1&seriesName=Game%20of%20Thrones&season=1&episode={e}' -n {P}/tv.own.owntv.MainActivity").strip())
        end=time.time()+25
        while time.time()<end and (state() or (0,))[0]!=3: time.sleep(1)
        say('открыто'); time.sleep(wait); return
    goto('Поиск'); 
    if e==2: shot('poisk0'); names('поиск')
    
    (None if any(f and 'EditText' in c for _,_,c,f in nodes()) else tap('#edit',wait=5,must=False)); sh('input text Thrones'); time.sleep(4)
    if not isTv: key(BACK)
    if not tap('Game of Thrones',after=6,must=False,exact=True): shot('poisk'); names('поиск'); key(66); time.sleep(3); tap('Game of Thrones',after=6)
    if e==2: shot('serial'); names('сериал')
    if isTv and e==2: key(DOWN); shot('serial-vniz')
    if not tap(str(e),wait=4,after=0,must=False,exact=True): names('сериал'); tap(f'Серия {e}',f'{e}. ',f'S01E{e:02d}','Смотреть',after=0)
    time.sleep(wait)
def press(k,word,gap=1.5): print('  клавиша',word); key(k,gap)
def bad(ok,what): print(('  ВЕРНО ' if ok else '  НЕВЕРНО ')+what); R.append((ok,what))
R=[]; plays=lambda a: bool(a) and a[0]==3
if isTv:
    watch(2,14); shot('1-panel-skryta'); a=say('до'); press(OK,'OK',3); b=say('после OK'); shot('1-posle-ok'); bad(plays(b) and b[1]>=105,'панель скрыта, OK перематывает, паузы нет')
    press(OK,'OK',2); c=say('ещё OK'); shot('1-eshe-ok'); bad(bool(c) and c[0]==2,'после пропуска OK ставит паузу'); alive('1')
    watch(4,14); press(DOWN,'вниз'); shot('2-panel-otkryta'); names('панель открыта'); press(UP,'вверх',.8); press(RIGHT,'вправо',.8); shot('2-vpravo'); press(OK,'OK',2); b=say('после OK на Смотреть'); shot('2-smotret'); bad(plays(b) and b[1]<105,'Смотреть: играет дальше с того же места')
    press(OK,'OK',2); c=say('ещё OK'); shot('2-eshe-ok'); bad(bool(c) and c[0]==2,'после Смотреть OK ставит паузу')
    watch(5,14); press(DOWN,'вниз',.8); press(DOWN,'вниз',.8); shot('3-na-paneli'); press(OK,'OK',2); c=say('OK на панели'); shot('3-pauza'); bad(bool(c) and c[0]==2,'на панели OK ставит паузу')
    press(OK,'OK',2); say('OK на панели ещё раз'); press(UP,'вверх',.8); shot('3-vverh'); press(OK,'OK',3); b=say('OK на Пропустить'); shot('3-propusk'); bad(bool(b) and b[1]>=105,'вверх возвращает на Пропустить, OK перематывает')
    watch(7,14); press(BACK,'Назад',2); b=say('после Назад'); shot('4-nazad'); bad(plays(b) and b[1]<105,'Назад убирает кнопки, плеер играет'); press(OK,'OK',2); c=say('OK'); shot('4-pauza'); bad(bool(c) and c[0]==2,'после Назад OK ставит паузу')
    watch(3,0)
    for _ in range(5): time.sleep(1); shot('5-start')
    alive('tv')
else:
    watch(2,14); shot('1-stoya'); say('до'); tap('Пропустить',wait=20,after=2); b=say('после Пропустить'); shot('1-posle'); bad(plays(b) and b[1]>=105,'телефон: Пропустить перематывает')
    watch(4,14); tap('Смотреть',wait=20,after=2,exact=True); b=say('после Смотреть'); shot('2-posle'); bad(plays(b) and b[1]<105,'телефон: Смотреть оставляет')
    watch(3,16); sh('input tap 540 300'); time.sleep(1.5); shot('3-panel'); names('панель'); tap('весь экран','экран',wait=4,after=4); shot('3-leza'); names('лёжа'); tap('Пропустить',wait=20,after=2); b=say('лёжа после Пропустить'); shot('3-leza-posle'); bad(plays(b) and b[1]>=105,'телефон лёжа: Пропустить перематывает'); sh('settings put system user_rotation 0'); alive('telefon')
def sites(tag):
    print('--- медиатека',tag); home(); goto('Медиатека','Кино'); time.sleep(12); shot(tag+'-hall')
    if not tap('Операция',wait=10,after=6): names('медиатека'); return
    shot(tag+'-film'); names('фильм'); tap('Смотреть',wait=6,after=0,must=False); time.sleep(12)
    for i in range(3): time.sleep(5); shot(tag+f'-pleer{i}')
    names('плеер '+tag); seen=False
    for i in range(24):
        N=[t for t,_,_,_ in nodes()]
        if any('Пропустить' in t for t in N): seen=True; print('кнопка видна',tag,N[:20]); shot(tag+'-knopka'); break
        if i%4==3: shot(tag+f'-zhdem{i}')
        time.sleep(3)
    print('сайт',tag,'кнопка','есть' if seen else 'НЕ появилась')
    if seen:
        if isTv: press(OK,'OK',3)
        else: tap('Пропустить',wait=6)
        shot(tag+'-posle'); time.sleep(4); shot(tag+'-posle2')
    t=adb('logcat','-d').decode('utf8','ignore'); print('  сайты в журнале:',sorted(set(re.findall(r'(youtube\.com|rutube\.ru|vimeo\.com)',t)))); alive(tag)
if isTv: home(); goto('Медиатека'); time.sleep(10); shot('media'); key(DOWN,1); shot('media-vniz'); key(RIGHT,1); shot('media-vpravo'); alive('media')
print('ИТОГ'); [print('  +' if o else '  -',w) for o,w in R]
