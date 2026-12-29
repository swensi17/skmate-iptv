# The complaints of 26.12, one after another, on the minified apk.
import os
from feat import *
bad2=[]
def ok(name,cond,*more): say('PASS' if cond else 'FAIL',name,*more); cond or bad2.append(name)
def srv(): return open('w/srv.log').read().split('\n')
def opens(n): return [l.split(' ',1)[1] for l in srv()[max(0,n-1):] if ' open ' in l]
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
    store('live_keys','LEFT=REWIND,RIGHT=FORWARD'); full(); n=len(srv()); key(*[21]*12,wait=1); time.sleep(8); a=opens(n); say('rewound',a); snap('arch-0')
    ok('archive: the rewind opens the archive',any('utc=' in x for x in a),a)
    time.sleep(8); key(23,wait=0); r=snap('arch-ok'); t=texts(r); say('focus',focused()); ok('archive: OK shows no recent channels',bool(t) and 'Недавние' not in t,t[:200]); time.sleep(14)
    was=[x for x in opens(n) if 'utc=' in x][-1:]; n=len(srv()); key(167,wait=9); b=opens(n); snap('arch-other'); say('the other',b); n=len(srv()); key(166,wait=10); c=opens(n); snap('arch-again'); say('back',c,'was',was)
    ch=was[0].split()[0:2] if was else []; ok('archive: the place is kept',any('utc=' in x and x.split()[0:2]==ch for x in c),c)
    n=len(srv()); key(167,wait=9); key(167,wait=9); key(166,wait=9); key(166,wait=10); d=opens(n); say('two there, two back',d); ok('archive: kept over two channels',bool(d) and 'utc=' in d[-1],d[-2:])
    say('on',on()); store('live_keys','')
def lists():
    store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); f0=focused(); snap('list-0'); say('playing row',f0)
    key(*[20]*6,wait=.5); key(21,wait=2); snap('list-cats'); key(20,20,wait=1); key(23,wait=3); snap('list-other'); say('other category',focused()); key(20,20,wait=.6)
    for i in range(4):
        key(4,wait=2)
        if not names(): break
    key(23,wait=4); f1=focused(); snap('list-1'); say('again',f1); ok('list: opens on the playing channel',bool(f0) and f0.split(' / ')[0][:14]==f1.split(' / ')[0][:14],f0,'|',f1); store('live_keys','')
def names():
    r=dump(); return [] if r is None else [label(n).split('|')[0] for n in r.iter('node') if re.search(r'(Первый канал|Россия 1 HD|Матч ТВ|ТНТ4 HD|который не помещается.*) ?\d+[|]',label(n))]
PLACE={'Избранное':0,'Общие':4}
def category(name):
    key(21,wait=3); r=None
    for i in range(5):
        r=dump()
        if r is not None: break
        time.sleep(3)
    n=None if r is None else find(r,'^'+name+'[|]')
    if n is not None: tap(n); time.sleep(3); return True
    if name not in PLACE: say('no such group on the screen',name,'-' if r is None else texts(r)[:200]); key(4,wait=2); return False
    # the player's column has no names for the helper: by its place, then the name over the list
    key(*[19]*14,wait=.3); key(*[20]*PLACE[name],wait=.4); key(23,wait=4); r=snap('cat-'+str(PLACE[name])); t='' if r is None else texts(r); say('category',t[:60])
    return name in t[:40]
KEYS=[]
def held():
    # a finger holds OK as a remote does: down, a second and a half, up (keyevent --longpress lets go at once)
    if not KEYS:
        dev=None
        for l in sh('getevent -lp').splitlines():
            m=re.search(r'add device \d+: (\S+)',l); dev=m[1] if m else dev
            if re.search(r'\bKEY_ENTER\b',l) and dev not in KEYS: KEYS.append(dev)
        say('held OK goes through',KEYS)
        global WARM; WARM=True
    d=KEYS[0]
    for _ in range(2 if WARM else 1):
        push(d); r=dump() or dump()
        if r is not None and re.search('Упорядочить|избранно|Скрыть',texts(r)): break
    WARM=False
