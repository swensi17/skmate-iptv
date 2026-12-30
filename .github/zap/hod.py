import subprocess as S, re, sys, time, os, xml.etree.ElementTree as X
P='uz.skmate.iptv'; os.makedirs('out',exist_ok=True); n=[0]
def adb(*a,t=60):
    try: return S.run(['adb',*a],capture_output=True,timeout=t).stdout
    except S.TimeoutExpired: return b''
def sh(c): return adb('shell',c).decode('utf8','ignore')
def shot(name):
    n[0]+=1; open(f'out/{n[0]:02d}-{name}.png','wb').write(adb('exec-out','screencap','-p'))
def nodes():
    sh('uiautomator dump /sdcard/u.xml'); t=adb('exec-out','cat','/sdcard/u.xml').decode('utf8','ignore')
    try: r=X.fromstring(t[t.index('<?xml'):])
    except Exception: return []
    o=[]
    for e in r.iter('node'):
        s=(e.get('text') or e.get('content-desc') or '').strip(); b=list(map(int,re.findall(r'\d+',e.get('bounds','0 0 0 0'))))
        if s or 'EditText' in e.get('class',''): o.append((s,b,e.get('class','')))
    return o
def tap(*words,wait=8,must=True):
    end=time.time()+wait
    while time.time()<end:
        N=nodes()
        for w in words:
            for s,b,c in N:
                if (w=='#edit' and 'EditText' in c) or (w!='#edit' and w.lower() in s.lower()):
                    sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1.5); print('tap',w,'->',s[:50]); return True
        time.sleep(1)
    if must: print('НЕТ',words,'| на экране:',[s for s,_,_ in nodes()][:40])
    return False
def key(k,c=1,gap=.25):
    for _ in range(c): sh(f'input keyevent {k}'); time.sleep(gap)
def crashed(tag):
    t=adb('logcat','-d',t=60).decode('utf8','ignore'); open(f'out/log-{tag}.txt','w').write(t)
    m=re.search(r'(FATAL EXCEPTION[^\n]*\n[^\n]*uz\.skmate|ANR in uz\.skmate|>>> uz\.skmate)',t)
    if m: print(f'!!! ПАДЕНИЕ {tag}\n'+'\n'.join(t[m.start():].splitlines()[:45]))
    alive=sh(f'pidof {P}').strip(); print('==',tag,'pid',alive or 'НЕТ'); adb('logcat','-c'); return bool(m) or not alive
def start(tag,wait=20):
    sh(f'am force-stop {P}'); adb('logcat','-c'); sh(f'am start -n {P}/tv.own.owntv.MainActivity'); time.sleep(wait); shot(tag); return crashed(tag)
bad=False
print(sh('pm list features | grep -i leanback'), sh('wm size'), sh('dumpsys input | grep -m1 SurfaceOrientation'))
print(adb('install','-r','-g',sys.argv[1]+'.apk',t=120).decode())
start('staroe-1')
def master():
    put=False; last=None; same=0
    for step in range(40):
        N=nodes(); names=[a for a,_,_ in N]; low=' | '.join(names).lower()
        same=same+1 if names==last else 0; last=names
        if 'все каналы' in low or 'канал 1' in low: return True
        if step%2==0: shot(f'm{step}')
        def on(*w): return next((b for x in w for a,b,c in N if a.lower().startswith(x.lower())),None)
        def hit(b): sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2)
        ed=[b for a,b,c in N if 'EditText' in c]
        if on('Принять'): hit(on('Принять'))
        elif put and on('Начать импорт'): hit(on('Начать импорт')); time.sleep(20)
        elif not put and (on('URL-адрес','Ссылка на плейлист','Адрес') or ed) and ('импорт' in low or ed):
            b=on('URL-адрес') or (ed[0] if ed else on('Ссылка на плейлист','Адрес')); hit(b); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(1); shot('adres'); key(66); time.sleep(2)
            put='10.0.2.2' in ' '.join(a for a,_,_ in nodes()); print('адрес',put)
            if not put: key(111)
        else:
            for w in ('Ввести здесь','Ввести на','Ввести','Позже','Начать','Готово','Продолжить','Продолж','Пропустить','Добавить плейлист','Далее','Смотреть'):
                if on(w): print('шаг',w); hit(on(w)); break
            else: key(20); key(23); time.sleep(2)
        if same>4: print('СТОИТ',names[:40]); key(20); key(23); same=0
    print('МАСТЕР НЕ ПРОЙДЕН',names[:40]); return False
print('мастер', master()); time.sleep(15); shot('posle'); bad|=crashed('staroe-import'); start('staroe-2')
print(adb('install','-r','-g',sys.argv[2]+'.apk',t=120).decode())
bad|=start('novoe-1',25)
for k,c,name in ((20,6,'vniz'),(23,1,'kanal'),(23,1,'panel'),(4,2,'nazad'),(21,3,'vlevo'),(20,2,'menu'),(23,1,'razdel'),(20,3,'razdel2'),(4,1,'nazad2'),(21,3,'menu2'),(20,1,'menu3'),(23,1,'razdel3')):
    key(k,c); time.sleep(4); shot(name); bad|=crashed(name)
for i in range(2): bad|=start(f'novoe-{i+2}',15)
print('ИТОГ','ПАДАЕТ' if bad else 'не падает'); sys.exit(bad)
