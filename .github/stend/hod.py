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
def names(tag=''): print('экран',tag,[s+('*' if f else '') for s,_,_,f in nodes()][:45])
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
print(adb('install','-r','-g','a.apk',t=200)); sh('settings put system accelerometer_rotation 0'); sh('settings put secure immersive_mode_confirmations confirmed')
mode('PHONE'); start(25); shot('pervyi')
tap('Принять'); tap('Добавить плейлист'); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); key(BACK) if not isTv else key(BACK)
time.sleep(1); shot('adres'); tap('Начать импорт',after=20); tap('Позже',wait=3,must=False); shot('import'); names('после импорта')
sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',pref('metadata_server_url','http://10.0.2.2:8000')+pref('skip_parts','ask'))
if isTv: mode('TV'); sh('wm size 1080x1920'); sh('wm density 320'); sh('settings put system user_rotation 1'); time.sleep(3)
start(25); tap('Позже',wait=4,must=False); shot('dom'); names('дом'); alive('dom')
def watch(e):
    """Серия e с начала: поиск, страница сериала, серия."""
    start(15); tap('Позже',wait=2,must=False)
    tap('Поиск',after=3); shot('poisk'); tap('#edit',wait=5,must=False); sh('input text Thrones'); time.sleep(4); 
    if not isTv: key(BACK)
    shot('naideno'); names('поиск'); tap('Game of Thrones',after=5); shot('serial'); names('сериал')
    tap(f'S01E{e:02d}',f'Серия {e}',f'{e} серия',f'Эпизод {e}',f'{e}. ',after=1); names('серия')
watch(2); time.sleep(12); shot('pleer'); names('плеер'); say('плеер'); alive('pleer')
print(open('out/server.txt').read()[-3000:])
