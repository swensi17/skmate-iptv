# The phone's own way back to an older version: the copy, the older one, the data in it, the newer one again and the file on its first page. python3 telotkat.py <tuda|vid> <apk>
import sys,json
WHAT,APK=sys.argv[1],sys.argv[2]; sys.argv[1]='phone'
from slab import *
sys.argv[1]='none'
import otkat as ot
OLD=os.environ.get('OLD','2.9.20'); ok=ot.ok; NAME='^SkMate-IPTV-backup'; FILE=NAME[1:]
SMALL='wm size 1080x1920; wm density 480'
def has(pat): return re.search(pat,names_()) is not None
def row(pat,least=10,tries=40,foot=.995):
    # The row by the finger, brought into sight by a swipe.
    w,h=size()
    for i in range(tries):
        d=dump(); n=None if d is None else find(d,pat,least)
        if n is not None and box(n)[3]<h*foot: b=box(n); return (b[0]+b[2])//2,(b[1]+b[3])//2
        sh(f'input swipe {w//2} {int(h*.75)} {w//2} {int(h*.45)} 500'); time.sleep(1.2)
    say('no row',pat,names_()[:500]); ot.pic('net-'+re.sub(r'\W','',pat)[:14]); return None
def size(): m=re.findall(r'(\d+)x(\d+)',sh('wm size'))[-1]; return int(m[0]),int(m[1])
def go(pat,after=3,**k): p=row(pat,**k); p and touch(p); time.sleep(after); return p is not None
def settings_(): begin(); time.sleep(10); p=spot('^Настройки',10,5); p and touch(p); time.sleep(3)
def wait(pat,secs=180):
    t=time.time()
    while time.time()-t<secs:
        if has(pat): return True
        time.sleep(3)
    say('waited in vain',pat,names_()[:500]); return False
def glass(x,y):
    # A true touch, sent by the screen's own device and not by the command that types for a person.
    global GL
    if 'GL' not in globals():
        d=None; GL=None
        for l in sh('getevent -lp').splitlines():
            if l.startswith('add device'): d=l.split()[-1]; mx=None
            m=re.search(r'ABS_MT_POSITION_X.*max (\d+)',l); mx=int(m[1]) if m else mx if d else None
            m=re.search(r'ABS_MT_POSITION_Y.*max (\d+)',l)
            if m and mx: GL=(d,mx,int(m[1])); break
        say('glass',GL)
    d,mx,my=GL; w,h=size(); e=lambda *q:''.join(f'sendevent {d} {a}; ' for a in q)
    sh(e('3 47 0','3 57 7',f'3 53 {x*mx//w}',f'3 54 {y*my//h}','3 58 50','1 330 1','0 0 0')+'sleep 0.08; '+e('3 57 4294967295','1 330 0','0 0 0'))
def files(pic=None,name=NAME,pause=3):
    # The system's own window: the file is among the recent ones or in its Downloads.
    time.sleep(4); pic and ot.pic(pic)
    def roots(d):
        n=find(d,'^Downloads?[|]|^Загрузки[|]|^Скачанные',10)
        if n is None: n=find(d,'Show roots|Показать корн|Открыть боков|навигац',10)
        if n is not None: tap(n)
    for s in range(10):
        d=ot.seen(); n=find(d,name,5)
        if n is None: roots(d); time.sleep(3); continue
        b=box(n); x,y=(b[0]+b[2])//2,(b[1]+b[3])//2
        if s in (0,3): how='tap'; sh(f'input tap {x} {y}')
        elif s in (1,2,4,5): how='glass'; glass(x,y)
        else:
            # The keys go down the list until the copy itself is under them.
            how='keys'; key(61,wait=.5)
            for _ in range(8):
                u=ot.focused(); say('under the keys',u[:120])
                if re.search(name.strip('^'),u): break
                key(20,wait=.6)
            else: continue
            key(66,wait=1)
        time.sleep(2+pause)
        if P in ot.front(): say('taken by',how,s); return True
        say('not taken by',how,s,ot.front())
    say('the file is not seen',names_()[:600]); ot.pic('net-fayla')
    # The same window opened with no app of ours: does it take a touch at all?
    sh('am force-stop com.google.android.documentsui; am force-stop com.android.documentsui; echo a > /sdcard/Download/proba.txt'); say(sh("am start -W -a android.intent.action.OPEN_DOCUMENT -c android.intent.category.OPENABLE -t '*/*'")); time.sleep(5); f0=ot.front(); d=ot.seen(); n=find(d,name,5)
    if n is not None: tap(n); time.sleep(5)
    say('INFO control: the window without the app',f0,'->',ot.front(),'the file was there',n is not None); ot.pic('kontrol'); return False