WARM=False
def push(d): sh(f'sendevent {d} 1 28 1; sendevent {d} 0 0 0; sleep 1.5; sendevent {d} 1 28 0; sendevent {d} 0 0 0'); time.sleep(3)
def carry(tag,steps=2):
    # the held-OK menu of the row in focus: the item is the second line, then the row is carried down and saved
    was=names(); say('before',was[:8]); held(); r=snap(tag+'-menu'); key(20,wait=1); f=focused(); say('second line',f); ok(tag+': the item is right under the favourites',f.startswith('Переместить'),f)
    if not f.startswith('Переместить'): key(4,wait=2); return None
    key(23,wait=3); snap(tag+'-open'); key(*[20]*steps,wait=1); snap(tag+'-down'); key(22,wait=1); key(23,wait=5); snap(tag+'-saved'); now=names(); say('after',now[:8]); ok(tag+': the list is in the new order',now!=was and len(now)>0,now[:6]); f=focused(); say('focus',f); ok(tag+': the cursor is on the moved channel',bool(was) and was[0] in f,f); return now
def moves():
    store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); held(); a=texts(snap('move-all-menu')); say('from',a[:200]); key(4,wait=2); names() or key(23,wait=4)
    if not category('Общие'): ok('move: the category is there',False); return
    now=carry('move'); key(4,wait=2); say('app',on())
    start(); key(23,wait=6); key(23,wait=6); key(23,wait=4); category('Общие') and ok('move: the order is there after a restart',names()[:4]==(now or [None])[:4],names()[:6])
    # three favourites, then their own order
    for i in range(3): held(); key(23,wait=2); key(20,wait=1)
    if not category('Избранное'): ok('move: the favourites are there',False); return
    snap('fav-list'); now=carry('fav',1); key(4,wait=2)
    start(); key(23,wait=6); key(23,wait=6); key(23,wait=4); category('Избранное') and ok('fav: the order is there after a restart',names()[:3]==(now or [None])[:3],names()[:4]); store('live_keys','')
ITEMS=['Добавить в избранное','Удалить из избранного','Убрать из избранного','Переместить','Переместить в категорию','Архив','Записать','Запланировать запись','Записи','Внешний плеер','Переименовать','Логотип','Скрыть канал','Убрать из истории']
def menu(tag):
    held(); r=dump() or dump() or dump(); snap(tag); out=[] if r is None else [x.strip('| ') for x in texts(r).split(' / ')][2:]; out=[x for x in out if x and not re.match(r'\d',x)]; say(tag,out); key(4,wait=2); return out
def menus():
    start(); a=menu('menu-home'); store('live_keys','OK=CHANNEL_LIST,LEFT=CHANNEL_LIST,RIGHT=HISTORY'); full()
    key(23,wait=4); b=menu('menu-list'); key(4,wait=2); key(21,wait=4); c=menu('menu-left'); key(4,wait=2)
    ok('menus: the list by OK and by the left arrow are one menu',len(b)>4 and b==c,b,c)
    x=[i for i in a if 'Переместить' not in i]; y=[i for i in b if 'Переместить' not in i]; m=min(len(x),len(y),7); ok('menus: the channels screen has the same items in the same order',m>4 and x[:m]==y[:m],a,b)
    key(167,wait=8); key(167,wait=8); key(22,wait=4); d=menu('menu-recent'); ok('menus: the recently watched have the menu',len(d)>4,d); snap('recent-list'); key(4,wait=2); store('live_keys','')
def films():
    start()
    if not goto('Фильмы'): ok('films: the section is in the menu',False); snap('films-menu'); return
    time.sleep(3); r=snap('films-folders'); t=texts(r); ok('films: groups are folders with a count','Фильмы 1' in t and '16 фильмов' in t,t[:300]); say('focus',focused())
    if find(dump(),'^Фильмы 1[|]') is None: return
    for i in range(12):
        if 'Фильмы 2' in focused(): break
        key(22,wait=.8)
    say('focus',focused()); key(23,wait=6); r=snap('films-titles'); f=focused(); say('focus',f); ok('films: inside are the films, the cursor on one',re.search('Фильм|кино',f) is not None and 'фильмов' not in f,f)
    key(20,22,wait=1); snap('films-moved'); key(4,wait=4); snap('films-back'); f=focused(); ok('films: Back leads to the same folder','Фильмы 2' in f,f); key(4,wait=4); snap('films-out'); say('app',on(),focused())
