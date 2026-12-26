# The complaints of 26.12, one after another, on the minified apk.
import os
from feat import *
bad2=[]
def ok(name,cond,*more): say('PASS' if cond else 'FAIL',name,*more); cond or bad2.append(name)
def srv(): return open('w/srv.log').read().split('\n')
def opens(n): return [l.split(' ',1)[1] for l in srv()[n:] if ' open ' in l]
def focused():
    r=dump()
    if r is None: return '?'
    f=[n for n in r.iter('node') if n.get('focused')=='true']
    return ' / '.join(' '.join(label(x).strip('|') for x in n.iter('node') if label(x)!='|')[:120] for n in f)
def see(pat,secs=30):
    t=time.time()
    while time.time()-t<secs:
        r=dump(); n=None if r is None else find(r,pat)
        if n is not None: return label(n)[:150]
        time.sleep(1)
def press(pat,secs=30):
    t=time.time()
    while time.time()-t<secs:
        r=dump(); n=None if r is None else find(r,pat)
        if n is not None: tap(n); return True
        time.sleep(1)
    say('  not there:',pat); return False
def archive():
    store('live_keys','LEFT=REWIND,RIGHT=FORWARD'); full(); n=len(srv()); key(*[21]*4,wait=1.5); time.sleep(8); a=opens(n); say('rewound',a); snap('arch-0')
    ok('archive: the rewind opens the archive',any('utc=' in x for x in a),a)
    key(4,wait=2) if False else None
    time.sleep(8); key(23,wait=3); r=snap('arch-ok'); t=texts(r); say('focus',focused()); ok('archive: OK shows no recent channels','Недавние' not in t); key(4,wait=2)
    was=[x for x in opens(n) if 'utc=' in x][-1:]; n=len(srv()); key(167,wait=9); b=opens(n); snap('arch-other'); say('the other',b); n=len(srv()); key(166,wait=10); c=opens(n); snap('arch-again'); say('back',c,'was',was)
    ch=was[0].split()[0:2] if was else []; ok('archive: the place is kept',any('utc=' in x and x.split()[0:2]==ch for x in c),c)
    n=len(srv()); key(167,wait=9); key(167,wait=9); key(166,wait=9); key(166,wait=10); d=opens(n); say('two there, two back',d); ok('archive: kept over two channels',bool(d) and 'utc=' in d[-1],d[-2:])
    say('on',on()); store('live_keys','')
def lists():
    store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); f0=focused(); snap('list-0'); say('playing row',f0)
    key(*[20]*6,wait=.5); key(21,wait=2); snap('list-cats'); key(20,20,wait=1); key(23,wait=3); snap('list-other'); say('other category',focused()); key(20,20,wait=.6); key(4,wait=2); key(4,wait=2)
    if not see('^Недавние|.',1): pass
    key(23,wait=4); f1=focused(); snap('list-1'); say('again',f1); ok('list: opens on the playing channel',bool(f0) and f0.split(' / ')[0][:14]==f1.split(' / ')[0][:14],f0,'|',f1); store('live_keys','')
def names():
    r=dump(); return [] if r is None else [label(n).split('|')[0] for n in r.iter('node') if re.search(r'(Первый канал|Россия 1 HD|Матч ТВ|ТНТ4 HD|который не помещается.*) ?\\d+[|]',label(n))]
def moves():
    store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); snap('move-all'); sh('input keyevent --longpress 23'); time.sleep(3); key(*[20]*22,wait=.3); a=texts(snap('move-all-menu')); say('from',a[:80]); key(4,wait=2)
    key(21,wait=3); snap('move-cats'); n=find(dump(),'^Общие[|]'); 
    if n is None: ok('move: the category is there',False); return
    tap(n); time.sleep(3); snap('move-list'); was=names(); say('before',was[:8]); sh('input keyevent --longpress 23'); time.sleep(3)
    n=None
    for i in range(24):
        d=dump(); n=None if d is None else find(d,'^Переместить[|]',20)
        if n is not None: break
        key(20,wait=.4)
    snap('move-menu'); ok('move: the item is in the menu over the player',n is not None)
    if n is None: return
    tap(n); time.sleep(2); snap('move-open'); key(20,20,wait=1); snap('move-down'); key(22,wait=1); say('focus',focused()); key(23,wait=5); snap('move-saved'); now=names(); say('after',now[:8]); ok('move: the list over the picture is in the new order',now!=was and sorted(now)==sorted(was),now[:6]); say('focus',focused()); key(4,wait=2); say('app',on()); store('live_keys','')
def search():
    store('live_keys','OK=INFO'); full(); key(23,wait=3); snap('panel'); r=dump(); n=None if r is None else find(r,'^Поиск'); ok('search: the button is there',n is not None)
    if n is None:
        key(*[20]*3,wait=1); key(*[22]*12,wait=.5); snap('panel-right'); r=dump(); n=find(r,'^Поиск')
    if n is not None:
        tap(n); time.sleep(3); snap('search-open'); say('focus',focused()); sh('input text 5'); time.sleep(4); snap('search-typed'); say('focus',focused()); key(20,wait=2); say('down',focused()); key(23,wait=6); snap('search-ok')
    store('live_keys','')