def okno():
    # Does the system's own window of a file take a touch at all: first with our app taken off the device, then opened by it.
    global GL
    devs=[]; d=None
    for l in sh('getevent -lp').splitlines():
        if l.startswith('add device'): d=l.split()[-1]; mx=None
        m=re.search(r'ABS_MT_POSITION_X.*max (\d+)',l); mx=int(m[1]) if m else mx if d else None
        m=re.search(r'ABS_MT_POSITION_Y.*max (\d+)',l)
        if m and mx: devs.append((d,mx,int(m[1])))
    say('glasses',devs); say(sh("dumpsys input | grep -E 'Device [0-9]+: |AssociatedDisplay|Path: |Viewport INTERNAL'")[:3000])
    def try_(who,open_):
        res={}
        for how in ('tap','hold','icon','tap-recent','hold-recent','keys'):
            sh('am force-stop com.google.android.documentsui; am force-stop com.android.documentsui'); open_(); time.sleep(6)
            if 'recent' not in how:
                m=find(ot.seen(),'Show roots',5); m is not None and tap(m); time.sleep(2); m=find(ot.seen(),'^Downloads?[|]',10); m is not None and tap(m); time.sleep(4)
            d=ot.seen(); n=find(d,'^proba',5); ot.pic(f'okno-{who}-{how}')
            if 'PickActivity' not in ot.front() or n is None: res[how]='no window or file '+ot.front(); continue
            b=box(n); x,y=(b[0]+b[2])//2,(b[1]+b[3])//2
            if how.startswith('tap'): sh(f'input tap {x} {y}')
            elif how.startswith('hold'): sh(f'input swipe {x} {y} {x} {y} 120')
            elif how=='icon': sh(f'input tap {size()[0]//2} {y+20}')
            else:
                key(61,wait=.5)
                for _ in range(8):
                    if 'proba' in ot.focused(): key(66,wait=1); break
                    key(20,wait=.6)
            time.sleep(5); res[how]='taken' if 'PickActivity' not in ot.front() else 'not taken'
        say('INFO',who,json.dumps(res)); ot.pic('okno-'+who)
    for i in (1,2): sh(f'echo a > /sdcard/Download/proba{i}.txt; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/proba{i}.txt')
    say('scan',sh('content call --uri content://media --method scan_volume --arg external_primary')); say(sh('content query --uri content://media/external/file --projection _display_name:owner_package_name | grep proba')); key(3,wait=2); start="am start -W -a android.intent.action.OPEN_DOCUMENT -c android.intent.category.OPENABLE -t '*/*'"
    sh(f'pm uninstall {P}'); try_('without-the-app',lambda:(key(3,wait=1),sh(start)))
    sh('wm size reset; wm density reset'); try_('plain-screen',lambda:(key(3,wait=1),sh(start))); sh(SMALL)
    adb('install','-g',f'a/{APK}.apk'); begin(); time.sleep(12); press('Принять',4)
    def ours(): begin(); time.sleep(8); go('^Восстановление резервной копии')
    try_('from-the-app',ours)
def favourites(k=4):
    c=ot.obnova.pull(); now=int(time.time()*1000); pr=c.execute('select id from profiles').fetchone()[0]
    for (i,) in c.execute(f'select id from channels order by id limit {k} offset 2').fetchall(): c.execute('insert or ignore into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(pr,'LIVE',i,now))
    c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close(); d=ot.obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); ot.obnova.own(d)
def same(what,was,now):
    for a,k in (('playlists','sources'),('channels','channels'),('favourites','fav')): ok(f'{what}: {a} are the same',was[k]==now[k] and bool(was[k]),now[k] if k!='fav' else len(now[k]))