RAIL=[21]
def away(pos):
    # down the side menu without a new start: the menu is as long as the playlist makes it, so the settings are counted from its foot
    key(*RAIL*4,wait=1.2)
    if pos<0: key(*[20]*14,wait=.3); key(*[19]*(-1-pos),wait=.6)
    else: key(*[19]*14,wait=.3); key(*[20]*pos,wait=.6)
    key(23,wait=6)
def goto(name):
    # the closed menu is icons without names: the place first, then the name of what has opened
    places={'Фильмы':(2,1,3),'Сериалы':(1,2,3,4)}.get(name,(-2,-2,-3))
    for n in places:
        start(); r=dump(); 
        if r is not None and find(r,'^Кто смотрит'): key(23,wait=8)
        card=None if r is None else find(r,'Больше не напоминать')
        if card is not None: tap(card)
        away(n); r=dump() or dump() or dump(); t='' if r is None else texts(r)
        if re.search('(^|[/|] ?)('+name+')([|]|$| )',t if name==SET else t[:400]): return True
        say('  place',n,'is',t[:160],'...',t[-260:])
    snap('goto-lost'); return False
SET='Настройки|Einstellungen|الإعدادات'
SKIP='Поиск|брос|Удал|Очист|Выйти|рофил|бновить|Проверить|ерси|Экспорт|опия|копи|Синхрон|иагност|чёт|Помощь|О прил|ограмм|Язык'
def title(f): return f.split(' / ')[0].strip()
SHEET=lambda: (goto(SET),key(*[19]*15,wait=.3))
def pages(tag,walk):
    # every group of the settings, every row of it; walk: open the row and come back to it
    from collections import OrderedDict
    start()
    if not goto(SET): ok(tag+': the settings open',False); return
    if walk:
        key(*[19]*15,wait=.3); f=focused(); r=snap(tag+'-list'); ok(tag+': search is the first line','Поиск' in f,f); key(23,wait=4); snap(tag+'-search'); say('search',focused()); key(4,wait=2)
        if 'Поиск' not in focused(): key(4,wait=3)
        ok(tag+': Back from search lands on it','Поиск' in focused(),focused())
    groups=[]; key(*[19]*15,wait=.3)
    for i in range(25):
        t=title(focused())
        if groups and t==groups[-1]: break
        groups.append(t); key(20,wait=.5)
    say(tag,'GROUPS',groups); lost=[]; bare=[]
    for g,name in enumerate(groups):
        if re.search(SKIP,name): continue
        start(); goto(SET); key(*[19]*15,wait=.3); key(*[20]*g,wait=.4)
        if title(focused())!=name: say('not on',name,focused()); continue
        key(23,wait=3); r=snap(f'{tag}-{g:02d}'); say(tag,'PAGE',name,'::',texts(r)[:160]); last=None
        for i in range(45):
            f=focused(); t=title(f)
            if f==last: break
            last=f; ' / ' in f or bare.append((name,f)); say('  row',f[:200])
            if i and i%6==0: snap(f'{tag}-{g:02d}-{i:02d}')
            if walk and t and not re.search(SKIP,t):
                key(23,wait=2); b=focused()
                if title(b)!=t:
                    key(4,wait=2); c=focused()
                    if title(c)!=t: lost.append((name,t,'->',title(b),'->',title(c))); say('  LOST',t,'|',b[:80],'|',c[:80]); start(); goto(SET); key(*[19]*15,wait=.3); key(*[20]*g,wait=.4); key(23,wait=3); key(*[20]*i,wait=.4); last=focused()
            key(20,wait=.7)
    say(tag,'rows of one line:',bare); walk and ok(tag+': Back leads to the same row',not lost,lost)
