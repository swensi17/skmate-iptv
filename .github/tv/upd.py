# The update inside the app, from a published version to the new one: a cut, a stop half way, no room, a refusal, a spoilt file.
import json,os,sqlite3,subprocess,sys,time,glob,cv2,numpy as np
from drive import *
OLD,FROM,TO=sys.argv[1:4]; OUT='out'; LOG=open(OUT+'/upd.txt','w',encoding='utf8'); D=f'/data/data/{P}'; bad=[]
OWN='tv-android6' if subprocess.run(['adb','shell','getprop ro.build.version.sdk'],capture_output=True,text=True).stdout.strip()=='23' else 'x86_64'
def say(*a): print(*a,flush=True); print(*a,file=LOG,flush=True)
def ok(name,cond,*more): say('PASS' if cond else 'FAIL',name,*more); cond or bad.append(name)
def mode(**k): k.setdefault('version',TO); json.dump(k,open('up/mode.json.t','w')); os.replace('up/mode.json.t','up/mode.json')
def shot(n):
    i=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
    if i is not None: cv2.imwrite(f'{OUT}/{n}.jpg',cv2.resize(i,(960,540)),[1,80])
def ver(): return sh(f'dumpsys package {P} | grep versionName').split('=')[-1].strip()
def served(): return [l for l in open('up/hub.log').read().split('\n') if ' file ' in l and 'SkMate' in l]
def press(pat,secs=40):
    t=time.time()
    while time.time()-t<secs:
        r=dump(); n=None if r is None else find(r,pat)
        if n is not None: say('  press',label(n)[:60]); tap(n); return True
        time.sleep(1)
    say('  not there:',pat); return False
def see(pat,secs=60):
    t=time.time()
    while time.time()-t<secs:
        r=dump(); n=None if r is None else find(r,pat)
        if n is not None: return label(n)[:150]
        time.sleep(1)
def start(): sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1')
def stop(): sh(f'am force-stop {P}'); time.sleep(2)
def data():
    # every table's row count, and the settings kept as they are
    stop(); os.makedirs('d',exist_ok=True); [os.remove(f) for f in glob.glob('d/*')]; r={}
    for f in sh(f'ls {D}/databases').split():
        if '-journal' not in f: open('d/'+f,'wb').write(adb('exec-out',f'cat {D}/databases/{f}',out=True))
    for f in glob.glob('d/*.db')+[x for x in glob.glob('d/*') if '.' not in x and '-' not in x]:
        try:
            c=sqlite3.connect(f)
            for (t,) in c.execute("select name from sqlite_master where type='table' and sql not like '%VIRTUAL%'").fetchall():
                if not re.search('fts|room_master|android_meta|sqlite_|epg_prog',t): r[t]=c.execute(f'select count(*) from "{t}"').fetchone()[0]
        except sqlite3.Error as e: r[f]=str(e); print('  not read',f,e,os.path.getsize(f),sh(f'ls -l {D}/databases'),flush=True)
    s=adb('exec-out',f'cat {D}/files/datastore/owntv_settings.preferences_pb',out=True); print('  files',sh(f'ls -l {D}/files/datastore'),flush=True); return r,s
def same(a,b):
    # a slow emulator hands a file over half written: read once more before it counts
    if not any(isinstance(n,int) for n in b[0].values()): time.sleep(5); b=data()
    lost={t:(n,b[0].get(t)) for t,n in a[0].items() if isinstance(n,int) and n>0 and (b[0].get(t) or 0)<n and 'work' not in t.lower() and 'sync' not in t.lower()}
    return not lost and b'ui_zoom_percent' in b[1] and b'live_keys' in b[1],lost
def fresh():
    stop(); 
    if ver()!=FROM: adb('uninstall',P); adb('install',OLD); __import__('subprocess').run(['bash','.github/tv/tvpref.sh'])
    u=sh(f'stat -c %u {D}'); sh(f'rm -rf {D}/*; tar -xf /data/local/tmp/base.tar -C /data/data; chown -R {u}:{u} {D}; restorecon -RF {D}; rm -f /data/local/tmp/fill {D}/files/update-answer.json')
    sh(f'appops set {P} REQUEST_INSTALL_PACKAGES allow'); sh('am force-stop com.google.android.packageinstaller; am force-stop com.android.packageinstaller')
def accept():
    # the system's own window, then the new version
    got=press('^(install|update)[|]',90); shot(f'{case}-system'); 
    for _ in range(60):
        if ver()==TO: break
        time.sleep(2)
    return got and ver()==TO
