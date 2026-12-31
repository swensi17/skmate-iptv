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
mode('PHONE')
for raz in range(3):
    start(25); shot('pervyi'); tap('Принять',must=False); 
    if not any('Канал arhiv' in t for t,_,_,_ in nodes()):
        tap('Добавить плейлист'); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); key(BACK); time.sleep(1); shot('adres'); (tap('Начать импорт',after=20,must=False) or (hit([540,955,540,955]),time.sleep(20))); tap('Позже',wait=3,must=False)
    if any('Канал arhiv' in t for t,_,_,_ in nodes()): break
    print('импорт ещё раз')
shot('import'); names('после импорта')

sh(f'am force-stop {P}'); keep('shared_prefs/live_player.xml',b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"choice\">SYSTEM</string>\n</map>\n")
import json
def sloy():
    L=[l.strip() for l in sh('dumpsys SurfaceFlinger --list').splitlines() if 'SurfaceView' in l and P in l and 'Background' not in l and 'Bounds' not in l]
    L=[re.sub(r'^RequestedLayerState\{(.*?) parentId.*',r'\1',l) for l in L]
    return L
def kadry(sek):
    """Когда кадры видео выходили на экран (секунды от загрузки) и когда смотрели."""
    got=set(); end=time.time()+sek; nz=''
    while time.time()<end:
        L=sloy(); c=' ; '.join(f"echo ==; dumpsys SurfaceFlinger --latency '{l}'" for l in L[-3:])
        if L and L[-1]!=nz: nz=L[-1]; print('  слои',L)
        for l in (sh(c) if c else '').splitlines():
            x=l.split()
            if len(x)==3 and x[1].isdigit() and 0<int(x[1])<9e18: got.add(int(x[1]))
        time.sleep(1.2)
    return sorted(x/1e9 for x in got)
OTM=[]
def otm(tag): OTM.append((float(sh('cat /proc/uptime').split()[0]),tag))
def odin(k,sek,otkryt=None):
    OTM.clear()
    print(f'=== {k}'); start(14); adb('logcat','-c'); (otkryt or (lambda: tap(f'Канал {k}',wait=20,after=0)))(); K=kadry(sek) if isinstance(sek,int) else sek(); shot(k)
    j=adb('logcat','-d','-v','time').decode('utf8','ignore'); open(f'out/log-{k}.txt','w').write(j)
    pau=[(round(a-K[0],1),round(b-a,1)) for a,b in zip(K,K[1:]) if b-a>.7]; do=round(float(sh('cat /proc/uptime').split()[0])-K[-1],1) if K else -1
    print(f'  кадров {len(K)}, от первого до последнего {round(K[-1]-K[0],1) if K else 0} с, после последнего {do} с'); print('  ПАУЗЫ',k,json.dumps(pau))
    print('  отметки',[(round(t-K[0],1),n) for t,n in OTM] if K else OTM)
    for l in j.splitlines():
        if 'OwnTV-LivePreviewEngine' in l and not re.search(r'decoder:|url=',l): print('   ',l[:210])
    if not any('LivePreviewEngine' in l for l in j.splitlines()): print('   журнал без строк плеера, длина',len(j))
    if 'FATAL EXCEPTION' in j: print('!!! ПАДЕНИЕ',j[j.index('FATAL EXCEPTION'):][:1500])