def sets():
    pages('set-ru',True)
def setde(): lang('de'); zoom(140); pages('set-de',False)
def setar(): lang('ar'); zoom(112); RAIL[0]=22; pages('set-ar',False)
def setshots(): pages('set-ru',False)
def ends(tag):
    # the two times at the ends of the line: their sum is the whole length, the left one runs on
    r=snap(tag); t=[label(n) for n in r.iter('node')] if r is not None else []; L=[x.strip('|') for x in t if re.fullmatch(r'\|?\d+:\d\d(:\d\d)?\|?',x)]; R=[x.strip('|') for x in t if re.search('\u2212\\d+:\\d\\d',x)]
    say(tag,'left',L,'right',R); ok(tag+': gone by on the left, to go on the right',bool(R) and any(x.count(':')>=1 for x in L),L,R)
def film(tag):
    if not goto('Фильмы'): return
    for i in range(4):
        key(23,wait=5); r=snap(f'{tag}-{i}'); t='' if r is None else texts(r)
        if '\u2212' in t: break
    key(23,wait=2); ends(tag)
def line():
    full(); key(23,wait=2); ends('line-live'); store('live_keys','LEFT=REWIND,RIGHT=FORWARD'); full(); key(*[21]*4,wait=1); time.sleep(9); key(23,wait=0); ends('line-archive'); store('live_keys',''); film('line-film')
    store('font_size_percent',140); full(); time.sleep(5); key(23,wait=1); ends('line-font140'); store('font_size_percent',100)
    lang('ar'); full(); key(23,wait=2); ends('line-ar'); lang('ru')
def pictures():
    # every visible SurfaceView of the window in front, by its size
    o=[]
    for m in re.finditer(r'SurfaceView\{\S+ (\S+) \S+ (-?\d+),(-?\d+)-(-?\d+),(-?\d+)',sh('dumpsys activity top')):
        w,h=int(m[4])-int(m[2]),int(m[5])-int(m[3])
        if m[1][0]=='V' and w>8: o.append((w,h))
    return o
def pinned(): return 'pinned' in sh('dumpsys activity activities | grep -iE "windowingMode=pinned|mode=pinned|type=.*pinned"')
def to_mini(tag):
    press('^(Плеер|Настройки плеера)([|]|$)',15); time.sleep(1); ok(tag+': the row is there',press('^Мини-плеер',15)); return texts(snap(tag))
def row(tag):
    r=snap(tag); t=texts(r); say('row',t[t.find('Мини-плеер')-5:][:200]); return t
def minis():
    start(); goto(SET); to_mini('m-dialog'); say('focus',focused()); ok('mini: Off is there',press('^Выкл',10)); t=texts(snap('m-off')); say('focus',focused()); ok('mini: it says what Off means','Выключен: видео' in t,t[-300:]); key(4,wait=2); row('m-row')
    start(); goto(SET); t=to_mini('m-again'); ok('mini: still off after a restart','Выключен: видео' in t,t[-300:]); say('focus',focused())
    full(); say('full',pictures()); key(4,wait=5); snap('m-back'); say('channels',pictures()); goto('Фильмы'); snap('m-films'); p=pictures(); ok('mini: nothing in the films section',not p,p)
    store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=5); snap('m-key'); p=pictures(); ok('mini: the key does not dock it',all(w>1800 for w,_ in p),p)
    for job in ('SETTINGS','SEARCH','GUIDE'):
        store('live_keys','OK='+job); full(); key(23,wait=6); snap('m-'+job.lower()); p=pictures(); say(job,p); ok('mini: no picture in the corner in '+job,all(w>1800 for w,_ in p) if job=='GUIDE' else not p,p)
        if job=='SETTINGS': key(4,wait=8); snap('m-settings-back'); p=pictures(); ok('mini: Back opens the channel again',any(w>1800 for w,_ in p),p)
    # on again, and switched off while the picture is in its corner, by keys alone
    store('mini_player_style','FLOATING'); store('live_keys','OK=SETTINGS'); full(); key(23,wait=6); p=pictures(); say('docked',p); to_mini('m-docked'); say('focus',focused())
    for i in range(3):
        key(22,23,wait=2); t=texts(snap(f'm-dock-off-{i}')); f=focused(); p=pictures(); ok(f'mini: off by the keys {i}','Выключен: видео' in t and not p and 'Выкл' in f,f,p)
        key(21,23,wait=2); t=texts(snap(f'm-dock-on-{i}')); f=focused(); ok(f'mini: on by the keys {i}','Выключен: видео' not in t and 'окно' in f,f)
    store('live_keys','')