def after():
    ok(case+': the new version is in',ver()==TO,ver())
    if ver()==TO:
        say('  on top',sh('dumpsys activity activities | grep -m1 ResumedActivity')); opened=press('^(open|открыть)[|]',25); time.sleep(14); shot(case+'-opened'); say('  after Open:',opened,see('^(Ваши каналы|Все каналы)',20))
    d=data(); s,lost=same(BASE,d); ok(case+': data and settings are there',s,lost)
    adb('logcat','-c'); start(); time.sleep(16); shot(case+'-new'); say('  on top',sh('dumpsys activity activities | grep -m1 ResumedActivity')); ok(case+': it opens on the channels',see('^(Ваши каналы|Все каналы)',20) is not None)
    ok(case+': no crash',P not in sh('logcat -d -b crash'))
def works(name): ok(f'{case}: {name}, the old version is still here',ver()==FROM,ver())
def card(): start(); r=press('^Обновить сейчас',60); return r
def c_plain(): mode(); ok('plain: offered',card()); shot('plain-card'); ok('plain: downloaded',press('^Установить',90)); accept(); say('  asked for',served()[-1]); ok('plain: its own file',f'v{TO}-{OWN}.apk' in served()[-1]); after()
def c_none():
    # a release without a file for Android 6
    asks(); mode(no6=True); start(); r=see('^Обновить сейчас|^Не удалось',45); shot('none'); ok('none: nothing is offered and nothing is said',r is None and 'ask' in open('up/hub.log').read(),r); works('no file'); stop(); asks(); mode(no6=True,api=403); start(); r=see('^Обновить сейчас|^Не удалось',45); ok('none: nor by the pages',r is None and 'refused 403' in open('up/hub.log').read(),r)
def c_cut():
    mode(cut=.4); card(); t=see('Не удалось скачать|интернет',90); shot('cut-failed'); ok('cut: says so',t is not None,t); works('after the cut'); n=len(served())
    mode(); ok('cut: try again',press('^Попробовать ещё раз')); time.sleep(3); accept() or (press('^Установить',60) and accept()); s=served()[n:]; ok('cut: goes on, not anew',any(' from 0 ' not in x for x in s),s); after()
def c_stop():
    mode(slow=3_000_000); card(); time.sleep(7); shot('stop-loading'); stop(); works('closed half way'); n=len(served()); mode(); start()
    ok('stop: goes on by itself',press('^Установить',90)); s=served()[n:]; ok('stop: from where it was',any(' from 0 ' not in x for x in s),s); accept(); after()
def c_room():
    free=int(sh('df -k /data | tail -1').split()[3]); mode(); size=os.path.getsize(f'up/{TO}.apk')//1024; sh(f'fallocate -l {(free-int(size*1.4))*1024} /data/local/tmp/fill'); say('  free KB',sh('df -k /data | tail -1').split()[3],'file KB',size)
    card(); t=see('Недостаточно|места',60); shot('room'); say('  shown',t,'free KB',sh('df -k /data | tail -1').split()[3]); ok('room: says how much is needed',t is not None,t); works('no room'); sh('rm -f /data/local/tmp/fill'); time.sleep(2)
    ok('room: try again',press('^Попробовать ещё раз')); time.sleep(3); accept() or (press('^Установить',60) and accept()); after()
def fill(size,much=1.4):
    free=int(sh('df -k /data | tail -1').split()[3]); sh(f'fallocate -l {(free-int(size*much))*1024} /data/local/tmp/fill'); say('  free KB',sh('df -k /data | tail -1').split()[3],'file KB',size)
def squeeze(u):
    # what the box keeps for itself is found by writing as the app does: room is given back until 8 MB fit, then the last step is taken again
    for i in range(60):
        o=sh(f'su {u} dd if=/dev/zero of={D}/cache/try bs=1048576 count=9 2>&1 | tail -1; rm -f {D}/cache/try'); fits='No space' not in o and '9437184' in o
        size=int(sh('stat -c %s /data/local/tmp/fill'))
        if fits: break
        sh(f'truncate -s {size-10485760} /data/local/tmp/fill')
    say('  the app could write after',i,'steps:',o); sh(f'fallocate -l {size+10485760} /data/local/tmp/fill'); say('  now',sh(f'su {u} dd if=/dev/zero of={D}/cache/try bs=1048576 count=9 2>&1 | tail -1; rm -f {D}/cache/try'))
def why(n):
    say('  pid',sh(f'pidof {P}') or 'none','| on top',sh('dumpsys activity activities | grep -m1 ResumedActivity')); say('  crash:',sh('logcat -d -b crash')[-1500:] or 'none')
    open(f'{OUT}/{n}-full.log','w',encoding='utf8').write(adb('logcat','-d','-b','main,system,crash,events',out=True).decode('utf8','ignore')[-900000:])