import threading
chast=sys.argv[1]
flag=lambda k,v: bytes([0x0A,len(k)+6,0x0A,len(k)])+k.encode()+bytes([0x12,2,0x08,1 if v else 0])
def menu(k):
    y=([(b[1]+b[3])//2 for s,b,_,_ in nodes() if f'Канал {k}' in s and b[1]>960] or [1077])[-1]; print('  меню канала на',y); hit([985,y-5,985,y+5]); time.sleep(3)
def fail_zapisi():
    L=sh("find /data/data/%s /sdcard /data/media/0 -size +500k \\( -name '*.ts' -o -name '*.mp4' -o -name '*.part' \\) 2>/dev/null"%P).split('\n'); print('  файлы',L); return [l.strip() for l in L if l.strip()]
def papka(tag):
    print('  папка копии',tag,'|',' '.join(sh(f"cd /data/data/{P}; for d in $(find . -type d -name '*timeshift*'); do echo $d; du -sk $d; find $d -type f | wc -l; done").split()))
def est(): return [(s,b) for s,b,_,_ in nodes() if b[1]>60 and b[3]<680]
def panel():
    for _ in range(3):
        L=[x for x in est() if x[1][0]<368<x[1][2] and x[1][1]<370<x[1][3] and x[1][2]-x[1][0]<300]
        if L: return True
        sh('input tap 540 200'); time.sleep(.5)
    print('   панели нет',est()); return False
def shag(x,n):
    panel(); sh('; '.join([f'input tap {x} 370; sleep 0.3']*n))
def vid(tag):
    panel(); shot(tag); print('  ',tag,[s for s,b in est()],'снято',time.time())
def vkl(on): sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',flag('timeshift_enabled',on))
if chast=='styk':
    vkl(True)
    odin('pstyk',160); papka('styk')
    def pauza():
        K=kadry(40); say('до паузы'); shot('do'); key(127); otm('пауза'); time.sleep(3); a=say('пауза'); shot('pauza1')
        if not a or a[0]!=2: sh('input tap 540 370'); time.sleep(1); names('панель'); key(85); say('пауза ещё раз')
        time.sleep(20); shot('pauza2'); papka('на паузе'); key(126); otm('дальше'); K+=kadry(6); shot('posle'); K+=kadry(120); say('после паузы'); vid('otstaet'); return sorted(set(K))
    odin('pauza',pauza)
    odin('pdor',150); odin('progrev',60)
elif chast=='nazad':
    vkl(True)
    def nazad():
        K=kadry(95); vid('efir')
        otm('назад'); shag(368,5); K+=kadry(8); vid('nazad1'); K+=kadry(30); vid('nazad2')
        otm('назад ещё'); shag(368,4); K+=kadry(8); vid('nazad3')
        otm('вперёд'); shag(710,6); K+=kadry(8); vid('vpered'); K+=kadry(15)
        papka('перед эфиром'); time.sleep(6); sh('input tap 540 200; sleep 0.8; input tap 833 603'); otm('в эфир'); K+=kadry(8); vid('vefire'); K+=kadry(70); vid('vefire2'); return sorted(set(K))
    odin('pnazad',nazad); key(BACK,2); key(BACK,2); names('вышли'); papka('вышли'); start(14); papka('после перезапуска')
    def zapis():
        time.sleep(1); menu('pzapis'); names('меню'); tap('Записать',wait=6,after=2); tap('Канал pzapis',wait=6,after=0); K=kadry(140); papka('с записью'); key(BACK,8); menu('pzapis'); names('меню'); tap('Остановить запись',wait=6,after=8); return K
    odin('pzapis',zapis)
    for i,l in enumerate([x for x in fail_zapisi() if 'timeshift' not in x][:3]): open(f'out/zapis{i}'+os.path.splitext(l)[1],'wb').write(adb('exec-out','cat',l,t=120)); print('  взят',l,os.path.getsize(f'out/zapis{i}'+os.path.splitext(l)[1]))
elif chast=='odin':
    for k,s in (('odinnazad',150),('odindor',150),('odinpozdno',150),('odinobryv',100)): odin(k,s)
else:
    def film():
        tap('Кино',wait=8,after=8,exact=True); names('кино'); shot('kino')
        if not tap('Фильм стенда',wait=8,after=6,must=False): tap('Поиск',exact=True,after=4); tap('#edit',must=False); sh('input text stenda'); names('поиск'); tap('Фильм стенда',after=6)
        names('фильм'); tap('Смотреть',wait=8,after=0,must=False)
    odin('film',40,film); say('фильм')
    def arhiv():
        tap('Канал arhiv',wait=20,after=8); tap('Программа',exact=True,after=5); names('программа'); shot('programma')
        W=[(b,t) for t,b,_,_ in nodes() if 'Передача' in t]; print('  передачи',[t for _,t in W])
        n=[(b,t) for b,t in W if re.search(r'Передача 5\d',t)]; hit((n or W)[-1][0] if W else [540,1300,540,1300]); time.sleep(4); names('передача'); shot('peredacha'); tap('Смотреть с начала',wait=8,after=0)
    odin('arhiv',50,arhiv); say('архив')
    def zapis():
        end=[]
        def kad(): end.extend(kadry(185))
        time.sleep(1); menu('zapis'); names('меню'); shot('menu-zapis'); tap('Записать',wait=6,after=2,exact=False); shot('pishem')
        t=time.time(); K=kadry(140); print('  запись шла',round(time.time()-t)); menu('zapis'); names('меню'); tap('Остановить запись',wait=6,after=8); return K
    odin('zapis',zapis)
    for i,l in enumerate(fail_zapisi()[:4]): open(f'out/zapis{i}'+os.path.splitext(l)[1],'wb').write(adb('exec-out','cat',l,t=120)); print('  взят',l,os.path.getsize(f'out/zapis{i}'+os.path.splitext(l)[1]))
    sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',flag('timeshift_enabled',True))
    def pauza():
        K=kadry(40); say('до паузы'); key(127); time.sleep(2); a=say('пауза'); shot('pauza1')
        if not a or a[0]!=2: sh('input tap 540 370'); time.sleep(1); names('панель'); shot('panel'); key(85); say('пауза ещё раз')
        time.sleep(12); shot('pauza2'); time.sleep(12); key(126); K+=kadry(90); say('после паузы'); return sorted(set(K))
    odin('pauza',pauza)
    sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',flag('timeshift_enabled',False)); sh(f'rm -f /data/data/{P}/shared_prefs/live_player.xml')
    odin('progrev',75); print('  движок',sh(f"find /data/data/{P} -name 'libvlc*' | head").split()); odin('vlcnazad',150)