def corner():
    put('home_button','<boolean name="corner" value="true" />'); full(); time.sleep(8); key(4,wait=5); names() or key(4,wait=5); snap('c-list'); key(3,wait=4); p=pinned(); snap('c-home-list'); ok('home: the channel list does not go to the corner',not p); 
    full(); key(3,wait=4); p=pinned(); snap('c-home-full'); ok('home: a channel on full screen does, as asked',p); put('home_button','<boolean name="corner" value="false" />'); full(); key(3,wait=4); ok('home: switched off, it does not',not pinned())
def search():
    store('live_keys',''); full(); time.sleep(6); key(23,wait=0); r=snap('panel'); n=None if r is None else find(r,'^Поиск'); ok('search: the button is there',n is not None)
    if n is None:
        key(23,wait=0); r=snap('panel-again'); n=None if r is None else find(r,'^Поиск')
    if n is not None:
        tap(n); time.sleep(3); snap('search-open'); say('focus',focused()); sh('input text 5'); time.sleep(4); snap('search-typed'); say('focus',focused()); key(20,wait=2); say('down',focused()); key(23,wait=6); snap('search-ok')
    store('live_keys','')
def ex(): sh('for e in /dev/input/event*; do sendevent $e 1 174 1; sendevent $e 0 0 0; sendevent $e 1 174 0; sendevent $e 0 0 0; done'); time.sleep(3)
def exits():
    say(sh('getevent -lp 2>/dev/null | grep -c KEY_EXIT'),'devices know Exit')
    start(); goto(SET); a=texts(snap('exit-settings')); key(22,wait=1); key(23,wait=3); b=texts(snap('exit-deeper')); ex(); c=texts(snap('exit-1')); say('app',on()); ex(); d=texts(snap('exit-2')); say('app',on()); ok('exit: closes what is on top',c!=b); ok('exit: the app is still open',on())
    full(); key(23,wait=3); snap('exit-player'); ex(); snap('exit-player-1'); ex(); snap('exit-player-2'); say('app',on())
def rail(tag): start(); key(*[21]*4,wait=1.2); t=texts(snap(tag+'-menu')); say('MENU',tag,t[:400]); return t
def marks():
    r=dump() or dump(); q=[re.findall(r'\d+',n.get('bounds','')) for n in r.iter('node') if n.get('focusable')=='true']; m=sum(1 for b in q if len(b)==4 and int(b[2])<=130 and int(b[3])>150); say('marks',m); return m