def c_open():
    # nothing but opening the app while the memory is nearly full
    mode(version=FROM); size=os.path.getsize(f'up/{TO}.apk')//1024; adb('logcat','-c'); fill(size); start(); time.sleep(20); shot('open'); why('open'); ok('open: the app is on screen',P in sh('dumpsys activity activities | grep -m1 ResumedActivity'))
    say('  start says',sh(f'am start -W -n {P}/tv.own.owntv.MainActivity')); time.sleep(10); shot('open2'); why('open2'); sh('rm -f /data/local/tmp/fill')
    # the room is back: the same screen opens the app
    time.sleep(3); press('^Попробовать ещё раз',15); time.sleep(16); shot('open-room'); ok('open: the channels are there once there is room',see('^(Ваши каналы|Все каналы)',40) is not None); ok('open: no crash',P not in sh('logcat -d -b crash'))
def c_cache():
    # as full, but 40 MB of it are the app's own pictures: it makes room and opens
    u=sh(f'stat -c %u {D}'); sh(f'mkdir -p {D}/cache/image_cache; dd if=/dev/zero of={D}/cache/image_cache/old.0 bs=1048576 count=40; chown -R {u}:{u} {D}/cache; restorecon -RF {D}/cache')
    adb('logcat','-c'); fill(os.path.getsize(f'up/{TO}.apk')//1024); squeeze(u); say('  a write of 2 MB:',sh('dd if=/dev/zero of=/data/local/tmp/try bs=1048576 count=2 2>&1 | tail -1; rm -f /data/local/tmp/try')); start(); time.sleep(22); shot('cache'); why('cache')
    ok('cache: the channels are there',see('^(Ваши каналы|Все каналы)',40) is not None); ok('cache: no crash',P not in sh('logcat -d -b crash')); say('  pictures left',sh(f'ls {D}/cache/image_cache')); sh('rm -f /data/local/tmp/fill')
def c_late():
    # the card is on screen already, then the room is gone
    mode(); size=os.path.getsize(f'up/{TO}.apk')//1024; start(); see('^Обновить сейчас',60); adb('logcat','-c'); fill(size); press('^Обновить сейчас'); t=see('Недостаточно|места',60); shot('late'); say('  shown',t); why('late')
    ok('late: says how much is needed',t is not None,t); works('no room'); sh('rm -f /data/local/tmp/fill'); time.sleep(2); shot('late-freed')
    ok('late: try again',press('^Попробовать ещё раз')); time.sleep(3); accept() or (press('^Установить',60) and accept()); after()
def c_refuse():
    mode(); card(); press('^Установить',90); ok('refuse: cancelled',press('^cancel[|]',60)); time.sleep(3); shot('refuse-back'); works('refused'); n=len(served())
    r=press('^Установить',20)
    if not r: stop(); start(); r=press('^Установить',60)
    ok('refuse: offered again',r); ok('refuse: no second download',len(served())==n); accept(); after()
def c_ban():
    mode(); sh(f'appops set {P} REQUEST_INSTALL_PACKAGES deny'); card(); press('^Установить',90); time.sleep(4); shot('ban-settings'); say('  on top',sh('dumpsys activity activities | grep -m1 ResumedActivity')); works('not allowed to install')
    sh(f'appops set {P} REQUEST_INSTALL_PACKAGES allow'); key(4,wait=4); shot('ban-back'); got=accept(); 
    if not got: stop(); start(); press('^Установить',60); accept()
    ok('ban: went on by itself',got); after()
def c_spoilt():
    mode(bad=True); card(); r=press('^Установить',60); 
    if r: press('^(install|update)[|]',60); time.sleep(8)
    shot('spoilt'); say('  shown:',see('^(Обновление скачалось|App not installed|There was a problem)',10)); works('a spoilt file'); press('^(done|ok|close)[|]',8); n=len(served()); mode()
    for go in range(3):
        r=dump(); again=r is not None and find(r,'^Попробовать ещё раз')
        if again is not None: tap(again); time.sleep(3)
        elif press('^Установить',45) is False: stop(); start(); continue
        if accept(): break
        press('^(done|ok|close)[|]',8); stop(); start()
    ok('spoilt: a good file replaces it',ver()==TO,'downloads',len(served())-n); 
    if ver()==TO: after()
def c_killed():
    # what a process killed between the two steps of saving leaves: the finished copy, no file
    F=f'{D}/files/datastore/owntv_settings.preferences_pb'; sh(f'mv {F} {F}.tmp'); adb('logcat','-c'); start(); time.sleep(14); shot('killed-old'); say('  the old version shows',see('Условия|^(Ваши каналы|Все каналы)',20)); stop(); say('  left',sh(f'ls -l {D}/files/datastore'))
    fresh(); sh(f'mv {F} {F}.tmp'); say(adb('install','-r',f'up/{TO}.apk')); start(); time.sleep(14); shot('killed-new'); say('  the new version shows',see('Условия|^(Ваши каналы|Все каналы)',20)); after()
def c_empty(): mode(cut=.000001); card(); see('Не удалось|пуст',60); shot('empty'); works('nothing came'); mode(); press('^Попробовать ещё раз'); time.sleep(3); accept() or (press('^Установить',60) and accept()); after()
def asks():
    # the answer kept from the starts before is let go: this start asks, as the first one three hours later does
    sh(f'rm -f {D}/files/update-answer.json')
def refused(code,bad=False):
    # GitHub's API refuses this address: the version, the file and its sum come from the ordinary pages
    asks(); mode(api=code); n=len(open('up/hub.log').read()); ok(f'{case}: offered though the API says {code}',card()); shot(case+'-card'); log=open('up/hub.log').read()[n:]; ok(f'{case}: the API was asked and refused, the pages answered',f'refused {code}' in log and 'page latest' in log and 'page sums' in log,log[-300:])
    ok(case+': downloaded',press('^Установить',90)); accept(); ok(case+': its own file',f'v{TO}-{OWN}.apk' in served()[-1]); after()
def c_api403(): refused(403)
def c_api429(): refused(429)
def c_apibad():
    asks(); mode(api=403,bad=True); card(); r=press('^Установить',45); shot('apibad'); ok('a file that does not match its published sum is not offered',not r); works('a spoilt file by the pages')
def c_busy():
    # neither the API nor the pages answer: what the viewer reads after asking by hand
    asks(); mode(api=403,pages=429); from dec26 import goto,focused,SET; goto(SET); key(*[19]*15,wait=.3)
    def down(want):
        for i in range(45):
            f=focused()
            if re.search(want,f): say('  row',f[:80]); return f
            key(20,wait=.3)
        shot('busy-lost'); say('  no row',want); return ''
    if down('^Общие настройки'):
        key(23,wait=4); key(*[19]*6,wait=.2); f=down('^(Обновления|Проверить обновления)')
        if f.startswith('Обновления'): key(23,wait=4); key(*[19]*6,wait=.2); f=down('^Проверить обновления')
        key(23,wait=4)
    t=see('занят|не удалась|HTTP|Не удалось',30); shot('busy'); say('  shown',t); log=open('up/hub.log').read(); ok('busy: both were asked','refused 403' in log and 'pages refused' in log,log[-300:]); ok('busy: says it plainly, no number',t is not None and 'занят' in t and not re.search(r'\d{3}',t),t)
    works('refused'); mode(); r=press('^Попробовать ещё раз|^Повторить',15); ok('busy: offered once the server answers',r and see('^Обновить|^Установить|^Скачать',40) is not None); shot('busy-again')
still(True); sh('settings put secure install_non_market_apps 1; settings put global hide_error_dialogs 1; pm disable-user --user 0 com.google.android.apps.photos'); adb('install',OLD); __import__('subprocess').run(['bash','.github/tv/tvpref.sh']); sh(f'cmd package compile -m speed-profile -f {P}'); start(); time.sleep(20)
w=subprocess.run(['python3','.github/tv/drive.py','http://10.0.2.2:8000/rich.m3u'],capture_output=True,text=True); say('walk',w.returncode,w.stdout[-200:]); still(True); time.sleep(40)
from feat import store
store('ui_zoom_percent',95); store('live_keys','OK=CHANNEL_LIST'); store('font_size_percent',100); stop(); sh(f'rm -rf {D}/files/updates; tar -cf /data/local/tmp/base.tar -C /data/data {P}'); BASE=data(); say('from',ver(),'tables',{k:v for k,v in BASE[0].items() if v})
for name in (sys.argv[4].split(',') if len(sys.argv)>4 else ['plain','cut','stop','room','refuse','ban','spoilt']):
    case=name; say('==',name)
    try: fresh(); globals()['c_'+name]()
    except Exception as e: ok(name+': the check itself',False,repr(e))
    open(f'{OUT}/{name}.log','w',encoding='utf8').write('\n'.join(l for l in adb('logcat','-d',out=True).decode('utf8','ignore').split('\n') if re.search('UpdateManager|PackageInstaller|AndroidRuntime|OwnTV',l)))
say('RESULT',FROM,'->',TO,'failed:',bad or 'none')