def ex(): sh('for e in /dev/input/event*; do sendevent $e 1 174 1; sendevent $e 0 0 0; sendevent $e 1 174 0; sendevent $e 0 0 0; done'); time.sleep(3)
def exits():
    say(sh('getevent -lp 2>/dev/null | grep -c KEY_EXIT'),'devices know Exit')
    start(); to_rail(6); key(23,wait=4); a=texts(snap('exit-settings')); key(22,wait=1); key(23,wait=3); b=texts(snap('exit-deeper')); ex(); c=texts(snap('exit-1')); say('app',on()); ex(); d=texts(snap('exit-2')); say('app',on()); ok('exit: closes what is on top',c!=b); ok('exit: the app is still open',on())
    full(); key(23,wait=3); snap('exit-player'); ex(); snap('exit-player-1'); ex(); snap('exit-player-2'); say('app',on())
def rail(tag): start(); to_rail(0); key(21,wait=1); t=texts(snap(tag+'-menu')); say('MENU',tag,t[:400]); return t
def has(t,w): return re.search(r'(^|[|/ ])'+w+r'([|/ ]|$)',t) is not None
def fresh(url,kind=0,tag=''):
    sh(f'pm clear {P}'); start()
    if not kind: r=subprocess.run(['python3','.github/tv/drive.py',url],capture_output=True,text=True); say('walk',r.returncode,r.stdout[-200:]); time.sleep(8); still(True); return
    r=subprocess.run(['python3','.github/tv/drive.py',url,'stop'],capture_output=True,text=True); say('form',r.returncode,r.stdout[-200:]); still(True); snap(tag+'-form')
    for i in range(12):
        d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
        if n is not None: break
        key(20,wait=1)
    if n is None: say('no row'); ok('choice: the row is there',False); return
    ok('choice: the row is there',True)
    for i in range(kind): tap(n); key(23,wait=1) if i==0 and 'Эфир' not in texts(dump()) and False else None
    snap(tag+'-chosen'); press('^Начать импорт'); see('Всё готово|^Продолжить',90); press('^Продолжить[|]',20); time.sleep(12)
def count():
    import sqlite3; stop='am force-stop '+P; sh(stop); time.sleep(2); os.makedirs('d',exist_ok=True)
    for f in ('owntv.db','owntv.db-wal','owntv.db-shm'):
        b=adb('exec-out',f'cat /data/data/{P}/databases/{f}',out=True); open('d/'+f,'wb').write(b)
    c=sqlite3.connect('d/owntv.db'); r={t:c.execute(f'select count(*) from {t}').fetchone()[0] for t in ('channels','movies','series','episodes')}; r['flags']=c.execute('select syncLive,syncMovies,syncSeries from sources').fetchall(); c.close(); say('DB',r); return r
def sorts():
    U='http://10.0.2.2:8000/'
    fresh(U+'mix.m3u'); t=rail('mix'); ok('menu: films and series are there',has(t,'Фильмы') and has(t,'Сериалы')); ok('menu: no sport where there is none',not has(t,'Спорт'))
    r=count(); ok('auto: films, a series and channels are told apart',(r['channels'],r['movies'],r['series'])==(13,9,1),r)
    store('live_keys','OK=AUDIO'); full(); time.sleep(4); key(23,wait=4); a=snap('two'); say('two tracks:',texts(a)[:300]); ok('sound: two tracks are two different rows','5.1 · Dolby Digital' in texts(a) and ' 2' in texts(a))
    key(20,wait=1); say('focus',focused()); key(23,wait=4); key(23,wait=4); snap('two-second'); key(4,wait=2); key(167,wait=8); key(166,wait=10); key(23,wait=4); snap('two-again'); say('again, focus is on the chosen one:',focused()); store('live_keys','')
    fresh(U+'only.m3u'); t=rail('only'); ok('menu: channels alone, no empty section',not any(has(t,w) for w in ('Фильмы','Сериалы','Спорт')),t[:300])
    fresh(U+'only.m3u',2,'films'); r=count(); ok('choice: films are films',(r['channels'],r['movies'])==(0,12),r); t=rail('films'); ok('menu: films are there',has(t,'Фильмы'))
    # the same playlist, said to be channels after all
    start(); to_rail(6); key(23,wait=4); form('back'); d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
    for i in range(10):
        if n is not None: break
        key(20,wait=1); d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
    if n is not None:
        for i in range(3): tap(n)
        snap('back-chosen'); press('^Сохранить'); time.sleep(20); r=count(); ok('choice: changed later, everything moved',(r['channels'],r['movies'])==(12,0),r)
    else: ok('choice: the row is in the edit form',False)
if __name__=='__main__':
    still(True); sh('wm size 1920x1080; wm density 285'); zoom(112); want=sys.argv[1].split(',') if len(sys.argv)>1 else ['archive','lists','moves','search','exits','sorts']
    for f in want: say('=====',f); part(globals()[f])
    c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',bad2 or 'none')
    sys.exit(1 if bad2 else 0)