def has(t,w): return re.search(r'(^|[|/ ])'+w+r'([|/ ]|$)',t) is not None
def fresh(url,kind=0,tag=''):
    sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); start()
    if not kind:
        for i in range(3):
            r=subprocess.run(['python3','.github/tv/drive.py',url],capture_output=True,text=True); say('walk',r.returncode,r.stdout[-200:])
            if r.returncode==0 or i==2: break
            # the walker typed into the wrong field: once more from a clean start
            sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); start()
        time.sleep(8); still(True); return
    for t in range(3):
        r=subprocess.run(['python3','.github/tv/drive.py',url,'stop'],capture_output=True,text=True); say('form',r.returncode,r.stdout[-200:]); still(True); snap(tag+'-form')
        for i in range(12):
            d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
            if n is not None: break
            key(20,wait=1)
        if n is not None: break
        # the walker took another door: once more from a clean start
        if t<2: sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); start()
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
    fresh(U+'mix.m3u'); t=rail('mix'); both=marks(); ok('menu: no sport where there is none',not has(t,'Спорт'))
    r=count(); ok('auto: films, a series and channels are told apart',(r['channels'],r['movies'],r['series'])==(13,9,1),r)
    store('live_keys','OK=AUDIO'); start(); key(23,wait=6); key(23,wait=6); time.sleep(4); key(23,wait=4); a=snap('two'); say('two tracks:',texts(a)[:300]); ok('sound: two tracks are two different rows','5.1 · Dolby Digital' in texts(a) and ' 2' in texts(a))
    key(20,wait=1); say('focus',focused()); key(23,wait=4); key(23,wait=4); snap('two-second'); key(4,wait=2); key(167,wait=8); key(166,wait=10); key(23,wait=4); snap('two-again'); say('again, focus is on the chosen one:',focused()); store('live_keys','')
    fresh(U+'only.m3u'); t=rail('only'); few=marks(); ok('menu: films and series are two more marks',both==few+2,both,few); ok('menu: channels alone, no empty section',not any(has(t,w) for w in ('Фильмы','Сериалы','Спорт')),t[:300])
    fresh(U+'only.m3u',2,'films'); r=count(); ok('choice: films are films',(r['channels'],r['movies'])==(0,12),r); t=rail('films'); marks()
    # the same playlist, said to be channels after all
    start(); goto(SET); form('back'); d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
    for i in range(10):
        if n is not None: break
        key(20,wait=1); d=dump(); n=None if d is None else find(d,'^Что в плейлисте',20)
    if n is not None:
        for i in range(3): tap(n)
        snap('back-chosen'); press('^Сохранить'); time.sleep(20); r=count(); ok('choice: changed later, everything moved',(r['channels'],r['movies'])==(12,0),r)
    else: ok('choice: the row is in the edit form',False)
def tracks():
    # two sounds of one language: what each of them is stands under its name; asked again after a return
    fresh('http://10.0.2.2:8000/mix.m3u'); store('live_keys','OK=AUDIO'); start(); key(23,wait=6); time.sleep(4)
    for tag in ('tracks','tracks-again'):
        
        for i in range(3):
            key(23,wait=4); r=dump(); t='' if r is None else texts(r)
            if 'Dolby' in t: break
        snap(tag); ok(tag+': both say what they are',t.count('Dolby Digital')==2,t[:300]); key(4,wait=2); key(167,wait=8); key(166,wait=10)
    store('live_keys','')
def archline():
    # the archive's line covers hours: the programme's two times stand together under it, in the live line at its ends
    def times(tag):
        r=snap(tag); o=[]
        for n in ([] if r is None else r.iter('node')):
            x=label(n).strip('|')
            if re.fullmatch('\u2212?\\d+:\\d\\d(:\\d\\d)?',x): o.append((x,box(n)))
        say(tag,o); return o
    full(); key(23,wait=1); a=times('al-live'); a=a or (key(23,wait=1),times('al-live2'))[1]; left=[b for x,b in a if '\u2212' in x]; ok('live: to go stands at the right end',bool(left) and left[0][0]>1500,a)
    store('live_keys','LEFT=REWIND,RIGHT=FORWARD'); full(); key(*[21]*8,wait=1); time.sleep(14); key(23,wait=1); b=times('al-archive')
    for i in range(4):
        if b: break
        key(4,wait=2) if i%2 else key(23,wait=1.5); b=times(f'al-archive{i+2}')
    left=[c for x,c in b if '\u2212' in x]; ok('archive: both times are together on the left',bool(left) and left[0][2]<600,b); store('live_keys','')
if __name__=='__main__':
    still(True); sh('wm size 1920x1080; wm density 285'); zoom(112); want=sys.argv[1].split(',') if len(sys.argv)>1 else ['archive','lists','moves','menus','minis','corner','films','search','exits','sorts']
    for f in want: say('=====',f); part(globals()[f])
    c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',bad2 or 'none')
    sys.exit(1 if bad2 else 0)