def to_version():
    settings_(); ok('the row Другие версии',go('^Другие версии')); ok('the list came',wait(r'2\.9\.3\d',60)); ot.pic('versii'); ok('the older one is in the list',go('^'+OLD.replace('.',r'\.')+'([|]|$)',5,tries=30)); ot.pic('shagi-1')
def back_from_first(tagp):
    ok(f'{tagp}: the first page offers the copy',wait('Восстановление резервной копии',60)); ot.pic(f'{tagp}-pervyy'); go('^Восстановление резервной копии'); r=files(f'{tagp}-vybor'); t0=time.time()
    ok(f'{tagp}: the file is taken',r)
    for i in range(40):
        t=names_()
        if re.search('^|Прямой эфир|Каналы',t) and 'Восстановление' not in t and 'Добавить плейлист' not in t: break
        time.sleep(3)
    say('from the file to the app, s',round(time.time()-t0)); time.sleep(60); ot.pic(f'{tagp}-posle')
def tuda():
    sh(SMALL); begin(); time.sleep(10); sh(f'am force-stop {P}'); time.sleep(3); favourites(); was=ot.state(); say('BEFORE',json.dumps(was,ensure_ascii=False))
    to_version(); f0=ot.front(); go('^3\\. '); ok('nothing is removed before both files',ot.version()!='-' and ot.front()==f0 and ot.front().startswith(P),ot.front())
    go('^1\\. ',4); ot.pic('parol'); go('^Экспортировать без шифрования',5)
    if 'permissioncontroller' in ot.front() or 'packageinstaller' in ot.front(): ot.pic('dostup'); n=find(ot.seen(),'^(ALLOW|Allow|Разрешить|РАЗРЕШИТЬ)[|]',10); n is not None and tap(n); time.sleep(4)
    w,h=size(); sh(f'input swipe {w//2} {int(h*.4)} {w//2} {int(h*.85)} 300'); saved=False
    for i in range(60):
        l=sh('ls -l /sdcard/Download'); saved=FILE in l and OLD in l and not has('Скачивание|Загрузка')
        if saved: break
        time.sleep(4)
    ok('the copy and the older file are saved',saved,sh('ls -l /sdcard/Download')); ot.pic('shagi-2'); w,h=size(); sh(f'input swipe {w//2} {int(h*.8)} {w//2} {int(h*.2)} 500'); time.sleep(2); ot.pic('shagi-3'); t=names_()
    ok('the last step tells the way of that version','Настройки › Тип устройства › Телевизор › Резервные копии' in t and FILE in t)
    go('^3\\. ',5); ot.pic('udalenie'); n=find(ot.seen(),'^(OK|ОК|Удалить|Uninstall)[|]',10); ok('the system asks to remove',n is not None,ot.front()); n is not None and tap(n); time.sleep(12); ok('the newer one is gone',ot.version()=='-',ot.version())
    apk=next((x for x in sh('ls /sdcard/Download').splitlines() if OLD in x),''); sh(f"cp '/sdcard/Download/{apk}' /data/local/tmp/old.apk"); say('install old',apk,sh('pm install /data/local/tmp/old.apk')); ok('the older one is in',ot.version()==OLD,ot.version())
    older(was)
    BLIND.clear(); say('remove the older',sh(f'pm uninstall {P}')); say('install',adb('install','-g',f'a/{APK}.apk')); begin(); time.sleep(12); press('Принять',4); back_from_first('snova'); now=ot.state(); say('AGAIN',json.dumps(now,ensure_ascii=False)); same('the newer one again',was,now); ok('the version',ot.version().startswith('2.9.35'),ot.version()); crash('tuda')
def aside():
    for i in range(3):
        if has('Обновить сейчас|^Обновление приложения|/ Обновление приложения'): press('^Позже',4); has('Обновление приложения') and key(4,wait=3)
        elif has('Наш чат в Telegram'): press('^Понял, спасибо',4)
        else: return
