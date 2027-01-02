# The way back to an older version for the owner of a phone: what the phone's pages offer, the way through the look for a TV, the older version from nothing. python3 telkopiya.py phone <apk>
import sys,json
sys.argv[1]='phone'
from slab import *
sys.argv[1]='none'
import otkat as ot
OLD=os.environ.get('OLD','2.9.20'); ok=ot.ok
def settings_():
    begin(); time.sleep(8); p=spot('^Настройки',10,4); p and touch(p); time.sleep(3)
def whole():
    # Every word of the page, top to foot.
    got=[]; last=''
    for i in range(16):
        t=names_(); got+=[x for x in re.split(r' / |\|',t) if x.strip() and x not in got]
        if t==last: break
        last=t; sh('input swipe 540 1700 540 800 500'); time.sleep(1)
    return got
def kind(what):
    # The row in the phone's settings that gives the look for a TV.
    for i in range(14):
        d=dump(); n=None if d is None else find(d,'^Тип устройства',10)
        if n is not None and box(n)[3]<2100: break
        sh('input swipe 540 1700 540 1100 500'); time.sleep(1)
    if n is None: return False
    tap(n); time.sleep(2); snap('kind'); n=find(ot.seen(),'^'+what+'([|]|$)',10); n is not None and tap(n); time.sleep(8); return n is not None
def tv_size(): sh('wm size 1920x1080; wm density 285'); time.sleep(6)
def go():
    sh('wm size 1080x2400; wm density 420'); begin(); time.sleep(10); sh(f'am force-stop {P}'); time.sleep(3); c=ot.obnova.pull(); now=int(time.time()*1000); pr=c.execute('select id from profiles').fetchone()[0]
    for (i,) in c.execute('select id from channels order by id limit 4 offset 2').fetchall(): c.execute('insert or ignore into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(pr,'LIVE',i,now))
    c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close(); d=ot.obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); ot.obnova.own(d); was=ot.state(); say('BEFORE',json.dumps(was,ensure_ascii=False))
    settings_(); snap('settings'); w=whole(); say('PHONE SETTINGS',w); say('INFO the phone has the list of versions:',any('Другие версии' in x for x in w),'| a page of copies:',any('езервн' in x for x in w))
    p=spot('^Проверить обновления',10,3); p and touch(p); time.sleep(12); ot.pic('tel-okno'); say('INFO the phone\'s window leads to the versions:','Другие версии' in names_()); key(4,wait=2)
    settings_(); ok('the look for a TV is chosen by the finger',kind('Телевизор')); ot.pic('vid-tv-stoya'); say('mode',sh(f'cat /data/data/{P}/shared_prefs/device_mode.xml')[-120:])
    sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow'); tv_size(); still(True); ok('the copy and the older version are saved',ot.save_(OLD) is True and '.own' in sh('ls /sdcard/Download'),sh('ls -l /sdcard/Download'))
    key(4,wait=2); adb('uninstall',P); apk=next((x for x in sh('ls /sdcard/Download').splitlines() if OLD in x),''); sh(f"cp '/sdcard/Download/{apk}' /data/local/tmp/old.apk"); say('install old',sh('pm install -g /data/local/tmp/old.apk')); ok('the older one is in',ot.version()==OLD,ot.version()); sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow')
    # The older one as a phone's owner meets it: nothing chosen, no mode written.
    sh('wm size 1080x2400; wm density 420'); time.sleep(5); ot.begin(); time.sleep(12); ot.pic('staraya-1'); press('Принять',4); ot.pic('staraya-2'); t=names_(); say('INFO the older one asks for the copy by itself:',bool(re.search('копи|осстанов',t)),t[:400])
    p=spot('^Настройки',10,3); p and touch(p); time.sleep(8); ot.pic('staraya-nastroiki')
    if 'Тип устройства' not in names_(): p=spot('^Настройки',10,2); p and touch(p); time.sleep(3)
    ok('the older one: the look for a TV is chosen by the finger',kind('Телевизор')); ot.pic('staraya-tv'); tv_size(); found=False
    for i in (5,4,6):
        ot.begin(); time.sleep(5); ot.to_rail(i); key(23,wait=6)
        if ot.touch('^Резервные копии[|]',12): found=True; break
    time.sleep(4); ot.pic('staraya-kopii'); ok('the older one: the page of copies',found); ot.touch('Восстановить из файла',6); time.sleep(4); done=False
    for s in range(30):
        r=dump(); t='' if r is None else texts(r); say('back',s,t[:260]); s%3==0 and ot.pic(f'nazad-{s}')
        if re.search('Восстановлен[оаы]? ',t): done=True; break
        if 'Что восстановить' in t: sh('input swipe 960 850 960 300 400'); time.sleep(1); r=dump()
        for p in ('SkMate-IPTV-backup','^Выбрать файл','^Download[|]|^Загрузки[|]','Внутренняя память|^Память','^Восстановить[|]','^Понятно|^Я понимаю','^Продолжить'):
            n=None if r is None else find(r,p,20)
            if n is not None: tap(n); time.sleep(5); break
        else: time.sleep(4)
    time.sleep(90); ot.pic('nazad-itog'); now_=ot.state(); say('AFTER',json.dumps(now_,ensure_ascii=False)); say('said so',done)
    for a,k in (('playlists','sources'),('channels','channels'),('favourites','fav')): ok(a+' are back',was[k]==now_[k] and bool(was[k]),now_[k] if k!='fav' else len(now_[k]))
    crash('copy')
still(False); setup(NAMES[0]); part(go); say('FAILED',ot.BAD); sys.exit(1 if ot.BAD else 0)
