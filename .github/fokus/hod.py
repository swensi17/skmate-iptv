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
isTv=False
adb('logcat','-G','8M'); print(adb('root')); time.sleep(4); adb('wait-for-device')
print(adb('install','-r','-g','a.apk',t=200)); sh('settings put system accelerometer_rotation 0'); sh('settings put secure immersive_mode_confirmations confirmed'); sh('settings put global hide_error_dialogs 1')
VER=sys.argv[1]
for c in ('iptables','ip6tables'): print(sh(f'{c} -I OUTPUT -p tcp --dport 443 -j REJECT; {c} -I OUTPUT -p udp --dport 443 -j REJECT; {c} -L OUTPUT -n | head -5'))
mode('PHONE')
for raz in range(3):
    start(25); shot('pervyi'); tap('Принять',must=False); 
    if not any('Канал 1' in t for t,_,_,_ in nodes()):
        tap('Добавить плейлист'); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); key(BACK); time.sleep(1); shot('adres'); (tap('Начать импорт',after=20,must=False) or (hit([540,955,540,955]),time.sleep(20))); tap('Позже',wait=3,must=False)
    if any('Канал 1' in t for t,_,_,_ in nodes()): break
    print('импорт ещё раз')
shot('import'); names('после импорта')
flag=lambda k,v: bytes([0x0A,len(k)+6,0x0A,len(k)])+k.encode()+bytes([0x12,2,0x08,1 if v else 0])
def nastr(*f):
    sh(f'am force-stop {P}')
    if f: keep('files/datastore/owntv_settings.preferences_pb',b''.join(f))
def dvizhok(m): sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/live_player.xml'); (keep('shared_prefs/live_player.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"choice\">{m}</string>\n</map>\n".encode()) if m else None)
nastr(); mode('TV'); sh('wm size 1920x1080'); sh('wm density 320'); time.sleep(4)
K={'OK':OK,'vniz':DOWN,'vverh':UP,'vlevo':LEFT,'vpravo':RIGHT,'nazad':BACK}
def spisok(N): return any('Вид телегида' in t for t,_,_,_ in N)
def okna():
    for _ in range(4):
        N=nodes(); T=[t for t,_,_,_ in N]
        if any('Больше не напоминать' in t for t in T): key(DOWN); key(DOWN); key(OK,2)
        elif any(w in t for t in T for w in ('Доступно обновление','Обновление скачано','Сортировка каналов')): print('  лишнее окно',T[:4]); key(BACK,2)
        else: return N
    return N
def vpleer(tag):
    """Плеер на весь экран: из списка вниз до строк и OK."""
    for i in range(5):
        N=okna()
        if not spisok(N): print('  в плеере',tag); return True
        key(DOWN,.6); key(OK,9)
    print('НЕТ плеера',tag); shot(tag+'-net-pleera'); return False
def otkryt(tag):
    start(16); okna(); shot(tag+'-dom')
    if spisok(nodes()): key(OK,9)
    vpleer(tag); time.sleep(4)
def proba(tag,klav='OK vpravo vpravo vlevo vniz vpravo vverh',gap=.9):
    if not vpleer(tag): return
    time.sleep(9); print('  проба',tag)
    for i,k in enumerate(klav.split()): key(K[k],gap); shot(f'{tag}-{i}{k}')
    time.sleep(12); key(OK,1.2); shot(tag+'-snova'); key(BACK,1.5); shot(tag+'-nazad'); alive(tag)
def zap(n):
    for _ in range(n): vpleer('zap'); time.sleep(6); key(UP,7)
def razom(tag,*k,zhdat=1.2):
    """Клавиши одной командой, почти без промежутка: OK до того, как недавние прочитаны."""
    vpleer(tag); time.sleep(8); sh('input keyevent '+' '.join(str(K[x]) for x in k)); time.sleep(zhdat); shot(tag+'-0'); key(RIGHT,.9); shot(tag+'-1vpravo'); key(RIGHT,.9); shot(tag+'-2vpravo'); key(DOWN,.9); shot(tag+'-3vniz'); time.sleep(12)
if VER=='31-32':
    otkryt('do'); zap(3); proba('do31'); print(adb('install','-r','-g','b.apk',t=200)); print('  версия',sh(f'dumpsys package {P} | grep versionName').strip())
print('=== недавние'); otkryt('n'); proba('n0'); zap(1); proba('n1'); zap(2); proba('n3')
print('=== быстро'); razom('b1','vverh','OK'); razom('b2','vverh','OK','vpravo'); vpleer('b3'); time.sleep(8); key(UP,.25); key(OK,1); shot('b3-0'); key(RIGHT); shot('b3-1vpravo'); key(DOWN); shot('b3-2vniz'); time.sleep(12)
vpleer('info'); key(UP,3); shot('info-sama'); key(OK); shot('info-ok'); key(RIGHT); shot('info-vpravo'); key(DOWN); shot('info-vniz'); time.sleep(12)
zap(6); proba('n10')
print('=== медленно'); S.Popen(['adb','shell','for i in 1 2 3 4 5 6 7 8; do (while :; do :; done) & done; wait'],stdout=S.DEVNULL,stderr=S.DEVNULL)
time.sleep(3); proba('medl','OK vpravo vpravo vniz vpravo',2.5); razom('medl-b','vverh','OK',zhdat=4); print(sh("top -b -n1 | head -8")); start(1); sh("for p in $(ps -A -o PID,NAME | grep -w sh | sed 's/^ *//' | cut -d' ' -f1); do [ $p != $$ ] && kill -9 $p; done"); time.sleep(15)
for tag,f in (('bez-nedavnih',[flag('player_recents',False)]),('pauza-efira',[flag('player_recents',True),flag('timeshift_enabled',True)]),('steklo',[flag('timeshift_enabled',False),flag('player_glass_panel',True),flag('player_about',False)]),('kolonki',[flag('player_glass_panel',False),flag('player_panel_columns',True),flag('player_programme_first',True)])):
    print('===',tag); nastr(*f); otkryt(tag); proba(tag)
print('=== системный плеер'); dvizhok('SYSTEM'); otkryt('sys'); proba('sys')
print('=== vlc'); dvizhok('VLC'); otkryt('vlc'); proba('vlc')
print('жив в конце',sh(f'pidof {P}').strip())