def older(was):
    if API<30: say(subprocess.run('sudo apt-get update -qq; sudo apt-get install -y -qq tesseract-ocr tesseract-ocr-rus >/dev/null; tesseract --list-langs',shell=True,capture_output=True,text=True).stdout.split()); eye_on()
    # The way of its last step, by the finger.
    sh(SMALL); begin(); time.sleep(12); press('Принять',4); time.sleep(6); aside(); ot.pic('staraya-pervyy'); p=spot('^Настройки',10,3); p and touch(p); time.sleep(8); aside()
    if 'Тип устройства' not in names_(): p=spot('^Настройки',10,2); p and touch(p); time.sleep(3)
    ok('the older one: Тип устройства',go('^Тип устройства',3,tries=20)); ok('the older one: Телевизор',go('^Телевизор([|]|$)',8)); ot.pic('staraya-tv-telefon'); upright=False
    for i in range(6):
        aside(); t=names_()
        if i and re.search('Резервные копии',t): upright=True; break
        if 'Резервные копии' in t: upright=True; break
        if i==0: key(4,wait=3)  # what the line says: back once
        else: sh('input swipe 540 1500 540 700 500'); time.sleep(2)
        ot.pic(f'staraya-stoymya-{i}')
    ok('the older one: back once shows the sections',upright); found=go('^Резервные копии',6)
    time.sleep(4); ot.pic('staraya-kopii'); ok('the older one: Резервные копии',found); go('^Восстановить из файла',6); ot.pic('staraya-fayl'); done=False
    given=False; hidden=None
    for s in range(30):
        r=dump(); t='' if r is None else texts(r); say('back',s,ot.front(),t[:260]); s<14 and ot.pic(f'staraya-shag-{s}')
        if re.search('Восстановлен[оаы]? ',t): done=True; break
        f=ot.front()
        if P not in f and ('ettings' in f or 'ermission' in f):
            # The system's own page: the switch for all files, or on Android 10 and older the way to it.
            ot.pic(f'staraya-dostup-{s}'); n=next((x for x in r.iter('node') if 'Switch' in x.get('class','')),None)
            if n is None: n=find(r,'^Allow access|^Allow$|^Allow[|]|^Storage|^Files and media|^Permissions',5)
            if n is not None: tap(n); time.sleep(2)
            ot.pic(f'staraya-dostup-{s}-posle'); acc=sh(f'appops get {P} MANAGE_EXTERNAL_STORAGE')+sh(f'dumpsys package {P} | grep -m1 "READ_EXTERNAL_STORAGE: granted"'); say('access now',acc)
            if 'allow' in acc.lower() or 'granted=true' in acc:
                given=True
                for _ in range(4):
                    if P in ot.front(): break
                    key(4,wait=3)
            continue
        if not given and re.search('Загрузки',t) and 'Выдать' in t and find(r,NAME,10) is None:
            if re.search('Память.{0,12}Загрузки',t) and 'свободно' not in t: hidden=True
            if hidden: n=find(r,'^Выдать',10); ot.pic('staraya-ne-vidno'); n is not None and tap(n); time.sleep(4); continue
        if 'Что восстановить' in t: sh('input swipe 540 1400 540 600 400'); time.sleep(1); r=dump()
        for p in (NAME,'^Выбрать файл','^Download[|]|^Загрузки[|]','Внутренняя память|^Память','^Восстановить[|]','^Понятно|^Я понимаю','^Продолжить'):
            n=None if r is None else find(r,p,20)
            if n is not None: tap(n); time.sleep(5); break
        else: time.sleep(4)
    say('INFO the file was hidden before the access:',hidden,'| access given by the finger:',given); ok('the older one took the copy',done); time.sleep(20); ot.pic('staraya-itog'); now=ot.state(); say('OLDER at once',json.dumps(now,ensure_ascii=False))
    begin(); time.sleep(75); ot.pic('staraya-perezapusk'); now=ot.state(); say('OLDER after a restart',json.dumps(now,ensure_ascii=False)); say('INFO the channels come by themselves after a restart:',now['channels']>0)
    if not now['channels']: refresh_list()
    now=ot.state(); say('OLDER',json.dumps(now,ensure_ascii=False)); same('in the older one',was,now)
