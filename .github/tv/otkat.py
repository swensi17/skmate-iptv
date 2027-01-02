# 2.9.35: the update window, the install with its permission, the way back to an older version. Real GitHub, real system windows.
# python3 otkat.py <vid|stavit|otkat> <apks>
import json,os,re,sys,time
from osnova import *
import dec26, plavno, obnova, sqlite3
KIND,NAMES=sys.argv[1],sys.argv[2].split(','); API=int(sh('getprop ro.build.version.sdk')); BAD=[]
def seen():
    # The reader of the screen now and then answers with nothing.
    import xml.etree.ElementTree as ET
    for _ in range(8):
        r=dump()
        if r is not None: return r
        time.sleep(2)
    return ET.Element('none')
def ok(name,cond,*more): say('PASS' if cond else 'FAIL',name,*more); cond or BAD.append(name)
def words(): r=dump(); return '' if r is None else texts(r)
def pic(n):
    b=adb('exec-out','screencap -p',out=True); open(f'out/p-{n}.png','wb').write(b); say('PIC',n,'|',words()[:900]); say('  focus',focused()[:200])
def front(): return sh("dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity|ResumedActivity'").split(' u0 ')[-1].split(' ')[0]
def allowed(): return sh(f'appops get {P} REQUEST_INSTALL_PACKAGES').replace('\n',' ')[:120]
def version(): return (re.search(r'versionName=(\S+)',sh(f'dumpsys package {P}')) or [0,'-'])[1]
def said(): return sh("logcat -d | grep -aE 'UpdateManager|unknown|PackageInstaller|InstallStart|Killing.*skmate|installer' | grep -avE 'GC|chatty' | tail -40")
def install(v):
    adb('uninstall',P); sh('logcat -c'); say('install',v,adb('install',f'a/{v}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1')
    if API>=28: sh("settings put global policy_control 'immersive.full=*'")
def enter(v,url='http://10.0.2.2:8000/mix.m3u'):
    install(v); dec26.fresh(url); say('in',dec26.see('^(Ваши каналы|Все каналы)[|]',180)); time.sleep(15); plavno.flag('weather_enabled',False); zoom(112)
def begin(): sh(f'am force-stop {P}'); time.sleep(2); sh(f'am start -W -n {launcher()}'); time.sleep(13)
def settings():
    # "All settings" stands at the foot of the menu.
    for i in range(5,9):
        begin(); time.sleep(5)
        if 'Доступна версия' in words(): key(4,wait=2)
        to_rail(i); key(23,wait=6); t=words()
        if 'Плейлисты' in t and ('Приложение' in t or 'Плеер' in t): return True
        say('not settings',i,t[:160])
    return False
def cursor():
    # An empty answer is the stand's own: the page was still moving. Asked again, or a row would be stepped over.
    f=''
    for i in range(6):
        f=focused()
        if f and f!='?': break
        time.sleep(1.5)
    return f
def row(pat,n=60):
    # Down the page till the row is under the cursor.
    for i in range(n):
        f=cursor()
        if re.search(pat,f): return True
        key(20,wait=.35)
    say('no row',pat,words()[:500]); return False
def touch(pat,n=30,x0=480):
    # By the finger: the row is brought into sight by the arrow first.
    for i in range(n):
        r=dump(); x=None if r is None else find(r,pat,10)
        if x is not None and box(x)[1]<1040: tap(x); return True
        sh(f'input swipe {x0} 850 {x0} 500 600'); time.sleep(1)
    b=adb('exec-out','screencap -p',out=True); open('out/p-net-stroki.png','wb').write(b); say('no such row',pat,words()[:700]); return False
def app_page():
    for i in (5,4,6):
        begin(); time.sleep(4); to_rail(i); key(23,wait=6)
        if touch('^Общие настройки[|]',12): time.sleep(3); return True
    return False
def window():
    # Check for updates, up to three times: GitHub's API may be tired of the runner's address.
    begin(); time.sleep(8)
    if re.search('Доступна версия',words()): return True
    if not app_page(): pic('no-settings'); return False
    ok_=touch('^Проверить обновления|^Проверить наличие',40,1300); time.sleep(9); return ok_
def theme(t): store('theme_mode',t)
def vid(v):
    enter(v)
    for t in ('LIGHT','DARK','VIOLET'):
        theme(t); window(); pic(f'{t}-okno'); key(21,wait=1.5); pic(f'{t}-okno-pozzhe'); key(21,wait=1.5); pic(f'{t}-okno-versii'); key(22,22,20,wait=1.2); pic(f'{t}-okno-nizhe'); key(20,20,20,20,wait=.8); pic(f'{t}-okno-konec')
        begin(); time.sleep(8)
        if 'Доступна версия' in words(): key(4,wait=2)
        key(21,21,wait=1.5); pic(f'{t}-menu'); key(20,wait=1); pic(f'{t}-menu-2')
    theme('LIGHT'); window(); versions(); pic('LIGHT-versii'); count(); theme('DARK'); window(); versions(); pic('DARK-versii')
    store('theme_mode','LIGHT'); put('look','<string name="interface_look">LIGHT</string>'); window(); key(21,wait=1); pic('LIGHT-okno-legkiy')
def versions():
    # From either window: the one at start leads through What's new.
    if 'Доступно обновление' in words(): key(21,21,wait=1); key(23,wait=5); pic('novoe')
    for i in range(4):
        r=dump(); n=None if r is None else find(r,'^Другие версии',10)
        if n is not None: break
        time.sleep(4)
    if n is None: say('no way to the versions',words()[:400]); return False
    say('starts on',focused()[:60]); key(21,21,wait=1); say('focus',focused()[:120]); key(23,wait=7); return True
def count():
    # Every version the list shows, top to foot.
    got=[]; same=0
    for i in range(160):
        for x in re.findall(r'(?:^|/ )\|?(\d+\.\d+(?:\.\d+)?)\|',words() if i%7==0 else ''):
            if x not in got: got.append(x)
        f=focused(); m=re.search(r'\d+\.\d+(\.\d+)?',f); m and m[0] not in got and got.append(m[0]); key(20,wait=.25)
        same=same+1 if m and got and m[0]==(LAST[0] if LAST else None) else 0; LAST[:]=[m[0]] if m else []
        if same>=3: break
    say('VERSIONS',len(got),got[:3],'…',got[-3:]); return got
LAST=[]
def grant():
    # The switch of the system's own page, by hand.
    for i in range(3):
        d=dump(); n=None
        if d is not None:
            n=next((x for x in d.iter('node') if 'Switch' in x.get('class','')),None)
            if n is None: n=find(d,'^Allow from this source|^Разрешить')
        if n is None: key(20,wait=1); continue
        say('switch',label(n),n.get('checked'),box(n)); tap(n); time.sleep(2); say('allowed now',allowed(),'pid',pid(),'checked',[x.get('checked') for x in (dump() or []) .iter('node') if 'Switch' in x.get('class','')] if dump() is not None else '-'); return
def stavit(v):
    # MODE honest: the switch is off and is turned on in the settings. MODE no: the system goes on saying no (a restriction), as some TVs do.
    mode=os.environ.get('MODE','honest'); enter(v); sh('logcat -c'); pr0=version()
    if mode=='no': say('restriction',sh('pm set-user-restriction no_install_unknown_sources 1; dumpsys user | grep -i install_unknown'))
    if not window(): return
    pic(f'{v}-{mode}-okno'); key(23,wait=3); seen=[]; n_set=0
    for i in range(80):
        t=words(); f=front()
        if P not in f or 'Установить|' in t or 'Не удалось' in t: break
        time.sleep(3)
    for press in range(6):
        t=words(); f=front(); say('STEP',press,'front',f,'| allowed',allowed(),'| pid',pid(),'| version',version(),'|',t[:260]); pic(f'{v}-{mode}-{press}')
        if version()!=pr0: break
        if 'ettings' in f and 'nstaller' not in f:
            n_set+=1
            if mode=='honest' and 'allow' not in allowed().split(';')[0].split(':')[-1]: grant(); pic(f'{v}-{mode}-{press}-vkl')
            key(4,wait=6)
            if 'ettings' in front(): key(4,wait=6)
            continue
        if 'nstaller' in f:
            n=find(seen(),'^(Update|Install|Обновить|Установить)[|]',10); 
            if n is not None: tap(n); time.sleep(25); continue
            key(4,wait=5); continue
        if P not in f: sh(f'am start -n {launcher()}'); time.sleep(20); continue
        n=find(seen(),'^(Установить|Попробовать ещё раз|Обновить сейчас)[|]',10)
        if n is not None: tap(n); time.sleep(12); continue
        time.sleep(15)
        if not re.search('Установить|Попробовать',words()): window()
    say('RESULT',v,mode,'api',API,'settings opened',n_set,'version',pr0,'->',version(),'allowed',allowed()); print(said()); open(f'out/log-{v}-{mode}.txt','w',encoding='utf8').write(said()); sh('pm set-user-restriction no_install_unknown_sources 0')
def state():
    sh(f'am force-stop {P}'); time.sleep(3); c=obnova.pull(); q=lambda x:c.execute(x).fetchall()
    o={'sources':sorted(q('select name,type,url from sources')),'channels':q('select count(*) from channels')[0][0],'fav':sorted(x[0] for x in q("select c.name from favorites f join channels c on c.id=f.itemId where f.mediaType='LIVE'")),'profiles':[x[0] for x in q('select name from profiles')]}; c.close(); return o
def choose(pat):
    # As with the remote: the arrows till the button is under the cursor; the finger only if they do not get there.
    for k in (None,22,22,20,22,22,20,22,21,21,20):
        if k: key(k,wait=.8)
        f=cursor()
        if re.search(pat,f) and len(f)<60: say('by the remote',pat,k); key(23,wait=3); return True
    n=find(seen(),pat,10); say('by the finger',pat,n is not None); n is not None and tap(n); time.sleep(3); return n is not None
def by_finger(r,t):
    # After a reinstall the copy is not the app's own file: what the folder shows, and the access given on the system's page.
    f=front()
    if P not in f and 'ettings' in f:
        pic('dostup'); n=next((x for x in r.iter('node') if 'Switch' in x.get('class','')),None); n=find(r,'^Allow access|^Permissions|^Files and media|^Allow',5) if n is None else n; n is not None and tap(n); time.sleep(2); a=sh(f'appops get {P} MANAGE_EXTERNAL_STORAGE'); say('access now',a); pic('dostup-posle')
        if 'allow' in a:
            for _ in range(4):
                if P in front(): break
                key(4,wait=3)
        return True
    if 'Выдать доступ' in t and 'свободно' not in t and find(r,'SkMate-IPTV-backup',10) is None:
        ok('the empty folder says why','прячет копию' in t or 'Включите' in t,t[:300]); pic('pusto'); n=find(r,'^Выдать',10); n is not None and tap(n); time.sleep(4); return True
    return False
def back_in():
    begin(); os.system('. .github/tv/tvpref.sh'); say('label',sh(f'am force-stop {P}; c=$(stat -c %C /data/data/{P}/files); chcon -R $c /data/data/{P}/shared_prefs; ls -lZ /data/data/{P}/shared_prefs')); os.environ.get('NOGRANT') or sh(f'pm grant {P} android.permission.READ_EXTERNAL_STORAGE; pm grant {P} android.permission.WRITE_EXTERNAL_STORAGE; appops set {P} MANAGE_EXTERNAL_STORAGE allow'); begin(); done=False
    for s in range(50):
        r=dump(); t='' if r is None else texts(r); say('wizard',s,t[:260]); s%4==0 and pic(f'vozvrat-{s}')
        if os.environ.get('NOGRANT') and r is not None and by_finger(r,t): continue
        if re.search('Ваши каналы|Все каналы',t) and 'Продолжить|' not in t: done=True; break
        if 'Что восстановить' in t or 'Настройки персонализации' in t:
            # Everything is ticked at first, and the button lies under the edge: the window is scrolled to it.
            picked=globals().get('PICKED',0); globals()['PICKED']=picked+1
            if picked%3==2: n=find(r,'^Всё[|]?$|^Всё[|]',10); n is not None and tap(n)
            sh('input swipe 960 850 960 300 400'); time.sleep(2); pic(f'vybor-{picked}')
            n=find(seen(),'^Восстановить[|]?$|^Восстановить[|]',10); say('restore',n is not None)
            if n is not None and picked%2==0: tap(n); time.sleep(8)
            else: key(*[20]*14,22,wait=.4); say('restore by the keys',focused()[:120]); pic(f'vybor-knopka-{picked}'); key(23,wait=8)
            continue
        for p in ('Больше не напоминать',*(() if globals().get('PICKED') else ('SkMate-IPTV-backup',)),'^Локальный файл','^Восстановление резервной|^Восстановить из резервной|^Восстановить копию|^Резервная копия|Из резервной копии','^Download[|]|^Загрузки[|]','Внутренн|Внутренняя память|^Память','^Восстановить[|]','^Выбрать файл|^Файл на','^Обычная версия','^Принять|^Понятно|^Я понимаю','^Продолжить','^Готово','^Далее','^Начать'):
            n=None if r is None else find(r,p,20)
            if n is not None: tap(n); time.sleep(3); break
        else: key(20,wait=1); (s%3==2) and key(23,wait=3)
    return done
def save_(old):
    begin(); window(); versions()
    if not row(r'(^| )'+re.escape(old)+r'( |$)',130): pic('otkat-net'); return False
    key(23,wait=4); pic('otkat-shagi'); key(*[20]*6,wait=.6); pic('otkat-shagi-niz'); say('STEPS',words()[:1500]); key(*[19]*12,wait=.4); row('1\\.'); key(23,wait=3); pic('otkat-parol')
    if P not in front(): choose('(?i)^(allow|разрешить)$|^(Allow|ALLOW|Разрешить)[|]?$'); pic('otkat-parol-2')
    choose('^Экспортировать без шифрования'); pic('otkat-posle-parolya'); time.sleep(4)
    again=0
    for i in range(60):
        t=words(); m=sh('ls -l /sdcard/Download')
        if 'Не удалось скачать' in t and again<4:
            again+=1; say('SAVE FAILED',again,sh('logcat -d -s ReleaseArchive:W | tail -30')); sh('df -h /data | tail -1'); key(*[19]*3,wait=.5); row('^2[.]'); key(23,wait=5)
        if f'v{old}' in m and '.own' in m and 'Загрузка' not in t: break
        time.sleep(4)
    pic('otkat-gotovo'); f=cursor(); ok('the cursor is on the third step by itself','3.' in f,f[:120]); say('files',sh('ls -l /sdcard/Download')); key(23,wait=5); say('front',front()); pic('otkat-udalit')
    return True
def otkat(v):
    old=os.environ.get('OLD','2.9.20'); enter(v,'http://10.0.2.2:8000/vse.m3u'); time.sleep(60); sh(f'am force-stop {P}'); time.sleep(3); c=obnova.pull(); now=int(time.time()*1000); pr=c.execute('select id from profiles').fetchone()[0]
    for (i,) in c.execute('select id from channels order by id limit 4 offset 2').fetchall(): c.execute('insert or ignore into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(pr,'LIVE',i,now))
    c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close(); d=obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); obnova.own(d)
    was=state(); say('BEFORE',json.dumps(was,ensure_ascii=False)); window(); pic('otkat-okno'); versions(); pic('otkat-versii'); all_=count()
    if save_(old) is False: return
    n=find(seen(),'^(OK|ОК|Uninstall|Удалить)[|]',10)
    if n is not None: tap(n)
    time.sleep(12); ok('the app is removed',P not in sh(f'pm list packages {P}')); files=sh('ls /sdcard/Download'); ok('both files stay','.own' in files and old in files,files)
    # By hand a viewer opens the file with a file manager; here the same file goes in by the shell.
    apk=next((x for x in files.splitlines() if old in x),''); sh(f"cp '/sdcard/Download/{apk}' /data/local/tmp/old.apk"); 
    if os.environ.get('SELF'): say('install the same',adb('install',f'a/{v}.apk'))
    else: say('install old',sh('pm install /data/local/tmp/old.apk')); ok('the older one is in',version()==old,version())
    done=back_in()
    time.sleep(100); pic('vozvrat-itog'); now_=state(); say('AFTER',json.dumps(now_,ensure_ascii=False)); ok('came into the app',done); ok('playlists are back',was['sources']==now_['sources']); ok('favourites are back',was['fav']==now_['fav'] and bool(was['fav'])); ok('channels are back',now_['channels']==was['channels']); ok('profiles are back',was['profiles']==now_['profiles']); begin(); pic('vozvrat-app'); say('VERSION',version(),'of',len(all_))
still(True)
# The limit of GitHub's API is used up: the list and the files come by the ordinary pages.
if os.environ.get('NOAPI'): sh('echo 127.0.0.1 api.github.com >> /system/etc/hosts'); say('hosts',sh('cat /system/etc/hosts'))
for v in NAMES if KIND in globals() else []: part(lambda:globals()[KIND](v))
c=sh('logcat -d -b crash'); say('CRASH' if P in c else 'no crash',c[-1500:] if P in c else ''); say('BAD',BAD)