def refresh_list():
    # As the line says: the type of device set back (here by its file), then the playlist refreshed by the finger.
    begin(); time.sleep(10)
    if 'Кто смотрит' in names_(): press('^Профиль',6)
    aside(); sh("echo '<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\" ?><map><string name=\"mode\">PHONE</string></map>' > /data/local/tmp/dm.xml"); d=f'/data/data/{P}/shared_prefs'; u=sh(f'stat -c %U:%G {d}'); sh(f'am force-stop {P}; cp /data/local/tmp/dm.xml {d}/device_mode.xml; chown {u} {d}/device_mode.xml; chmod 660 {d}/device_mode.xml; restorecon -R {d}')
    for i in range(4):
        settings_() if i==0 else None; aside()
        if has('Тип устройства|Сменить профиль'): break
        q=spot('^Настройки',10,2); q and touch(q); time.sleep(3)
    ot.pic('staraya-telefon'); go('^Плейлисты',5); ot.pic('staraya-pleylisty')
    for i in range(6):
        t=names_(); say('refresh',i,t[:400])
        p=spot('^Обновить|^Синхронизировать|[|]Обновить',10,2)
        if p: touch(p); time.sleep(6); ot.pic('staraya-obnovlenie'); time.sleep(90); return
        p=spot('^Мой плейлист',10,2); p and touch(p); time.sleep(4); ot.pic(f'staraya-pleylist-{i}')
def vid():
    sh(SMALL); favourites(); was=ot.state()
    for name,wm,font in () if os.environ.get('OKNO') else (('360',SMALL,1.0),('360-krupno',SMALL,1.3),('412-krupno','wm size 1080x2340; wm density 420',2.0),('planshet','wm size 1200x1920; wm density 240',1.0),('planshet-bokom','wm size 1920x1200; wm density 240',1.0)):
        sh(wm+f'; settings put system font_scale {font}'); time.sleep(4); settings_(); ot.pic(f'{name}-nastroyki'); go('^Резервная копия'); ot.pic(f'{name}-kopiya'); ok(f'{name}: both rows of the copy',has('Создать копию') and has('Восстановить')); key(4,wait=2)
        ok(f'{name}: Другие версии',go('^Другие версии')); wait(r'2\.9\.3\d',60); ot.pic(f'{name}-versii'); go(r'^2\.9\.20([|]|$)',4,tries=30); ot.pic(f'{name}-shagi'); w,h=size(); sh(f'input swipe {w//2} {int(h*.8)} {w//2} {int(h*.2)} 500'); time.sleep(2); ot.pic(f'{name}-shagi-niz'); key(4,wait=2); ok(f'{name}: Back leads to the list',has('Другие версии')); ot.pic(f'{name}-versii-nazad')
    sh(SMALL+'; settings put system font_scale 1.0'); time.sleep(3)
    for v in () if os.environ.get('OKNO') else ('2.9.19','2.7.7'):
        settings_(); go('^Другие версии'); wait(r'2\.9\.3\d',60); go('^'+v.replace('.',r'\.')+'([|]|$)',4,tries=45); sh('input swipe 540 1500 540 500 500'); time.sleep(2); ot.pic(f'shagi-{v}')
    settings_(); go('^Проверить обновления',10); ot.pic('okno'); ok('the window leads to the versions',has('Другие версии')); p=spot('^Другие версии',10,3); p and touch(p); ok('and there they are',wait(r'2\.9\.3\d',60)); ot.pic('okno-versii')
    settings_(); go('^Резервная копия'); go('^Создать копию',4)
    if has('Какие профили'): go('^Продолжить')
    d=ot.seen(); n=find(d,'^Пароль',10); e=next((x for x in d.iter('node') if 'EditText' in x.get('class','')),n); e is not None and tap(e); time.sleep(1); sh('input text proba1'); time.sleep(1); ot.pic('kopiya-parol'); key(4,wait=2); go('^Зашифровать и экспортировать',4); ok('saved under a password',wait('Сохранено в',90)); ot.pic('kopiya-est'); say(sh('ls -l /sdcard/Download'))
    go('^Восстановить',3); ok('the picker',files('vybor')); ok('the password is asked',wait('ароль',30)); ot.pic('vernut-parol')
    for w_ in ('nepravda','proba1'):
        d=ot.seen(); e=next((x for x in d.iter('node') if 'EditText' in x.get('class','')),None); e is not None and tap(e); time.sleep(1); sh(f'input text {w_}'); time.sleep(1); key(4,wait=2); go('^Разблокировать',6); ot.pic(f'vernut-{w_}')
        if w_=='nepravda': ok('a wrong password is told',has('еверный|е подош|е подход'),names_()[:200])
    for name,wm in (('planshet','wm size 1200x1920; wm density 240'),('planshet-bokom','wm size 1920x1200; wm density 240'),('bokom','wm size 1920x1080; wm density 420')):
        # The window turned over the tablet's own panel: its buttons have to stand above it.
        sh(wm); time.sleep(6); ot.pic(f'chto-{name}'); n=find(dump(),'^Восстановить([|]|$)',10); say('button',name,n is not None and box(n),size(),re.findall(r'type=navigationBars[^}]*frame=(\[[^ ]*\])',sh('dumpsys window windows'))[:2]); ok(f'{name}: the window is there',has('Что восстановить'))
    sh(SMALL); time.sleep(5)
    ok('what to take is asked',has('Что восстановить')); go('^Восстановить([|]|$)',3); ok('brought back',wait('Восстановлен',120)); ot.pic('vernuli'); now=ot.state(); same('from the settings',was,now)
    sh('echo nothing > /sdcard/Download/plohoy.own'); sh(f'pm clear {P}'); begin(); time.sleep(12); press('Принять',4); ot.pic('pervyy-360')
    for name,wm,font in (('krupno',SMALL,1.3),('412-krupno','wm size 1080x2340; wm density 420',2.0),('bokom','wm size 1920x1080; wm density 480',1.0),('planshet','wm size 1200x1920; wm density 240',1.0),('360',SMALL,1.0)):
        sh(wm+f'; settings put system font_scale {font}'); time.sleep(5); ot.pic(f'pervyy-{name}'); ok(f'first page {name}: three ways',all(x in names_() for x in ('Добавить плейлист','Настройки','Восстановление резервной копии')))
    go('^Восстановление резервной копии'); files(name='^plohoy',pause=1); t=names_(); ot.pic('plohoy'); ok('a file that is no copy is told',re.search('Не удалось|не читается|Не читается',t) is not None,t[:300]); time.sleep(6)
    go('^Восстановление резервной копии'); files(); ok('the first page asks the password',wait('ароль',30)); ot.pic('pervyy-parol'); d=ot.seen(); e=next((x for x in d.iter('node') if 'EditText' in x.get('class','')),None); e is not None and tap(e); time.sleep(1); sh('input text proba1'); time.sleep(1); key(4,wait=2); go('^Разблокировать',3); time.sleep(75); ot.pic('pervyy-posle'); same('from the first page with a password',was,ot.state()); crash('vid')
BLIND=[]
def by_eye():
    # Android 9 gives no words of the look for a TV: they are read off the picture.
    import xml.etree.ElementTree as ET
    open('eye.png','wb').write(adb('exec-out','screencap -p',out=True)); t=subprocess.run(['tesseract','eye.png','-','--psm','11','-l','rus+eng','tsv'],capture_output=True,text=True).stdout
    lines={}
    for l in t.splitlines()[1:]:
        c=l.split('\t')
        if len(c)>11 and c[11].strip() and float(c[10])>30: lines.setdefault(tuple(c[1:5]),[]).append((c[11],*map(int,c[6:10])))
    r=ET.Element('eye')
    for w in lines.values():
        while len(w)>1 and len(re.sub(r'\W','',w[0][0]))<3: w=w[1:]  # the icon before the words
        x0=min(x[1] for x in w); y0=min(x[2] for x in w); ET.SubElement(r,'node',{'text':' '.join(x[0] for x in w),'content-desc':'','class':'','clickable':'true','bounds':f"[{x0},{y0}][{max(x[1]+x[3] for x in w)},{max(x[2]+x[4] for x in w)}]"})
    return r
def eye_on():
    # Only where the system gives nothing.
    import drive; old=drive.dump
    def both(name='u.xml'):
        # The system waits long before it gives up: once it did, it is asked every eighth time.
        r=None if BLIND and BLIND[0]%8 else old(name)
        if r is not None: BLIND.clear(); return r
        BLIND[:]=[(BLIND or [0])[0]+1]; return by_eye()
    for m in list(sys.modules.values()):
        if getattr(m,'dump',None) is old: m.dump=both
import subprocess
API=int(sh('getprop ro.build.version.sdk')); still(False); sh('wm size 1080x1920; wm density 420'); setup(APK); say('playlist is in',names_()[:200]); part(globals()[WHAT]); say('FAILED',ot.BAD); sys.exit(1 if ot.BAD else 0)
