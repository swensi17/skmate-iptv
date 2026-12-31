import os
# The complaints about 2.9.21, each on the minified apk; "old" runs the same on the published one.
import json,sqlite3,cv2,numpy as np
from dec26 import *
import dec26
D=f'/data/data/{P}'; OLD=len(sys.argv)>2; U='http://10.0.2.2:8000/'; NAMES=r'(Первый канал|Россия 1 HD|Матч ТВ|ТНТ4 HD) \d+'
def raw(k,v):
    k=k.encode(); e=b'\x0a'+var(len(k))+k+b'\x12'+var(len(v))+v; e=b'\x0a'+var(len(e))+e; f=f'{D}/files/datastore/owntv_settings.preferences_pb'
    sh(f'am force-stop {P}'); time.sleep(1); o=sh(f'stat -c %u:%g {D}'); b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
def flag(k,on): raw(k,bytes([8,1 if on else 0]))
def long(k,v): raw(k,b'\x20'+var(v if v>=0 else v+(1<<64)))
def onlist(): r=dump(); return r is not None and find(r,'^(Ваши каналы|Все каналы)[|]') is not None
def panel(): r=dump(); return 0 if r is None else sum(1 for n in r.iter('node') if re.match(NAMES,label(n)))
def last(): o=[l for l in srv() if ' open ' in l]; return int(o[-1].split(' ')[2]) if o else -1
def name(i): return ['Первый канал','Россия 1 HD','Матч ТВ','ТНТ4 HD'][i%4]+f' {i+1}'
stuck=0
def still_dump():
    global stuck
    # a picture that is still loading keeps the helper from reading the screen
    for i in range(1 if stuck>2 else 4):
        r=dump()
        if r is not None: stuck=0; return r
        time.sleep(3)
    stuck+=1
def rows(): r=still_dump(); return [] if r is None else [label(n).split('|')[0] for n in r.iter('node') if label(n)!='|']
def presses(tag):
    start(); key(20,20,wait=2.5); time.sleep(3); key(23,wait=6); a=onlist(); snap(tag+'-1'); key(23,wait=6); b=onlist(); snap(tag+'-2'); say(tag,'list after the first OK',a,'after the second',b); return a,b
def to(*path):
    for want in path:
        found=False
        for i in range(90):
            t=title(focused())
            if re.search(want,t): found=True; break
            key(20,wait=.3)
        say('row',want,found,t[:80])
        if want!=path[-1]: key(23,wait=4); key(*[19]*6,wait=.2)
    return found
def okwin():
    fresh(U+'pl.m3u'); usual=presses('ok-usual'); ok('OK, nothing chosen: the window first, as in 2.9.21',usual==(True,False),usual)
    flag('live_preview',False); ok('OK without the window: full screen at once, as in 2.9.21',presses('ok-nowindow')[0] is False); flag('live_preview',True)
    flag('player_panel_dwell',True); ok('OK with auto-switch: full screen at once, as in 2.9.21',presses('ok-dwell')[0] is False)
    store('live_keys','OK=CHANNEL_LIST')
    def inpanel(tag):
        full(); a=panel()
        if a<5: key(23,wait=4); a=panel()
        key(20,20,wait=.5); m=len(srv()); key(23,wait=5); b=panel(); o=opens(m); snap(tag+'-1'); key(23,wait=4); c=panel(); snap(tag+'-2'); say(tag,'rows',a,b,c,o); return a>4,b>4,c>4,bool(o)
    x=inpanel('panel-usual'); ok('player list: OK puts it away',x[0] and not x[1],x); store('live_keys','')
    flag('player_panel_dwell',False); ok('auto-switch off, the window on: window, then full screen',presses('ok-again')==(True,False))
    if OLD: return
    # found: under its row, on the mini player's page and by the search
    goto(SET); key(*[19]*15,wait=.3); a=to('^Вид экрана','^Предпросмотр эфира'); t=texts(snap('ok-row')); ok('the row says what the first and the second OK do',a and 'Первый OK: в окне справа' in t,t[-400:])
    goto(SET); key(*[19]*15,wait=.3); a=to('^Настройки плеера','^Мини-плеер'); key(23,wait=4); t=texts(snap('ok-mini')); ok('the mini player page says where the window beside the list is','Вид экрана › Каналы в списке' in t and 'Предпросмотр эфира' in t,t[-500:])
    goto(SET); press('^Поиск',10); key(23,wait=2); sh("input text 'mini'"); time.sleep(3); key(66,wait=3); t=texts(snap('ok-search')); ok('found by "mini": the window, the auto-switch and the mini player',all(w in t for w in ('Предпросмотр эфира','Автопереключение канала в списке','Вид экрана › Каналы в списке')),t[:600])
def back():
    fresh(U+'pl.m3u')
    def here(tag,n):
        for i in range(5):
            f=focused()
            if name(n) in f: break
            time.sleep(3)
        snap(tag); ok(f'{tag}: the list stands on the channel that plays',name(n) in f,name(n),'|',f[:120])
    def leave():
        for i in range(3):
            key(4,wait=3)
            if onlist(): return
    full(); key(*[166]*37,wait=.35); time.sleep(6); n=last(); say('zapped to',name(n)); leave(); here('back-zapped',n)
    # the settings and back, another section and back, the choice of the viewer and back
    away(-2); say('away',texts(still_dump())[:120])
    for i in range(4):
        if onlist() and re.search(NAMES,focused()): break
        key(4,wait=3)
    here('back-settings',n)
    away(1); say('away',texts(still_dump())[:120]); snap('away-section'); away(0); here('back-section',n)
    away(-1); say('away',texts(still_dump())[:80]); key(23,wait=10); snap('back-profile'); ok('back-profile: the list opens',onlist())
    start(); here('back-restart',n)
    # out in the same moment as the switch
    key(23,wait=5); key(23,wait=5) if onlist() else None; sh('input keyevent 166 166 166 166 166'); time.sleep(.2); leave(); time.sleep(4); here('back-quick',last())
    # a far channel by its number
    key(23,wait=5); key(23,wait=5) if onlist() else None; key(11,12,7,wait=.3); time.sleep(9); n=last(); say('by number',name(n)); leave(); here('back-number',n)
    # from the player's own list
    store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); key(*[20]*14,wait=.3); key(23,wait=7); n=last(); leave(); here('back-panel',n); store('live_keys','')
def pull():
    sh(f'am force-stop {P}'); time.sleep(2); os.makedirs('d',exist_ok=True)
    for f in ('owntv.db','owntv.db-wal','owntv.db-shm'): open('d/'+f,'wb').write(adb('exec-out',f'cat {D}/databases/{f} 2>/dev/null',out=True))
    return sqlite3.connect('d/owntv.db')
def add(*more):
    # further playlists, as the form writes them; the app reads them itself at the next start
    c=pull(); cols=[x[1] for x in c.execute('pragma table_info(sources)')]; one=dict(zip(cols,c.execute('select * from sources').fetchone())); me=c.execute('select profileId from profile_source').fetchone()[0]; first=one['id']
    c.execute('update sources set name=?',('Плейлист А',)); ids=[first]
    for nm,url,live,mov in more:
        n=dict(one,id=max(ids)+1,name=nm,url=url,syncLive=live,syncMovies=mov,syncSeries=live,lastSyncAt=None,epgUrl=None); ids.append(n['id'])
        c.execute(f'insert into sources ({",".join(n)}) values ({",".join("?"*len(n))})',list(n.values())); c.execute('insert into profile_source values (?,?)',(me,n['id']))
    c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.close(); f=f'{D}/databases/owntv.db'; o=sh(f'stat -c %u:%g {D}'); adb('push','d/owntv.db',f); sh(f'rm -f {f}-wal {f}-shm; chown {o} {f}; restorecon {f}')
    store('playlist_auto_refresh',json.dumps({str(i):'STARTUP' for i in ids})); start(); time.sleep(40); return ids
def seen(steps=34):
    got=set(); key(*[19]*40,wait=.05)
    for i in range(steps//6+1):
        got|={x for x in rows() if re.match(r'(А|Б|В)-',x)}; key(*[20]*6,wait=.15)
    return got
def only(got,letters): return bool(got) and {x[0] for x in got}==set(letters)
def same():
    g=['Новости','Спорт','Кино']; e=lambda l,b,k,p='live',x='ts': '\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="{g[i%k]}",{l}-канал {i}\n{U}{p}/{b+i}.{x}' for i in range(12)])+'\n'
    open('w/a.m3u','w',encoding='utf8').write(e('А',0,2)); open('w/b.m3u','w',encoding='utf8').write(e('Б',100,2)); open('w/v.m3u','w',encoding='utf8').write(e('В',200,3))
    fresh(U+'a.m3u'); ids=add(('Плейлист Б',U+'b.m3u',1,1),('Плейлист В',U+'v.m3u',0,1)); c=pull(); r=c.execute('select sourceId,count(*) from channels group by 1').fetchall(); m=c.execute('select sourceId,count(*) from movies group by 1').fetchall(); c.close(); say('DB',r,m)
    ok('films of the third playlist are films, not channels',dict(r)=={ids[0]:12,ids[1]:12} and dict(m)=={ids[2]:12},r,m)
    for v,who in ((ids[0],'А'),(ids[1],'Б'),(-1,'АБ')):
        long('default_source_id',v); start(); snap('same-'+who); a=seen(); ok(f'{who}: the list has its own channels only',only(a,who),len(a),sorted(a)[:4]); 
        if category('Новости'): b=seen(18); snap('same-news-'+who); ok(f'{who}: a group of the same name too',only(b,who) and len(b)==6*len(who),len(b),sorted(b)[:12])
        else: say('no group on the screen')
        full(); m=len(srv()); key(*[166]*15,wait=1.2); time.sleep(4); o={int(l.split(' ')[1]) for l in opens(m)}; base={'А':range(12),'Б':range(100,112),'АБ':[*range(12),*range(100,112)]}[who]; ok(f'{who}: channel keys stay within it',bool(o) and o<=set(base),sorted(o))
    # another playlist chosen in the settings while a group of the same name is open, there and back
    long('default_source_id',ids[0]); start(); category('Новости'); a=seen(18); ok('open group: of А',only(a,'А') and len(a)==6,sorted(a)[:12])
    for want,who in (('Плейлист Б','Б'),('Все плейлисты','АБ'),('Плейлист А','А'),('Плейлист Б','Б')):
        away(-2); key(*[19]*15,wait=.3); to('^Плейлисты и EPG','^Плейлисты','^Показывать каналы'); key(23,wait=3); r=still_dump(); q=[x for x in r.iter('node') if re.match('^'+want,label(x))]; snap('same-pick')
        if not q: ok('the choice is there: '+want,False,texts(r)[:300]); break
        tap(q[-1]); time.sleep(2)
        for i in range(6):
            if onlist(): break
            key(4,wait=2.5)
        time.sleep(4); snap('same-open-'+who); a=seen(18); ok(f'switched to {want} with a group open: that group of its own',only(a,who) and len(a)==6*len(who),len(a),sorted(a)[:12])
    # the guide over the same group of all the playlists
    flag('guide_show_empty',True); long('default_source_id',-1); start(); category('Новости'); a=seen(18); ok('АБ: the group in the list',only(a,'АБ') and len(a)==12,len(a))
    if press('^Вид телегида',10): time.sleep(6); snap('same-guide'); a=seen(18); ok('АБ: the same group in the guide',only(a,'АБ') and len({x for x in a if x[0]=='А'})==6,len(a),sorted(a))
    else: ok('the guide opens',False)
def films():
    for k,nm in ((2,'films'),(3,'series')):
        fresh(U+'only.m3u',k,nm); r=count(); good=lambda r: r['channels']==0 and (r['movies']==12 if k==2 else r['series']>0); ok(nm+': none of it is a channel',good(r),r)
        store('playlist_auto_refresh','{"1":"STARTUP"}'); start(); time.sleep(30); q=count(); ok(nm+': the same after a refresh',good(q),q)
        c=sqlite3.connect('d/owntv.db'); say('last refresh',c.execute('select lastSyncAt from sources').fetchall()); c.close()
        start(); time.sleep(3); key(*[21]*4,wait=1.2); t=texts(snap(nm+'-again')); q=count(); ok(nm+': and after one more start',good(q),q); say('screen',t[:300])
        ok(nm+': its section opens',goto('Фильмы' if k==2 else 'Сериалы')); snap(nm+'-section')
def hold(code,secs): sh(f'for e in /dev/input/event*; do sendevent $e 1 {code} 1; sendevent $e 0 0 0; done; sleep {secs}; for e in /dev/input/event*; do sendevent $e 1 {code} 0; sendevent $e 0 0 0; done')
def bands(img,x0,x1,y0,y1):
    # where the rows' texts are, from top to foot
    g=cv2.cvtColor(img[y0:y1,x0:x1],cv2.COLOR_BGR2GRAY).astype(int); ink=(abs(g-np.median(g,axis=1,keepdims=True))>45).sum(1)>5; y=np.flatnonzero(ink)
    return y
def sets():
    fresh(U+'only.m3u')
    def run(tag):
        r=dump() or dump(); f=[box(n) for n in r.iter('node') if n.get('focused')=='true']; b=f[-1] if f else [600,200,1800,300]; x0,x1=b[0]+12,min(b[2]-12,1900); h=max(40,b[3]-b[1]); still_=picture(); y=bands(still_,x0,x1,130,1050); g0=int(np.diff(y).max()) if len(y)>1 else 0
        p=subprocess.Popen(['adb','shell','screenrecord --size 1280x720 --bit-rate 12000000 --time-limit 26 /sdcard/s.mp4']); time.sleep(2)
        hold(108,5); hold(103,5)
        for i in range(3): sh('input keyevent '+' '.join(['20']*30)); sh('input keyevent '+' '.join(['19']*30))
        p.wait(); time.sleep(1); adb('pull','/sdcard/s.mp4','s.mp4'); c=cv2.VideoCapture('s.mp4'); n=0; worst=(0,None); few=0; k=720/1080
        while True:
            good,i=c.read()
            if not good: break
            n+=1; i=cv2.resize(i,(1920,1080)); y=bands(i,x0,x1,130,1050); gap=int(np.diff(y).max()) if len(y)>1 else 920
            if len(y)>1: gap=max(gap,int(y[0])) # a hole at the top counts, the foot of the last page does not
            if gap>worst[0]: worst=(gap,i.copy())
            few+=gap>max(g0*1.5,2.6*h)
        if worst[1] is not None: cv2.imwrite(f'{OUT}/{tag}-worst.jpg',cv2.resize(worst[1],(960,540)))
        snap(tag); say(tag,'frames',n,'row',h,'gap at rest',g0,'worst',worst[0],'frames with a hole',few); ok(tag+': no row goes missing while it runs',n>60 and few==0,few,'of',n)
    goto(SET); key(*[19]*15,wait=.3); run('sets-main')
    for want in ('Плеер|Настройки плеера|Видеоплеер',):
        for i in range(40):
            if re.search(want,title(focused())): break
            key(20,wait=.3)
        key(23,wait=4); run('sets-player')
def write(c):
    c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.close(); f=f'{D}/databases/owntv.db'; o=sh(f'stat -c %u:%g {D}'); adb('push','d/owntv.db',f); sh(f'rm -f {f}-wal {f}-shm; chown {o} {f}; restorecon {f}')
def letters(t): return {x for x in 'АБ' if re.search(rf'(^|[^А-Яа-я]){x}-(канал|фильм|сериал)',t)}
def off():
    # two playlists watched, the second one last and more: what is seen of it while it is off, after it is on again and after it is removed
    def e(l,b,n): return '\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Г",{l}-канал {i}\n{U}live/{b+i}.ts' for i in range(n)]+[f'#EXTINF:-1 group-title="Кино",{l}-фильм {i}\n{U}movie/{b+i}.mp4' for i in range(3)]+[f'#EXTINF:-1 group-title="Сер",{l}-сериал S01E{i:02d}\n{U}video/{l}{b+i}.mkv' for i in range(1,4)])+'\n'
    open('w/a.m3u','w',encoding='utf8').write(e('А',0,12)); open('w/b.m3u','w',encoding='utf8').write(e('Б',100,40)); fresh(U+'a.m3u'); a,b=add(('Плейлист Б',U+'b.m3u',1,1))
    c=pull(); me=c.execute('select profileId from profile_source').fetchone()[0]; now=int(time.time()*1000); cols=[x[1] for x in c.execute('pragma table_info(watch_history)')]; pc=[x[1:3]+(x[3],x[4]) for x in c.execute('pragma table_info(playback_progress)')]; say('history has',cols,'progress has',[x[0] for x in pc])
    of=lambda s: [('LIVE',i) for i, in c.execute('select id from channels where sourceId=? order by id',(s,))]+[('MOVIE',i) for i, in c.execute('select id from movies where sourceId=?',(s,))]+[('SERIES',i) for i, in c.execute('select id from series where sourceId=?',(s,))]+[('EPISODE',i) for i, in c.execute('select e.id from episodes e join series s on s.id=e.seriesId where s.sourceId=?',(s,))]
    c.execute('delete from watch_history'); c.execute('delete from playback_progress'); n={}
    for s,ago in ((a,7200000),(b,600000)):
        r=of(s); n[s]=len(r)
        for k,(t,i) in enumerate(r):
            c.execute('insert into watch_history (profileId,mediaType,itemId,watchedAt) values (?,?,?,?)',(me,t,i,now-ago+k*1000))
            if t in ('MOVIE','EPISODE'):
                v=dict(profileId=me,mediaType=t,itemId=i,positionMs=120000,durationMs=900000,updatedAt=now-ago+k*1000); v={k_:x for k_,x in v.items() if k_ in [y[0] for y in pc]}; v.update({y[0]:0 for y in pc if y[2] and y[3] is None and y[0] not in v and y[0]!='id'})
                c.execute(f'insert into playback_progress ({",".join(v)}) values ({",".join("?"*len(v))})',list(v.values()))
    write(c); say('watched',n); store('live_keys','OK=HISTORY'); store(f'startup_mode_{me}','LAST_CHANNEL')
    def look(tag):
        got={}; m=len(srv()); start(); time.sleep(8); o=[int(l.split(' ')[1]) for l in opens(m)]; got['start']={'Б' if x>=100 else 'А' for x in o[:1]}
        key(23,wait=4); t=texts(snap(f'off-{tag}-player')); got['player']=letters(t); key(4,wait=2); key(4,wait=3)
        store(f'startup_mode_{me}','HOME'); start(); key(*[21]*4,wait=1.2); got['menu']=letters(texts(snap(f'off-{tag}-menu')))
        start(); got['history']=letters(' '.join(seen(12))) if category('Недавно просмотренные') else {'?'}; snap(f'off-{tag}-history')
        for p in range(5): start(); away(p); t=texts(snap(f'off-{tag}-place{p}')); got[f'place{p}']=letters(t) if not re.search('Все каналы',t) else set()
        store(f'startup_mode_{me}','LAST_CHANNEL'); say('SEEN',tag,{k:''.join(sorted(v)) for k,v in got.items()}); return got
    def row(): goto(SET); key(*[19]*15,wait=.3); to('^Плейлисты и EPG','^Плейлисты','^Плейлист Б'); key(23,wait=3); return texts(snap('off-row'))
    def switch(word):
        t=row()
        if not press('^'+word+'[|]',8): key(22,wait=1); snap('off-row2'); press('^'+word+'[|]',8)
        time.sleep(3); snap('off-switched'); time.sleep(8)
    home=lambda tag: say('TV home',tag,sh('content query --uri content://android.media.tv/preview_program --projection title 2>&1 | head -30')[:600],sh('content query --uri content://android.media.tv/watch_next_program --projection title 2>&1 | head -12')[:400])
    x=look('on'); home('on'); ok('off: before, the second playlist is seen',x['start']=={'Б'} and 'Б' in x['player'] and 'Б' in x['history'],x)
    switch('Отключить, не удаляя'); y=look('off'); home('off'); ok('off: nothing of it anywhere',not any('Б' in v for v in y.values()),{k:v for k,v in y.items() if 'Б' in v}); ok('off: the other playlist is still remembered',y['start']=={'А'} and y['player']=={'А'} and y['history']=={'А'},y)
    c=pull(); q=c.execute('select count(*) from watch_history').fetchone()[0]; c.close(); ok('off: nothing is erased',q>=sum(n.values()),q,n)
    switch('Включить'); z=look('again'); ok('off: on again, all of it is back',z['player']==x['player'] and 'Б' in z['history'],z)
    t=row()
    if not press('^Удалить[|]',8): key(22,wait=1); press('^Удалить[|]',8)
    time.sleep(3); snap('off-delete'); r=still_dump(); q=[k for k in r.iter('node') if re.match('^Удалить[|]',label(k))]
    if q: tap(q[-1])
    time.sleep(12); snap('off-deleted'); c=pull(); s=c.execute('select count(*) from sources').fetchone()[0]; h=c.execute('select count(*) from watch_history').fetchone()[0]; g=c.execute('select count(*) from playback_progress').fetchone()[0]
    lost=c.execute("select count(*) from watch_history where mediaType='LIVE' and itemId not in (select id from channels)").fetchone()[0]; c.close(); ok('removed: its history went with it, the other stayed',s==1 and lost==0 and n[a]<=h<=n[a]+2 and g==6,'playlists',s,'history',h,'of',n[a],'progress',g,'rows of nothing',lost)
def pickms(): match(True)
def match(short=False):
    # thousands of guide channels, the wanted ones under a far letter or in the other alphabet
    names=['Первый HD','RU: Россия 1 FHD','Рен ТВ +2','Звезда HD','Rossiya 24','Рыбалка Плюс']; open('w/m.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="Г",{x}\n{U}live/{i}.ts\n' for i,x in enumerate(names)))
    fresh(U+'m.m3u'); time.sleep(5); c=pull(); src=c.execute('select id from sources').fetchone()[0]; c.execute('delete from epg_channels'); c.execute('delete from epg_programmes'); now=int(time.time()*1000)
    al='АБВГДЕЖЗИКЛМНОПРСТУФХЦЧШЭЮЯ'; big=[f'{l}{al[(k*7)%27].lower()}{al[(k*11+3)%27].lower()}{al[(k//27)%27].lower()}ория {k}' for l in al for k in range(180)]; want=['Rossiya 1','Rossiya K','REN TV','REN TV +2','Телеканал «Звезда»','Россия 24','Ретро ТВ']; full_=[w for w in want]
    for i,w in enumerate(big+want):
        c.execute('insert into epg_channels (sourceId,epgChannelId,displayName) values (?,?,?)',(src,f'g{i}',w)); c.execute('insert into epg_programmes (sourceId,epgChannelId,startMs,stopMs,title) values (?,?,?,?,?)',(src,f'g{i}',now-3600000,now+7200000,'Передача'))
    say('guide channels',c.execute('select count(*) from epg_channels').fetchone()); write(c)
    # no window: neither its ring nor a playing picture lets the helper read the screen
    flag('live_preview',False)
    def open_(i,tag,film=False):
        want=names[i].replace('RU: ','')
        for go in range(4):
            start(); time.sleep(3)
            for k in range(3):
                if onlist(): break
                key(4,wait=3)
            for k in range(14):
                f=focused()
                if want in f: break
                key(20 if k<7 else 19,wait=.6)
            say('channel',f[:80])
            if want not in f: continue
            held(); time.sleep(1); there=False
            for k in range(30):
                there=bool(re.search('^Сопоставить EPG',title(focused())))
                if there: break
                key(20,wait=.3)
            if there: break
            say('  the menu has no such row in focus',focused()[:80])
        if film: p=subprocess.Popen(['adb','shell','screenrecord --size 1280x720 --time-limit 12 /sdcard/m.mp4']); time.sleep(3)
        key(23,wait=0)
        if film:
            p.wait(); adb('pull','/sdcard/m.mp4','m.mp4'); v=cv2.VideoCapture('m.mp4'); was=None; ch=[]
            while True:
                g,im=v.read()
                if not g: break
                t=v.get(cv2.CAP_PROP_POS_MSEC); im=cv2.cvtColor(im,cv2.COLOR_BGR2GRAY).astype(int)
                if was is not None and (abs(im-was)>25).mean()>.012: ch.append(round(t))
                was=im
            say('TIME',tag,'from the window to the list, ms',ch[-1]-ch[0] if len(ch)>1 else None,ch[:12])
        time.sleep(7); snap('match-'+tag)
    def listed():
        r=still_dump(); return [label(n).split('|')[0] for n in r.iter('node') if re.search(r'g\d+$',label(n)) is None and label(n).split('|')[0] in set(big+want)]
    if short:
        for i in (2,4,2): open_(i,f'ms-{i}',film=True); say('SHOWN',listed()[:3]); key(4,wait=2); key(4,wait=2)
        return
    for i,tag,first in ((1,'cyr-lat','(Rossiya|Россия) 1( |$)'),(2,'shift',r'(REN TV|Р[ЕеEe][НнH] ?ТВ).*\+ ?2'),(3,'words','.*Звезда'),(4,'lat-cyr','(Россия|Rossiya) 24')):
        open_(i,tag,film=True); f=focused(); l=listed(); ok(f'picker: {names[i]} is offered {first} first and in focus',bool(re.match(first,f)),f[:80],'|',l[:4]); key(4,wait=2); key(4,wait=2)
    # to the letter Р and to the last name
    open_(5,'letter'); a=focused(); key(22,wait=2); snap('match-letters'); b=focused(); key(23,wait=3); snap('match-letter-r'); d=focused(); ok('picker: right and OK lead to the first name of the channel letter',title(b)=='Р' and d.startswith('Р'),a[:40],'|',b[:20],'|',d[:60])
    key(22,wait=1.5); key(*[20]*14,wait=.35); time.sleep(1); b=focused(); key(21,wait=3); snap('match-letter-end'); d=focused(); ok('picker: the last letter is within reach',title(b)=='Я' and d.startswith('Я'),b[:20],'|',d[:60])
    key(*[20]*4,wait=.5); d=focused(); key(23,wait=4); say('picked',d[:60]); c=pull(); c.close(); start(); open_(5,'chosen'); t=texts(still_dump()); ok('picker: the choice is kept',d.split(' ')[0] in t or 'Удалить сопоставление' in t,t[:200])
    key(*[19]*3,wait=.5); key(4,wait=2)
    open_(1,'search'); key(19,wait=1); say('focus',focused()[:60]); key(23,wait=2); sh("input text 'rossiya'"); time.sleep(3); key(66,wait=3); snap('match-search'); l=listed(); ok('picker: the search works as before','Rossiya 1' in l and 'Rossiya K' in l and not any(x in big for x in l),l[:6])
def keys():
    # a button given another job in the settings: on its row at once, after a new start, and at work on a channel
    fresh(U+'rich.m3u'); time.sleep(30)
    def page(): goto(SET); key(*[19]*15,wait=.3); a=to('^Вид экрана','^Кнопки пульта'); key(23,wait=4); return a
    def choose(row,job,tag):
        key(*[19]*60,wait=.05); time.sleep(1); hit=False
        for i in range(40):
            f=focused()
            if title(f).startswith(row): hit=True; break
            key(20,wait=.3)
        say('row',row,hit,f[:120]); key(23,wait=3); snap('keys-'+tag+'-choices'); key(20,wait=1); say('down from the search is',focused()[:60])
        for k in [19]*30+[20]*45:
            f=title(focused())
            if f.startswith(job): break
            if k==20 or f: key(k,wait=.25)
        g=focused(); key(23,wait=3); h=focused(); snap('keys-'+tag); return h if title(g).startswith(job) else 'no such job: '+g[:80]
    def now(row):
        key(*[19]*60,wait=.05); time.sleep(1)
        for i in range(40):
            f=focused()
            if title(f).startswith(row): return f
            key(20,wait=.3)
        return '?'
    page(); jobs=(('OK','Список каналов'),('Назад','Список каналов'),('Влево','Пауза'),('Канал +','Переместить в мини-плеер'))
    for i,(r,j) in enumerate(jobs): h=choose(r,j,f'set{i}'); ok(f'keys: {r} shows the job just chosen',j in h,h[:160])
    page()
    for r,j in jobs: h=now(r); ok(f'keys: {r} has it after a new start',j in h,h[:160])
    page(); h=choose('OK','Информация о канале','back'); ok('keys: the usual job can be given back','Информация о канале' in h,h[:160])
    # with the older switch for the arrows on
    sh(f'am force-stop {P}'); store('live_keys',''); flag('live_left_right_rewinds',True); page(); h=now('Влево'); say('with the switch on the row says',h[:160]); h=choose('Влево','Список каналов','left'); full(); n=len(srv()); key(21,wait=1); time.sleep(5); t=texts(snap('keys-left-works')); o=opens(n); ok('keys: left opens the list chosen for it and does not rewind','Каналы' in t or panel()>4 or len(re.findall(r'\d\d:\d\d',t))>8,'opened',o,t[:300]); ok('keys: no archive opened',not any('utc=' in x for x in o),o)
    key(4,wait=2); n=len(srv()); key(*[22]*3,wait=1); time.sleep(5); say('right still',opens(n),texts(snap('keys-right'))[:200]); flag('live_left_right_rewinds',False); store('live_keys','')
def picture(): return cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
def hour(minutes=60):
    # the guide, switching, the archive, sleep and waking on 1 GB of memory, in one run of the app
    # the emulator gives a new system more than it is asked for: what is over 1 GB is taken away for good
    over=int(sh('grep MemTotal /proc/meminfo').split()[1])//1024-1000; say('over 1 GB',over,sh(f'mkdir -p /data/local/hog; mount -t tmpfs -o size={over+20}m tmpfs /data/local/hog && dd if=/dev/zero of=/data/local/hog/z bs=1048576 count={over} 2>&1 | tail -1') if over>30 else ''); start()
    say(sh('grep -E "MemTotal|MemAvailable" /proc/meminfo')); store('live_keys','OK=GUIDE,LEFT=REWIND,RIGHT=FORWARD'); sh('logcat -c -b crash; logcat -c'); full(); t0=time.time(); pids=[sh(f'pidof {P}')]; mem=[]; n=0; lost=0
    while time.time()-t0<minutes*60:
        n+=1
        key(*[166]*8,wait=2.2); key(*[167]*3,wait=2.2); sh('input keyevent 166 166 166 166 166 166'); time.sleep(5)
        key(*[21]*5,wait=1); time.sleep(8); key(*[22]*6,wait=1); time.sleep(4)
        key(23,wait=5); key(*[20]*10,wait=.4); key(*[22]*5,wait=.4); key(*[21]*5,wait=.4); shot(f'h-{n:02d}-guide') if n%4==1 else None; key(4,wait=4)
        if os.environ.get('TV')=='h7': pass  # the Android 7 emulator itself hangs for good in the fifth sleep, with 2.9.21 as well
        else: key(223,wait=1); time.sleep(20); key(224,wait=1); key(82,wait=1) if 'mShowingLockscreen=true' in sh('dumpsys window') else None; time.sleep(7)
        p=sh(f'pidof {P}'); say('  after waking on the list') if onlist() else None; m=sh(f'dumpsys meminfo {P} | grep -m1 -E "TOTAL"').split(); a=sh('grep MemAvailable /proc/meminfo').split(); mem.append(int(m[1]) if len(m)>1 and m[1].isdigit() else 0)
        if n%4==1:
            say('  parts',' '.join(sh(f"dumpsys meminfo {P} | grep -E 'Native Heap|Dalvik Heap|Dalvik Other|Stack|Ashmem|Gfx dev|Other dev|so mmap|EGL|GL mtrack|Unknown|Views:|Activities:|Assets:|Threads' | tr -s ' ' | cut -d' ' -f1-6").split())); say('  threads',sh(f'ls /proc/{p}/task | wc -l'),'fds',sh(f'ls /proc/{p}/fd | wc -l'),sh(f'cat /proc/{p}/task/*/comm | sed "s/[0-9]*$//" | sort | uniq -c | sort -rn | head -8').replace(chr(10),';'))
        top=on(); say(f'{(time.time()-t0)/60:.0f} min, round {n}: pid',p,'PSS MB',mem[-1]//1024,'free MB',int(a[1])//1024 if len(a)>1 else '?','on top',top); shot(f'h-{n:02d}') if n%4==1 else None
        if p!=pids[-1]:
            pids.append(p); lost+=1; say('  the app was started anew',sh("logcat -d | grep -aE 'lowmemorykiller|am_kill|Killing|am_proc_died' | grep "+P+" | tail -3")[:500])
        # back to the picture as the viewer does it, never by a new start
        if not top or not p: say('  opened again'); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(14)
        for i in range(3):
            if not onlist(): break
            key(23,wait=6)
        else: say('  still on the list',focused()[:100])
    ok('hour: rounds done',n>5,n); ok('hour: one run of the app from start to end',lost==0,pids); anr=sh(f"logcat -d -b events | grep -a am_anr | grep {P} | head -3"); ok('hour: it never stopped answering',not anr,anr); half=mem[len(mem)//3:]; ok('hour: memory does not keep growing',len(half)>3 and half[-1]<half[0]*1.25+20000,[x//1024 for x in mem]); store('live_keys','')
def zoomrows():
    # every zoom with every number of channels: channels without an archive, all of them watched before
    tv=os.environ.get('TV',''); open('w/z.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="Новости",З-канал {i}\n{U}live/{i}.ts\n' for i in range(40)))
    fresh(U+'z.m3u'); c=pull(); me=c.execute('select profileId from profile_source').fetchone()[0]; say('kinds',c.execute('select mediaType,count(*) from watch_history group by 1').fetchall())
    for (i,) in c.execute('select id from channels').fetchall(): c.execute('insert or ignore into watch_history (profileId,mediaType,itemId,watchedAt) values (?,?,?,?)',(me,'LIVE',i,int(time.time()*1000)-i*1000))
    c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.close(); f=f'{D}/databases/owntv.db'; o=sh(f'stat -c %u:%g {D}'); adb('push','d/owntv.db',f); sh(f'rm -f {f}-wal {f}-shm; chown {o} {f}; restorecon {f}')
    combos=[(z,r,m) for z in range(50,151,5) for r in (0,5,7,10,15,20) for m in (0,)]+[(z,r,m) for z in (50,100,135,150) for r in (0,20) for m in (1,2)]
    if tv=='z-old': combos=[(z,r,0) for z in (100,110,120,130,135,140,150) for r in (15,20)]
    else: combos=combos[int(tv[2:])-1::2]
    bad=[]; n=0
    def shown(z,r,m,over=False):
        nonlocal n
        n+=1; sh('logcat -b crash -c'); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); got=0
        for i in range(8):
            time.sleep(1.5); d=dump(); got=0 if d is None else sum(1 for x in d.iter('node') if re.match('З-канал',label(x)))
            if got or P in sh('logcat -d -b crash'): break
        if over and got:
            key(20,wait=1); key(23,wait=4); key(23,wait=5); key(23,wait=3); d=still_dump(); got=0 if d is None else sum(1 for x in d.iter('node') if 'З-канал' in label(x))
        time.sleep(1); c=sh('logcat -d -b crash'); fell=P in c; why=re.findall(r'(java[^\n]*Exception[^\n]*)',c)[:1]; say(f'zoom {z} rows {r} mode {m}{" player" if over else ""}: channels on screen {got}{" CRASH "+why[0] if fell and why else " CRASH" if fell else ""}')
        if fell or not got: bad.append((z,r,m,over)); shot(f'z-{z}-{r}-{m}')
        elif r in (15,20) and z in (100,135,150): shot(f'z-{z}-{r}-{m}{"-player" if over else ""}')
    store('live_keys','OK=CHANNEL_LIST')
    for z,r,m in combos: store('ui_zoom_percent',z); view(mode=m,rows=r); sh(f'rm -f {D}/no_backup/early-crashes'); shown(z,r,m)
    if tv!='z-old':
        for z in (100,135,150):
            for r in (15,20): store('ui_zoom_percent',z); view(rows=r); shown(z,r,0,over=True)
        # the guard: two early crashes in a row before this start
        view(rows=15); open('two','w').write('2'); adb('push','two',f'{D}/no_backup/early-crashes'); own(f'{D}/no_backup'); start(); time.sleep(3); x=sh(f'cat {D}/shared_prefs/channel_view.xml'); ok('guard: the usual list after two early crashes','name="rows"' not in x and 'name="mode"' not in x,x); ok('guard: the count begins anew','No such' in sh(f'ls {D}/no_backup/early-crashes 2>&1'))
        view(rows=15); open('two','w').write('1'); adb('push','two',f'{D}/no_backup/early-crashes'); own(f'{D}/no_backup'); start(); time.sleep(3); x=sh(f'cat {D}/shared_prefs/channel_view.xml'); ok('guard: one crash changes nothing','name="rows" value="15"' in x,x)
    sh('logcat -b crash -c'); ok(f'no crash at {n} looks',not bad,bad)
def own(path,text=None):
    # a file of the app's, given to the app
    u=sh(f'stat -c %U:%G {D}'); sh(f'chown -R {u} {path}; restorecon -R {path}')
def longhour():
    tv=os.environ.get('TV',''); fresh(U+'rich.m3u'); sh(f'am force-stop {P}')
    if tv.startswith('hsys'):
        # the system player for every channel, the same in both builds
        open('lp.xml','w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"choice\">SYSTEM</string>\n</map>\n"); adb('push','lp.xml',f'{D}/shared_prefs/live_player.xml'); own(f'{D}/shared_prefs/live_player.xml'); sh(f'chmod 660 {D}/shared_prefs/live_player.xml')
    if tv=='hvlc':
        # libVLC as the app would have fetched it: GitHub is not reachable from here
        F=f'{D}/no_backup/engine/vlc-3.7.7-1-x86_64'; sh(f'mkdir -p {F}'); [adb('push',f'vlc/{x}',f'{F}/{x}') for x in ('libvlc.so','libvlcjni.so')]; own(f'{D}/no_backup'); sh(f'chmod 700 {D}/no_backup {D}/no_backup/engine {F}; chmod 400 {F}/*'); say(sh(f'ls -lZ {F}'))
    start(); time.sleep(40); hour(60 if tv=='hfull' else 40)
    l=sh(f'logcat -d | grep -aoE "libVLC is not here|has come|would not load|-> (vlc|exo)[^\\n]*|system player|ExoPlayerImpl: (Init|Release)" | sort | uniq -c'); say('players',l)
def grab(f,secs):
    # what the screen shows while f runs, frame by frame
    q=subprocess.Popen(['adb','shell',f'screenrecord --size 1280x720 --bit-rate 12000000 --time-limit {secs} /sdcard/h.mp4']); time.sleep(2); f(); q.wait(); time.sleep(1); adb('pull','/sdcard/h.mp4','h.mp4'); v=cv2.VideoCapture('h.mp4'); o=[]
    while True:
        g,im=v.read()
        if not g: return o
        o.append((v.get(cv2.CAP_PROP_POS_MSEC),im))
def times(r):
    # the lines of the programme column: their time of day and their place
    return sorted((box(n)[1],box(n)[3],box(n)[0],box(n)[2],label(n).strip('|')[:5]) for n in r.iter('node') if re.match(r'\d?\d:\d\d($|\D)',label(n)) and box(n)[3]-box(n)[1]>8) if r is not None else []
def calm(wait=45):
    # short names: a long one runs along its row, and while anything moves the helper cannot read the screen
    fresh(U+'rich.m3u'); time.sleep(wait); sh(f'am force-stop {P}'); c=pull(); c.execute("update epg_programmes set title='П '||(startMs/60000%1440)"); c.execute("update channels set name='Канал '||id where name like 'Очень%'"); say('programmes',c.execute('select count(*) from epg_programmes').fetchone()); write(c)
def heldrows():
    # the archive column with a key held: no more rows than at rest (5534, 5542); with the system's animations, as on a box
    go_=lambda: (start(),key(*[20]*4,wait=1),key(22,wait=4),key(*[19]*20,wait=.3),time.sleep(3)); calm(); go_(); r=still_dump(); shot('held-0'); t=times(r); say('lines',t[:12]); col=max(set(x[2] for x in t),key=[x[2] for x in t].count) if t else 0; t=[x for x in t if x[2]==col]
    if len(t)<5: say('held: the helper read nothing, the places are those of the picture'); t=[(276+56*i,304+56*i,56,118,'') for i in range(14)]
    ok('held: the column has lines',len(t)>4,len(t))
    if len(t)<5: still(True); return
    still(False); go_()  # the places were read at rest: with the animations on the helper cannot read the screen
    step=float(np.median(np.diff([x[0] for x in t])))*2/3; X0,X1=int(col*2/3),int(max(x[3] for x in t)*2/3)+4
    def ink(im):
        # by the clock figures alone: they stand in one column with nothing else over or under them but the heading
        y=bands(im,X0,X1,int(t[0][0]*2/3-2.2*step),719); return (int(y.min()),int(y.max())) if len(y) else None
    def rest(): time.sleep(2.5); im=cv2.resize(picture(),(1280,720)); return im
    for tag,code in (('down',108),('up',103)):
        a=rest(); f=grab(lambda: hold(code,5),11); b=rest(); cv2.imwrite(f'out/held-{tag}-a.png',a); cv2.imwrite(f'out/held-{tag}-b.png',b); ra,rb=ink(a),ink(b); say(tag,'step',step,'at rest',ra,rb,'frames',len(f)); y0=int(t[0][0]*2/3-2.2*step)
        # at rest after the hold and in the middle of it: rows drawn above and under those of the rest
        top=min(ra[0],rb[0]); foot=max(ra[1],rb[1]); mid=f[len(f)//4:len(f)*3//4]; k=[ink(im) for _,im in mid]; k=[x for x in k if x]
        up=[top-x[0] for x in k]; dn=[x[1]-foot for x in k]; more=[i for i,x in enumerate(k) if rb[0]-x[0]>.45*step or x[1]-rb[1]>.45*step]
        say(tag,'over the rest, px: top',sorted(up)[-6:],'foot',sorted(dn)[-6:],'frames with an extra row',len(more),'of',len(k)); pick=[mid[i][1][y0-20:,max(0,X0-60):X1+420] for i in (more[:3] or range(0,len(mid),max(1,len(mid)//3)))][:4]
        if pick: cv2.imwrite(f'out/held-{tag}.jpg',np.hstack([b[y0-20:,max(0,X0-60):X1+420]]+pick),[1,80])
        ok(f'held {tag}: no row comes in at the edges',len(k)>10 and len(more)<=len(k)*.03,len(more),len(k))
    still(True)
def listed():
    im=cv2.cvtColor(picture(),cv2.COLOR_BGR2HSV); return float((im[:,:800,1]>120).mean())<.35
def backarch():
    # Back from "Your channels" returns to the archive at the same minute (5536)
    calm(); store('live_keys','LEFT=REWIND,RIGHT=FORWARD')
    for tag,moves in (('same',0),('other',3)):
        full(); n=len(srv()); key(*[21]*12,wait=1); time.sleep(12); a=[x for x in opens(n) if 'utc=' in x]; say(tag,'the archive',a[-1:]); T=time.time()
        if not a: ok(f'back {tag}: the archive opens',False,opens(n)); continue
        for i in range(4):
            if listed(): break
            key(4,wait=3)
        snap(f'back-{tag}-list'); key(*[20]*moves,wait=1.2); time.sleep(5 if moves else 1); n=len(srv()); sh('input keyevent 4'); time.sleep(1.2); im=picture(); cv2.imwrite(f'out/back-{tag}-notice.jpg',cv2.resize(im,(960,540))); r=dump(); w=texts(r); time.sleep(6); app=on(); l=listed(); b=opens(n); say(tag,'after Back: app',app,'list',l,'opened',b,'|',w[:200])
        ok(f'back {tag}: the app stays, full screen',app and not l); say(tag,'the notice','ещё раз' in w)
        if moves:
            u=lambda x: int(re.search(r'utc=(\d+)',x)[1]); c=[x for x in b if 'utc=' in x] or opens(1)[-1:]; c=[x for x in c if 'utc=' in x]; d=u(c[-1])-u(a[-1]) if c else None; ok(f'back {tag}: the same channel at the same minute',bool(c) and c[-1].split()[:2]==a[-1].split()[:2] and abs(d)<=90,'moved by, s',d,'passed',round(time.time()-T),c,a[-1:])
        else: ok(f'back {tag}: the archive was not left for the live',not any('utc=' not in x for x in b),b)
        for i in range(4):
            if listed(): break
            key(4,wait=3)
        sh('input keyevent 4; sleep 0.6; input keyevent 4'); time.sleep(4); ok(f'back {tag}: Back twice from the list leaves the app',not on())
    store('live_keys','')
def onair():
    # the line on air stands at one height, whatever follows it (5536)
    calm(60); c=pull(); now=int(time.time()*1000)
    for ch in ('c4','c5'): c.execute('delete from epg_programmes where epgChannelId=? and startMs>?',(ch,now+(1 if ch=='c4' else 100)*60000))
    say('programmes left',[c.execute('select count(*) from epg_programmes where epgChannelId=? and stopMs>?',(x,now)).fetchone()[0] for x in ('c2','c4','c5')]); a=c.execute('select startMs from epg_programmes where epgChannelId=? and startMs<=? and stopMs>?',('c4',now,now)).fetchone(); write(c)
    if not a: ok('on air: the guide has come',False); return
    want=sh(f'date -d @{a[0]//1000} +%H:%M').lstrip('0'); got={}; sides=[]
    for i in range(1,7):
        # each channel's own programme, opened with the right arrow as the viewer does
        start(); key(*[20]*i,wait=1.2); f=focused(); key(22,wait=6); r=still_dump(); t=[x for x in times(r) if x[4].strip()==want and x[2]<300]; say('row',i,f[:40],'on air',want,t,'below',len([x for x in times(r) if t and x[0]>t[0][0] and x[2]==t[0][2]])); shot(f'air-{i}')
        if t and not re.search(r'\b[56]\b',f[:4]): sides.append((len([x for x in times(r) if x[0]<t[0][0] and x[2]==t[0][2]]),len([x for x in times(r) if x[0]>t[0][0] and x[2]==t[0][2]])))
        if t: got[i]=(t[0][0],re.search(r'(\d+)',f)[1] if re.search(r'(\d+)',f) else '')
    # channels 5 and 6 have one and four programmes left: their last one stands at the foot, with no empty strip under it
    usual=[y for y,n in got.values() if n not in ('5','6')]
    ok('on air: one height on every channel with programmes to come',len(usual)>3 and max(usual)-min(usual)<=12,got); few=[y for y,n in got.values() if n in ('5','6')]; say('few programmes left',few,'usual',usual)
    ok('on air: as many rows over it as under it',len(sides)>2 and all(abs(o-u)<=1 for o,u in sides),sides)
def foot(tag,zoom,walk=60):
    # a list walked to its end: what is free under the last row, and what is hidden of a cut one at the top
    last=None; n=0
    for i in range(walk):
        f=focused(); 
        if f==last: break
        last=f; n+=1; key(*[20]*3,wait=.35)
    time.sleep(1.5); r=still_dump(); shot(f'e-{zoom}-{tag}')
    if r is None: say(tag,zoom,'could not be read'); return None
    S=[x for x in r.iter('node') if x.get('scrollable')=='true' and box(x)[3]-box(x)[1]>300 and any(y.get('focused')=='true' for y in x.iter('node'))]
    if not S: say(tag,zoom,'does not scroll, at',last[:60]); return None
    b=box(S[-1]); R=sorted({(box(x)[1],box(x)[3]) for x in S[-1].iter('node') if (x.get('clickable')=='true' or x.get('focusable')=='true') and x is not S[-1] and box(x)[3]-box(x)[1]>6})
    R=[x for x in R if not any(y!=x and y[0]<=x[0] and y[1]>=x[1] for y in R)]
    if len(R)<4: say(tag,zoom,'has few rows',R); return None
    h=float(np.median([y-x for x,y in R])); k=zoom/90; under=max(b[3],1080 if b[3]>1000 else b[3])-R[-1][1]; cut=R[0][1]-b[1] if R[0][0]<=b[1]+1 and R[0][1]-R[0][0]<.93*h else 0
    good=under<=12*k*1.15+6 and cut<=30*k+6; say(f'{tag} {zoom}: list {b[1]}..{b[3]}, {len(R)} rows of {h:.0f}, free under the last {under}, hidden at the top {cut}', '' if good else ' BAD',last[:50]); return good
def listends():
    # no empty strip under the last item, no hole and no cut row at the top
    fresh(U+'rich.m3u'); time.sleep(40); res={}
    def see(tag,z): 
        g=foot(tag,z)
        if g is not None: res[f'{tag}-{z}']=g
    for z in (90,120,70):
        store('ui_zoom_percent',z); goto(SET); see('menu',z); key(*[19]*25,wait=.25); names=[]
        for i in range(24):
            t=title(focused())
            if names and t==names[-1]: break
            names.append(t); key(20,wait=.4)
        say('menu',z,names)
        for i,t in enumerate(names):
            if re.search('Поиск|рофил|Выйти|Выход|Синхр|Телефон',t) or (z!=90 and i%3): continue
            goto(SET); key(*[19]*25,wait=.2); key(*[20]*i,wait=.35)
            if title(focused())!=t: say('not on',t,focused()[:60]); continue
            key(23,wait=3); see(f'page{i:02d}',z)
        start(); key(20,wait=1); see('channels',z); start(); key(20,wait=1); key(22,wait=5); see('guide',z); start(); key(20,wait=1); key(21,wait=3); see('groups',z)
        start(); key(20,wait=1); key(82,wait=3); see('channelmenu',z)
        if goto('Фильмы'): time.sleep(2); see('films',z)
    say('ends',res); bad=[k for k,v in res.items() if not v]; ok('ends: no strip under the last row, no hole at the top',len(res)>12 and not bad,bad)
def listedges():
    # the lists beside the picture at three zooms: by the picture itself, how far the bar of the last row is from the screen's foot
    fresh(U+'rich.m3u'); time.sleep(40); res={}
    def see(tag,z,x,walk=30):
        last=None
        for i in range(walk):
            key(*[20]*9,wait=.12); f=focused()
            if f==last: break
            last=f
        time.sleep(2); im=picture(); cv2.imwrite(f'out/g-{z}-{tag}.jpg',cv2.resize(im,(1280,720)),[1,85]); col=im[:,x:x+6].astype(int).mean(1); y=1079
        while y>300 and abs(col[y]-col[1079]).max()<=6: y-=1
        res[f'{tag}-{z}']=1079-y; say(tag,z,'free under the last row, px',1079-y,'allowed',round(12*z/90*.9),last)
    for z in (90,120,150):
        store('ui_zoom_percent',z)
        start(); key(20,wait=1); key(21,wait=3); see('groups',z,3); start(); key(20,wait=1); key(22,wait=5); see('guide',z,int(60*z/90)); start(); key(20,wait=1); see('channels',z,int(30*z/90),60)
    bad=[k for k,v in res.items() if v>12*int(k.split('-')[1])/90+8]; say('edges',res); ok('edges: no strip under the last row',len(res)==9 and not bad,bad)
    for z in (90,120): store('ui_zoom_percent',z); goto('Фильмы'); time.sleep(3); key(*[20]*15,wait=.3); time.sleep(2); shot(f'g-{z}-films')
def themes():
    fresh(U+'rich.m3u'); time.sleep(30)
    for th,ac in (('MIDNIGHT','INK'),('VIOLET','INK'),('FOREST','INK'),('COFFEE','INK'),('DARK','AMBER'),('LIGHT','AMBER'),('OLED','AMBER')):
        store('theme_mode',th); store('accent_color',ac); start(); key(*[20]*2,wait=1); time.sleep(3); shot(f'th-{th}-list'); key(22,wait=3); shot(f'th-{th}-guide'); goto(SET); shot(f'th-{th}-set'); x=to('^Внешний вид'); key(23,wait=3); shot(f'th-{th}-view')
        store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); shot(f'th-{th}-panel'); store('live_keys','')
    goto(SET); to('^Внешний вид','^Тема'); key(23,wait=3); r=still_dump(); snap('th-choices'); t=texts(r); ok('themes: OK opens the list with the four colours',all(x in t for x in ('Midnight','Violet','Forest','Coffee')),t[:400]); store('theme_mode','DARK'); store('accent_color','INK')
def prefs(name,**kv):
    # settings files of the app by their name; a later entry takes the place of a former one
    sh(f'am force-stop {P}'); time.sleep(1); f=f'{D}/files/datastore/{name}.preferences_pb'; o=sh(f'stat -c %u:%g {D}'); b=adb('exec-out',f'cat {f} 2>/dev/null',out=True)
    for k,v in kv.items():
        k=k.encode(); v=b'\x20'+var(v) if isinstance(v,int) else b'\x2a'+var(len(v.encode()))+v.encode(); e=b'\x0a'+var(len(k))+k+b'\x12'+var(len(v))+v; b+=b'\x0a'+var(len(e))+e
    open('z.pb','wb').write(b); adb('push','z.pb',f); sh(f'chown {o} {f}; chmod 600 {f}; restorecon {f}')
def pos(k):
    b=adb('exec-out',f'cat {D}/files/datastore/owntv_positions.preferences_pb 2>/dev/null',out=True); i=b.rfind(b'\x0a'+bytes([len(k)])+k.encode()+b'\x12')
    if i<0: return None
    i+=3+len(k); n=b[i]; v=b[i+1:i+1+n]; return v[2:].decode('utf8','replace') if v[:1]==b'\x2a' else v.hex()
def go(): sh(f'am force-stop {P}'); time.sleep(1); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1')
REF=lambda src,i,name: {'sourceId':src,'name':name,'itemId':i}
def lastcat(big=False,two=False):
    # the last channel comes back in the category it was watched in, whenever the box is switched off (5589, 5594)
    n=30000 if big else 60; G=300 if big else 20; W=30 if big else 14; T='big' if big else 'cat'
    open('w/lc.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="Группа {i//G}",Канал-{i}\n{U}live/{i}.ts\n' for i in range(n)))
    fresh(U+'lc.m3u'); time.sleep(60 if big else 5); c=pull(); me,src=c.execute('select profileId,sourceId from profile_source').fetchone(); ids={int(x[1].split('-')[1]):x[0] for x in c.execute("select id,name from channels where name like 'Канал-%'")}; now=int(time.time()*1000); say('channels',len(ids))
    if len(ids)<n*.9: ok(f'{T}: the playlist is in',False,len(ids)); return
    B=G+5; FAV=[3,B,2*G+7]; CUS=[8,B,2*G+12]; HIS=[B,10,2*G]; grp=c.execute('select categoryId from channels where id=?',(ids[B],)).fetchone()[0]
    def seed(c,fav=FAV):
        c.execute("delete from favorites where mediaType='LIVE'"); c.execute("delete from watch_history where mediaType='LIVE'"); c.execute('delete from custom_category_members')
        for k,i in enumerate(fav): c.execute('insert into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(me,'LIVE',ids[i],now-k*60000))
        for k,i in enumerate(HIS): c.execute('insert into watch_history (profileId,mediaType,itemId,watchedAt) values (?,?,?,?)',(me,'LIVE',ids[i],now-k*60000))
        for k,i in enumerate(CUS): c.execute('insert into custom_category_members (profileId,mediaType,contextKey,itemId,position) values (?,?,?,?,?)',(me,'LIVE','custom:abc',ids[i],k))
    say('tables',[x[0] for x in c.execute("select name from sqlite_master where type='table'")][:60]); seed(c); write(c); start(); key(20,19)  # an arrow ends the touch mode the taps left behind: in it the player gets no channel key
    prefs('owntv_customizations',**{f'cust_{me}_LIVE':json.dumps({'customCats':[{'id':'custom:abc','name':'Моя подборка'}]})})
    KEYS_={'fav':('FAV',{3,2*G+7},'Избранное'),'custom':('CUSTOM:custom:abc',{8,2*G+12},'Моя подборка'),'group':(f'FOLDER:{grp}',{B-1,B+1},'Группа 1'),'history':('HIST',{10,2*G},'Недавно')}
    nums=lambda t: {int(x) for x in re.findall(r'Канал-(\d+)',t)}
    def under(t,head):
        # the rows on the screen are those of the category: its heading is the same for all of them
        x=nums(t); return {'Избранное':x==set(FAV),'Моя подборка':x==set(CUS),'Недавно':x==set(HIS),'Группа 1':bool(x) and min(x)>=G and max(x)<2*G and pos('last_live_category')==f'FOLDER:{grp}','Группа 2':bool(x) and min(x)>=2*G and max(x)<3*G,'Все каналы':len(x)>4 and pos('last_live_category')=='ALL'}[head]
    def look(tag,want,head,mode='LAST_CHANNEL'):
        m=len(srv()); go(); time.sleep(W); a=[int(x.split()[1]) for x in opens(m)]; m=len(srv()); key(166,wait=9); b=[int(x.split()[1]) for x in opens(m)]; r1=pos('last_live_watched')
        key(4,wait=5); t=texts(snap(f'lc-{T}-{tag}')); l=under(t,head); good=a[:1]==[B] and bool(b) and b[0] in want and l
        ok(f'{T} {tag}: channel, list and CH+ stay in the category',good,'opened',a,'CH+',b,'wanted',sorted(want),'record',r1,'list',l,pos('last_live_category'),sorted(nums(t))[:9])
    def lay(key_,cursor=2*G+3,cat='ALL'):
        prefs('owntv_positions',last_live_watched=f'{ids[B]}|{key_}',last_live_category=cat,last_live_channel=ids[cursor])
    raw2=lambda mode: prefs('owntv_settings',**{f'startup_mode_{me}':mode})
    raw2('LAST_CHANNEL')
    if not two:
        # switched off 1, 3 and 10 s after the start, twice in a row, then a whole start
        for tag,(k,want,head) in KEYS_.items():
            for cut in ((1,3,10) if tag=='fav' or not big else (3,)):
                lay(k)
                for i in range(2): go(); time.sleep(cut); sh(f'am force-stop {P}'); time.sleep(1); say(tag,'off after',cut,'record',pos('last_live_watched'),'category',pos('last_live_category'))
                c=pull(); c.execute("delete from watch_history where mediaType='LIVE'"); [c.execute('insert into watch_history (profileId,mediaType,itemId,watchedAt) values (?,?,?,?)',(me,'LIVE',ids[i],now-k_*60000)) for k_,i in enumerate(HIS)]; write(c)
                look(f'{tag}-{cut}s',want,head)
        if big: return
        # as the viewer does it, by the remote
        c=pull(); seed(c); write(c); raw2('HOME'); prefs('owntv_positions',last_live_watched='',last_live_category='FAV',last_live_channel=ids[2*G+7]); start(); key(20,19,wait=1); m=len(srv()); key(23,wait=6); key(23,wait=9); o=[int(x.split()[1]) for x in opens(m)]; say('by hand opened',o,'record',pos('last_live_watched')); snap('lc-hand')
        key(4,wait=3); key(4,4,wait=.6); time.sleep(3); raw2('LAST_CHANNEL')
        for i in range(2): go(); time.sleep(2); sh(f'am force-stop {P}')
        m=len(srv()); go(); time.sleep(W); a=[int(x.split()[1]) for x in opens(m)]; m=len(srv()); key(166,wait=9); b=[int(x.split()[1]) for x in opens(m)]; key(4,wait=5); t=texts(snap('lc-hand-after')); ok('cat hand: watched in Favourites, comes back there',bool(o) and o[-1] in FAV and a[:1]==o[-1:] and b[-1:]!=[] and b[-1] in FAV and under(t,'Избранное'),o,a,b,sorted(nums(t))[:9])
        # the box itself restarted
        c=pull(); seed(c); write(c); lay('FAV'); go(); time.sleep(3); adb('reboot'); time.sleep(20); adb('wait-for-device'); boot(); adb('root'); time.sleep(4); adb('wait-for-device'); still(True); sh('wm size 1920x1080; wm density 285'); key(20,19); say('after the reboot: record',pos('last_live_watched')); look('reboot',{3,2*G+7},'Избранное')
        # the other starts
        c=pull(); seed(c); write(c); lay('FAV',cursor=B); raw2('HOME'); start(); t=texts(snap('lc-home')); ok('cat home: the list opens in the category',under(t,'Избранное'),sorted(nums(t))[:9]); m=len(srv()); key(23,wait=6); key(23,wait=6); key(166,wait=9); b=[int(x.split()[1]) for x in opens(m)]; ok('cat home: played from it, CH+ stays in it',bool(b) and set(b)<=set(FAV),b)
        lay('CUSTOM:custom:abc',cursor=B); raw2('FAVORITES'); start(); t=texts(snap('lc-favstart')); ok('cat favourites start: Favourites, not the last category',under(t,'Избранное'),sorted(nums(t))[:9])
        prefs('owntv_settings',**{f'startup_channel_{me}':json.dumps(REF(src,ids[B],f'Канал-{B}'))}); lay('FAV'); raw2('SPECIFIC_CHANNEL'); m=len(srv()); go(); time.sleep(W); a=[int(x.split()[1]) for x in opens(m)]; ok('cat chosen channel: it opens',a[:1]==[B],a); snap('lc-specific')
        # taken out of Favourites: all channels
        raw2('LAST_CHANNEL'); c=pull(); seed(c,[3,2*G+7]); write(c); lay('FAV'); look('gone',{B-1,B+1},'Все каналы')
        # All channels hidden
        c=pull(); seed(c); write(c); flag('cat_all',False); lay('FAV'); look('all-hidden',{3,2*G+7},'Избранное'); c=pull(); seed(c); write(c); lay(f'FOLDER:{grp}'); look('all-hidden-group',{B-1,B+1},'Группа 1'); flag('cat_all',True)
        # a category picked by the viewer while the list is still coming is left alone
        c=pull(); seed(c); write(c); lay('FAV'); go(); time.sleep(6); key(4,wait=2); category('Группа 2'); time.sleep(6); t=texts(snap('lc-picked')); ok('cat picked: the choice of the viewer stays',bool(nums(t)-{B}) and min(nums(t)-{B})>=2*G and max(nums(t))<3*G,sorted(nums(t))[:9])
    # a second playlist, a second profile
    open('w/lc2.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="Группа {i//20}",Другой-{i}\n{U}live/{100+i}.ts\n' for i in range(40)))
    raw2('HOME'); add(('Плейлист Б',U+'lc2.m3u',1,1)); c=pull(); q=c.execute("select id from channels where name='Другой-5'").fetchone()
    if not q: ok('cat two playlists: the second is in',False); return
    start(); key(20,19)
    seed(c); c.execute('insert into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(me,'LIVE',q[0],now-9*60000)); write(c); raw2('LAST_CHANNEL'); lay('FAV'); look('two-playlists',{3,2*G+7,105},'Избранное'); c=pull(); seed(c); write(c); lay(f'FOLDER:{grp}'); look('two-playlists-group',{B-1,B+1},'Группа 1')
    c=pull(); cols=[x[1] for x in c.execute('pragma table_info(profiles)')]; one=dict(zip(cols,c.execute('select * from profiles where id=?',(me,)).fetchone())); two=dict(one,id=me+50,name='Второй'); c.execute(f'insert into profiles ({",".join(two)}) values ({",".join("?"*len(two))})',list(two.values())); c.execute('insert into profile_source values (?,?)',(me+50,src)); seed(c); write(c); lay('FAV'); m=len(srv()); go(); time.sleep(W); r=still_dump(); t=texts(r); snap('lc-gate'); say('two profiles, first screen',t[:200])
    if 'Второй' in t: key(23,wait=W)
    a=[int(x.split()[1]) for x in opens(m)]; m=len(srv()); key(166,wait=9); b=[int(x.split()[1]) for x in opens(m)]; ok('cat two profiles: the category stays',a[:1]==[B] and bool(b) and b[-1] in FAV+[105],a,b)
def lastbig(): lastcat(True)
def lasttwo(): lastcat(two=True)
def moving(least=.003):
    # the picture on the screen goes on: two of them a second apart are not alike
    a,b=[cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1) for i in range(2) if not time.sleep(1.2)]
    return a is not None and b is not None and a.shape==b.shape and float((cv2.absdiff(a,b).max(axis=2)>24).mean())>least
def alive(): return bool(sh(f'pidof {P}').strip())
def front(): sh('am start -n '+sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {P} | tail -1').strip()); time.sleep(12)
def answer():
    # the system's own question about notifications
    r=still_dump(); n=None if r is None else find(r,r"^(Разрешить|Allow)[|]")
    if n is not None: say('the system asks',texts(r)[:120]); tap(n); time.sleep(3)
def swipe(): sh('input swipe 3 600 900 600 180'); time.sleep(1)
def tolist():
    for i in range(4):
        if listed(): return True
        key(4,wait=3)
    return listed()
def back16():
    # Back in every way it comes: a press, two of them, a held one, a job of its own, a swipe from the edge
    say('system',sh('getprop ro.build.version.sdk'),sh(f'dumpsys package {P} | grep -m1 versionName'),'gestures',sh('settings get secure navigation_mode'))
    fresh(U+'pl.m3u')
    full(); key(4,wait=4); ok('press: from the picture to the list',on() and listed()); n=len(srv()); key(4,wait=7); snap('b16-return'); ok('press: from the list to the channel that was on',on() and not listed(),opens(n))
    ok('press: and to the list again',tolist() and on()); sh('input keyevent 4; sleep 0.6; input keyevent 4'); time.sleep(4); ok('two presses from the list close the app',not on()); snap('b16-two')
    store('live_keys','BACK=CHANNEL_LIST'); full(); a=panel(); key(4,wait=4); b=panel(); l=listed(); snap('b16-job'); ok('a job on Back: the player\'s list opens over the picture',a<5<=b and not l,a,b,l)
    key(4,wait=4); snap('b16-job-2'); ok('a job on Back: the second one leaves the picture',on() and listed()); store('live_keys','')
    full(); sh('for e in /dev/input/event*; do sendevent $e 1 158 1; sendevent $e 0 0 0; done; sleep 2; for e in /dev/input/event*; do sendevent $e 1 158 0; sendevent $e 0 0 0; done'); time.sleep(3); ok('held: the app closes',not on())
    start(); held(); a=not listed() or 'Переименовать' in texts(still_dump()); snap('b16-menu'); key(111,wait=3); t=texts(still_dump()); snap('b16-menu-exit'); ok('Exit closes the menu of a channel and only it',a and 'Переименовать' not in t and on(),a,t[:120])
    held(); key(4,wait=3); t=texts(still_dump()); ok('Back closes the menu of a channel and only it','Переименовать' not in t and on(),t[:120])
    full(); tolist(); swipe(); time.sleep(6); snap('b16-swipe-return'); ok('swipe: from the list to the channel',on() and not listed())
    tolist(); swipe(); time.sleep(.2); swipe(); time.sleep(4); snap('b16-swipe-two'); say('two swipes: the app is on the screen',on())
    # the Lite design: its page is told of Back
    store('design','DRM'); start(); time.sleep(10); snap('b16-lite-0'); key(23,wait=8); snap('b16-lite-1'); key(23,wait=4); snap('b16-lite-2'); key(4,wait=4); snap('b16-lite-3'); say('lite: on the screen',on()); key(4,wait=4); snap('b16-lite-4'); say('lite: on the screen',on()); store('design','SKMATE')
def menu16():
    for i in range(4):
        held(); r=still_dump()
        if 'Упорядочить' in texts(r): return True
        say('no menu yet',i,texts(r)[:80]); start()
    return False
def exit16():
    # Exit on an open menu, the page of Lite and the swipe, each tried only once it is really there
    fresh(U+'pl.m3u'); start()
    for name,k in (('Exit',111),('Back',4)):
        a=menu16(); snap('x16-'+name); key(k,wait=3); t=texts(still_dump()); snap(f'x16-{name}-after'); ok(name+': the menu was open',a); ok(name+': closes the menu and only it',a and 'Упорядочить' not in t and on(),t[:100])
    store('design','DRM')
    for i in range(2):
        start(); time.sleep(12); key(23,wait=6); snap(f'x16-lite{i}-list'); key(4,wait=1); shot(f'x16-lite{i}-back-1s'); time.sleep(5); snap(f'x16-lite{i}-back'); say('lite: on the screen',on(),'opened',opens(0)[-3:]); key(23,wait=5); key(23,wait=5); n=len(srv()); key(4,wait=6); snap(f'x16-lite{i}-again'); say('lite: opened anew',opens(n)); key(4,wait=6); snap(f'x16-lite{i}-end')
    store('design','SKMATE')
    # the control: the swipe leaves a page of the system's own settings
    sh('am force-stop com.android.settings; am start -a android.settings.SETTINGS'); time.sleep(5); w=lambda: sh('dumpsys activity activities | grep -m1 ResumedActivity')
    for tag,xs in (('left','3 600 1000 600'),('right','1917 600 900 600')):
        sh('am start -a android.settings.SETTINGS'); time.sleep(4); a=w(); sh(f'input swipe {xs} 200'); time.sleep(3); say('control',tag,a[-80:],'->',w()[-80:])
        full(); a=listed(); sh(f'input swipe {xs} 200'); time.sleep(5); snap('x16-swipe-'+tag); say('swipe',tag,'the picture was full',not a,'now the list',listed(),'app',on())

def a16():
    say('system',sh('getprop ro.build.version.release'),sh('getprop ro.build.version.sdk'),'page',sh('getconf PAGE_SIZE'),sh('getprop ro.product.cpu.abilist'),sh(f'dumpsys package {P} | grep -E "versionName|targetSdk" | head -2'))
    # a television
    fresh(U+'pl.m3u'); start(); answer(); snap('a16-tv-list'); ok('tv: the list is there',onlist())
    m=len(srv()); full(); o=opens(m); snap('a16-tv-play'); ok('tv: a channel plays full screen',bool(o) and moving() and not onlist(),o[-1:])
    m=len(srv()); key(166,wait=8); ok('tv: the next channel plays',bool(opens(m)) and moving(),opens(m)[-1:]); key(3,wait=6); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(9); ok('tv: back from the home screen it is alive',alive()); snap('a16-tv-again')
    start(); goto(SET); snap('a16-tv-settings'); ok('tv: the settings open',alive())
    for tag,word in (('de','Ihre Sender'),('ar','قنواتك'),('zh-CN','您的频道'),('pt-BR','Seus canais')):
        put('owntv_locale',f'<string name="ui_language">{tag}</string>'); start(); t=texts(still_dump()); shot('a16-tv-'+tag); ok(f'tv: the words in {tag}',word in t,t[:80])
    put('owntv_locale','<string name="ui_language">ru</string>')
    # a phone, on the same data
    sh(f'am force-stop {P}; rm -f {D}/shared_prefs/device_mode.xml; wm size 1080x2400; wm density 420'); time.sleep(4); front(); answer(); snap('a16-phone-list'); ok('phone: it opens',alive())
    r=still_dump(); n=None if r is None else find(r,NAMES); m=len(srv())
    if n is None: ok('phone: channels are in sight',False,texts(r)[:200])
    else:
        tap(n); time.sleep(10); snap('a16-phone-play'); ok('phone: a channel plays',bool(opens(m)) and any(moving() for i in range(3)),opens(m)[-1:])
        sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(6); snap('a16-phone-side'); ok('phone: turned on its side it goes on',alive() and moving()); sh('settings put system user_rotation 0'); time.sleep(5)
        key(3,wait=6); front(); snap('a16-phone-again'); ok('phone: back from the home screen it is alive',alive())
    # the very first start
    sh(f'pm clear {P}'); front(); answer(); snap('a16-phone-first'); ok('phone: the first start',alive())
    l=sh(f"logcat -d | grep -aE 'ANR in {P}|FATAL EXCEPTION|VerifyError|has died' | tail -8"); say('journal',l); ok('the app always answers',f'ANR in {P}' not in l)
def player(choice):
    sh(f'am force-stop {P}'); open('lp.xml','w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"choice\">{choice}</string>\n</map>\n"); adb('push','lp.xml',f'{D}/shared_prefs/live_player.xml'); own(f'{D}/shared_prefs/live_player.xml'); sh(f'chmod 660 {D}/shared_prefs/live_player.xml')
def home(): sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(12)
def journal(tag):
    l=sh(f"logcat -d | grep -aE 'ANR in {P}|FATAL EXCEPTION|VerifyError|has died|NoSuchMethodError|NoClassDefFoundError|UnsatisfiedLink|Rejecting re-init' | cut -c1-260 | sort | uniq -c | sort -rn | head -25"); say('journal',tag,l); return l
def ctrl(code):
    held() if not KEYS else None; d=KEYS[0]; sh(f'sendevent {d} 1 29 1; sendevent {d} 0 0 0; sendevent {d} 1 {code} 1; sendevent {d} 0 0 0; sendevent {d} 1 {code} 0; sendevent {d} 0 0 0; sendevent {d} 1 29 0; sendevent {d} 0 0 0'); time.sleep(1)
def typed(pat,text,done=True):
    # a field of the form, found by the arrows as from a remote
    for t in range(3):
        key(*[19]*9,wait=.3); there=False
        for i in range(12):
            if re.search(pat.strip('^'),focused()): there=True; break
            key(20,wait=.5)
        if not there: say('no such field',pat,focused()); continue
        key(23,wait=2); sh(f"input text '{text}'"); time.sleep(2)
        if not done: return True
        key(66,wait=1)
        if b'mInputShown=true' in adb('shell','dumpsys input_method',out=True): key(4)
        if text in texts(still_dump()): return True
        snap(f'typed-{t}')
    say('not typed',pat); return False
def adding():
    # Settings, Playlists, Add: the ways to add one
    goto(SET); key(*[19]*15,wait=.3); to('^Плейлисты и EPG','^Плейлисты'); key(23,wait=4)
    for i in range(4):
        if see('^Ввести здесь',4): return True
        press('^Добавить (источник|плейлист)',8); see('^Ввести здесь',4) or key(23,wait=3)
    snap('names-lost'); return False
def imported(tag):
    snap(tag+'-form'); r=press('^Начать импорт',25); time.sleep(12); snap(tag+'-after'); c=pull(); n=[x[0] for x in c.execute('select name from sources order by id')]; c.close(); say(tag,'started',r,'playlists',n); return n
def admin25():
    # the system's own window for the sleep timer: nothing English of ours in it while the TV speaks German
    fresh(U+'pl.m3u'); put('owntv_locale','<string name="ui_language">de</string>'); start(); r=sh(f"am start -a android.app.action.ADD_DEVICE_ADMIN --ecn android.app.extra.DEVICE_ADMIN '{P}/tv.own.owntv.player.ScreenOff\\$Admin'"); time.sleep(5); t=texts(snap('admin')); say(r); ok('the window names the app and says nothing in English of ours','SkMate' in t and 'leep timer' not in t and 'Used only' not in t,t[:500]); key(4,wait=2)
    sh('am start -a android.settings.SECURITY_SETTINGS'); sh('am start -n com.android.settings/.Settings\\$DeviceAdminSettingsActivity'); time.sleep(5); t=texts(snap('admin-list')); say('list',t[:300]); key(3)
def names25():
    # chat 5676: a name for every new playlist, and which playlist a channel is from
    e=lambda l,b,g: '\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="{g if i%2 else "Новости"}",{l}-канал {i}\n{U}live/{b+i}.ts' for i in range(8)])+'\n'
    for f,l,b,g in (('n1','А',0,'Первая'),('n2','Б',100,'Вторая'),('n3','В',200,'Третья'),('n4','Г',300,'Четвёртая')): open(f'w/{f}.m3u','w',encoding='utf8').write(e(l,b,g))
    fresh(U+'n1.m3u'); sh(f'pm grant {P} android.permission.READ_EXTERNAL_STORAGE; pm grant {P} android.permission.WRITE_EXTERNAL_STORAGE'); adb('push','w/n3.m3u','/sdcard/Download/Спорт.m3u'); held(); key(4,wait=2)
    a=adding(); press('^Ввести здесь',10); t=typed('^URL-адрес',U+'n2.m3u'); time.sleep(4); r=still_dump(); f=find(r,'^Название'); ok('a new playlist: there is a field for its name',a and t and f is not None,texts(r)[:400]); ok('and it shows the free name','Мой плейлист 2' in texts(r)); n=imported('names-empty'); ok('left empty: a number is added',n==['Мой плейлист','Мой плейлист 2'],n)
    adding(); press('^Ввести здесь',10); n=None
    for i in range(14):
        n=find(still_dump(),'^Спорт.m3u')
        if n is not None: break
        key(20,wait=.8)
    if n is not None: tap(n); see('^Начать импорт',4) or key(23,wait=3)
    n=imported('names-file'); ok('a file gives its own name',n[2:]==['Спорт'],n)
    adding(); press('^Ввести здесь',10); typed('^URL-адрес',U+'n4.m3u',False); ctrl(30); ctrl(45); key(4,4,wait=2)
    for i in range(3):
        if see('^Из буфера',4): break
        key(4,wait=2)
    press('^Из буфера',8); time.sleep(4); r=snap('names-clip'); t=texts(r); ok('the clipboard opens the form with the address in it','n4.m3u' in t and 'Название' in t,t[:400])
    if 'Название' in t: typed('^Название','Dacha')
    n=imported('names-clip'); ok('the clipboard: named by hand',n[3:]==['Dacha'],n)
    long('default_source_id',-1); start(); got=''
    for i in range(6): got+=texts(snap(f'names-all-{i}') if i<3 else still_dump()); key(*[20]*6,wait=.2)
    ok('all channels: each row says its playlist',all(x in got for x in ('Мой плейлист 2','Спорт','Dacha')),got[:500])
    if category('Четвёртая'): t=texts(snap('names-one')); ok('a group of one playlist says nothing more','Г-канал' in t and 'Dacha' not in t,t[:300])
    store('live_keys','OK=CHANNEL_LIST'); start(); category('Новости'); key(20,wait=1); key(23,wait=5); key(23,wait=7); key(23,wait=4); t=texts(snap('names-player')); say('player',t[:300]); store('live_keys','')
def bring():
    F=f'{D}/no_backup/engine/vlc-3.7.7-1-x86_64'; sh(f'mkdir -p {F}'); [adb('push',f'vlc/{x}',f'{F}/{x}') for x in ('libvlc.so','libvlcjni.so')]; own(f'{D}/no_backup'); sh(f'chmod 700 {D}/no_backup {D}/no_backup/engine {F}; chmod 400 {F}/*')
def trans25():
    # from the list to the full picture and back, again and again: how long the place of the picture stays black
    say('memory',sh('grep MemTotal /proc/meminfo'),'cores',sh('nproc'),sh(f'dumpsys package {P} | grep -m1 versionName')); 
    # fifteen minutes without the seam of the minute-long pieces: at the seam the stream itself breaks off
    for i in range(4): subprocess.run(['ffmpeg','-loglevel','error','-y','-stream_loop','14','-i',f'c{i}.ts','-c','copy','-f','mpegts',f'x{i}.ts'],cwd='w'); os.replace(f'w/x{i}.ts',f'w/c{i}.ts')
    subprocess.run(['pkill','-f','server.py']); time.sleep(2); subprocess.Popen('LEN=900 nohup python3 server.py >> srv.log 2>&1 &',shell=True,cwd='w'); time.sleep(3)
    fresh(U+'pl.m3u'); bring()
    for choice in ('VLC','SYSTEM'):
        player(choice); full(); time.sleep(6); l=tolist(); time.sleep(5); snap('trans-'+choice); ok(choice+': on the list',l); q=sh('ps -A | grep '+P).split(); say(choice,'libvlc in the memory',sh(f'grep -c libvlc.so /proc/{q[1]}/maps') if len(q)>1 else '-')
        o=grab(lambda: time.sleep(5),8); m=np.zeros(o[0][1].shape[:2],np.uint8)
        for (_,a),(_,b) in zip(o,o[1:]): m|=(cv2.absdiff(a,b).max(axis=2)>24).astype(np.uint8)
        y,x=np.where(cv2.erode(m,np.ones((3,3),np.uint8))); R=(x.min(),y.min(),x.max(),y.max()) if len(x) else (640,60,1280,420); say(choice,'the window',R,'frames',len(o))
        ok(choice+': the window beside the list moves',len(x)>2000,len(x)); at=[]
        def go25():
            for i in range(5): at.append(time.time()); key(23,wait=8); at.append(time.time()); key(4,wait=4)
        o=grab(go25,90); runs=[]; cur=None
        for i,(t,im) in enumerate(o):
            g=im[R[1]:R[3],R[0]:R[2]].max(axis=2); d=(g<30).mean()>.9
            if d and cur is None: cur=t; cv2.imwrite(f'out/trans-{choice}-dark{len(runs)}.jpg',cv2.resize(im,(640,360)))
            if not d and cur is not None: runs.append(round(t-cur)); cur=None
        if cur is not None: runs.append(round(o[-1][0]-cur))
        for k in range(12): i=min(range(len(o)),key=lambda j: abs(o[j][0]-(2000+k*6200+2500))); cv2.imwrite(f'out/trans-{choice}-{k:02d}.jpg',cv2.resize(o[i][1],(480,270)))
        say(choice,'frames',len(o),'black, ms',runs,'altogether',sum(runs)); ok(choice+': never black for half a second',max(runs or [0])<500,runs)
        if 'old' in sys.argv: say('old build')
def six():
    # Android 6, a television from the first start on
    say('system',sh('getprop ro.build.version.release'),sh('getprop ro.build.version.sdk'),sh('getprop ro.product.cpu.abilist'),sh(f'dumpsys package {P} | grep -E "versionName|targetSdk" | head -2'),'web view',sh('dumpsys package com.google.android.webview com.android.webview | grep versionName'))
    sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); home(); snap('six-first'); ok('the first start',alive())
    fresh(U+'pl.m3u'); start(); snap('six-list'); ok('the playlist is in, the channels are there',onlist())
    # libVLC comes from GitHub by itself, over https
    e=''
    for i in range(24):
        e=sh(f'ls -l {D}/no_backup/engine/* 2>&1'); 
        if 'libvlcjni.so' in e: break
        time.sleep(10)
    say('engine after',i*10,'s',e); ok('VLC has come over https','libvlcjni.so' in e)
    for choice in ('VLC','SYSTEM'):
        player(choice); say(choice,'saved',sh(f'ls -l {D}/shared_prefs/live_player.xml; cat {D}/shared_prefs/live_player.xml').replace('\n',' ')); adb('logcat','-c'); m=len(srv()); full(); time.sleep(4); o=opens(m); shot('six-'+choice); a=moving(); l=sh(f'logcat -d | grep -aoE "libVLC is not here|would not load[^\\n]*|-> (vlc|exo)[^\\n]*|ExoPlayerImpl: Init|core/libvlc|VLC-std|VLC media" | sort | uniq -c'); say(choice,'journal',l,sh('logcat -d | grep -aE "tune .* -> |engine" | cut -c1-200 | tail -8'),sh(f'cat {D}/shared_prefs/live_player.xml').replace('\n',' ')); ok(choice+': it is this player',('-> vlc' in l)==(choice=='VLC'),l); ok(choice+': a channel plays full screen',bool(o) and a and not listed(),o[-1:])
        m=len(srv()); key(166,wait=8); ok(choice+': the next channel plays',bool(opens(m)) and moving(),opens(m)[-1:]); key(23,wait=2); snap(f'six-{choice}-panel'); key(4,4,wait=3); ok(choice+': Back leads to the list',on() and onlist())
        q=sh(f'cat /proc/$(pidof {P})/maps | grep -c libvlc.so'); say(choice,'libvlc in the memory',q); journal(choice)
    m=len(srv()); full(); key(3,wait=6); home(); snap('six-again'); ok('back from the home screen it is alive',alive())
    start(); goto(SET); snap('six-settings'); ok('the settings open',alive() and re.search(SET,texts(still_dump())) is not None); journal('settings')
    for page,word in ((-3,''),(1,''),(2,'')): start(); away(page); snap(f'six-page{page}'); ok(f'page {page} opens',alive())
def sixrest():
    fresh(U+'rich.m3u'); start(); ok('the playlist is in',onlist())
    if not onlist(): snap('six-lost'); return
    time.sleep(40)
    calm(60); start(); snap('six-guide-list'); key(20,20,wait=1); key(22,wait=6); r=still_dump(); t=times(r); snap('six-guide'); ok('the guide has its times',len(t)>4,len(t),[x[4] for x in t][:8])
    for tag,word in (('de','Ihre Sender'),('ar','قنواتك'),('zh-CN','您的频道'),('pl','Twoje kana'),('ru','Ваши каналы')):
        put('owntv_locale',f'<string name="ui_language">{tag}</string>'); start(); t=texts(still_dump()); shot('six-lang-'+tag); ok(f'the words in {tag}',word in t,t[:100])
    # an address with a Let's Encrypt certificate: the answer is no playlist, but the connection is made
    r=subprocess.run(['python3','.github/tv/drive.py','https://valid-isrgrootx1.letsencrypt.org/'],capture_output=True,text=True); sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); adb('logcat','-c'); home(); subprocess.run(['python3','.github/tv/drive.py','https://valid-isrgrootx1.letsencrypt.org/','stop'],capture_output=True,text=True); r=still_dump(); n=find(r,'^Начать импорт') if r is not None else None
    if n is not None: tap(n); time.sleep(12)
    t=texts(still_dump()); snap('six-https'); l=sh("logcat -d | grep -aiE 'CertPath|SSLHandshake|Trust anchor|certificate' | head -5"); say('https',t[:300],'|',l); ok('https: the certificate is taken',n is not None and not l and not re.search('ертификат',t))
    fresh(U+'pl.m3u'); adb('logcat','-c'); store('design','DRM'); start(); time.sleep(14); snap('six-lite'); key(23,wait=8); snap('six-lite-ok'); key(23,wait=8); snap('six-lite-play'); say('lite',sh("logcat -d | grep -aE 'chromium|Drm|WebView' | cut -c1-220 | tail -25")); ok('lite: the app is there',alive() and on()); journal('lite'); store('design','SKMATE'); start(); ok('after Lite the usual look is back',onlist()); snap('six-after-lite')
    for i in range(3): start(); ok(f'start {i+1}: the channels are there',onlist())
    say('memory',sh(f'dumpsys meminfo {P} | grep -E "TOTAL|Native Heap|Dalvik Heap" | head -4')); journal('end')
def diz25():
    # the first start asks for the design; then the same choice in the settings, a row of its own
    from drive import ORDER
    sh(f'pm clear {P}'); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True); start(); t=''
    for i in range(14):
        r=still_dump(); t=texts(r); say('at',t[:160])
        if 'Какой дизайн' in t: break
        n=next((x for x in (find(r,p,24) for p in ORDER) if x is not None),None); tap(n) if n is not None else key(23,wait=3)
    snap('diz-step'); ok('the design is asked',all(x in t for x in ('Какой дизайн','Обычная версия','Lite версия')),t[:300]); ok('the usual one has the focus','Обычная' in focused(),focused())
    key(22,wait=2); snap('diz-right'); ok('right: Lite','Lite' in focused(),focused()); key(23,wait=4); t=texts(snap('diz-next')); ok('OK goes on','Какой дизайн' not in t,t[:200])
    key(4,wait=3); t=texts(snap('diz-back')); ok('Back returns to the design',"Какой дизайн" in t,t[:200]); ok('and Lite is remembered','Lite' in focused(),focused()); key(23,wait=4)
    w=subprocess.run(['python3','.github/tv/drive.py',U+'pl.m3u'],capture_output=True,text=True); say('walk',w.returncode,w.stdout[-300:]); time.sleep(10); snap('diz-lite-in')
    fresh(U+'pl.m3u'); goto(SET); key(*[19]*15,wait=.3); snap('diz-settings'); r=to('^Дизайн'); snap('diz-row'); ok('settings: a row for the design',r); key(23,wait=4); t=texts(snap('diz-page')); ok('its page has both','Обычная версия' in t and 'Lite версия' in t,t[:300])
    key(4,wait=2); key(*[20]*20,wait=.2); snap('diz-settings-end')
def hide25():
    # hidden, a category gives its place to the next one: the cursor and the open list both
    g=['Армения','Молдова','Россия','Узбекистан','Франция']; open('w/h.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="{x}",{x} {i}\n{U}live/{k*20+i}.ts\n' for k,x in enumerate(g) for i in range(8)))
    fresh(U+'h.m3u'); start(); answer(); snap('hide-start')
    def menu(name):
        n=None
        for i in range(4):
            key(21,wait=2); r=still_dump(); n=find(r,'^'+name+'([|]|$)')
            if n is not None: break
        if n is None: say('no',name,texts(r)[:300]); return False
        for i in range(8):
            f=focused()
            if f.startswith(name): break
            if re.match(r'\d+ ',f) or not f: key(21,wait=2); continue
            y=[(lambda q:q and (q[1]+q[3])//2)(box(find(still_dump(),'^'+z+'([|]|$)'))) if find(still_dump(),'^'+z+'([|]|$)') is not None else None for z in (name,f.split(' ')[0])]
            key(20 if None in y or y[0]>y[1] else 19,wait=1)
        say('on',focused()); held(); r=snap('hide-menu-'+name); n=find(r,'^Скрыть')
        if n is None: return False
        key(20,wait=1); f=focused(); say('second line',f); key(23,wait=4); return f.startswith('Скрыть')
    for name,nxt in (('Молдова','Россия'),('Россия','Узбекистан'),('Франция','Узбекистан')):
        m=menu(name); f=focused(); t=texts(snap('hide-after-'+name)); ok(f'{name} hidden: the cursor on {nxt}',m and f.startswith(nxt),f[:120]); key(4,wait=3); t=texts(snap('hide-list-'+name)); ok(f'and the list is of {nxt}',nxt+' 0' in t,t[:200])
# --- a phone, 2.9.25
def gone(): sh(f'am start -a android.intent.action.MAIN -c android.intent.category.HOME'); time.sleep(4)
def hidem(): 
    g=['Армения','Молдова','Россия','Узбекистан','Франция']; open('w/h.m3u','w',encoding='utf8').write('#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="{x}",{x} {i}\n{U}live/{k*20+i}.ts\n' for k,x in enumerate(g) for i in range(18)))
def phone(url,size='1080x2400',dens=420):
    fresh(url); sh(f'am force-stop {P}; rm -f {D}/shared_prefs/device_mode.xml; wm size {size}; wm density {dens}; settings put system accelerometer_rotation 0; settings put system user_rotation 0'); time.sleep(5); front(); answer()
def see1(pat,scroll=6,least=12):
    for i in range(scroll+1):
        r=still_dump(); n=None if r is None else find(r,pat,least)
        if n is not None: return n
        if i<scroll: sh('input swipe 540 1700 540 900 400'); time.sleep(2)
def go(pat,tag=None,scroll=0,wait=2):
    n=see1(pat,scroll)
    if n is None: say('  not seen:',pat,texts(still_dump())[:300]); return False
    tap(n); time.sleep(wait); tag and snap(tag); return True
def longtap(pat,scroll=0):
    n=see1(pat,scroll)
    if n is None: say('  not seen:',pat); return False
    b=box(n); x,y=(b[0]+b[2])//2,(b[1]+b[3])//2; sh(f'input swipe {x} {y} {x} {y} 900'); time.sleep(3); return True
def raws(tag):
    b=adb('exec-out','screencap -p',out=True); i=cv2.imdecode(np.frombuffer(b,np.uint8),1)
    if i is not None: k=960/max(i.shape[:2]); cv2.imwrite(f'out/f-{tag}.jpg',cv2.resize(i,None,fx=k,fy=k,interpolation=cv2.INTER_AREA),[1,82])
def drag(tag,a,b,ms=2600,at=(.35,.7)):
    pr=subprocess.Popen(['adb','shell',f'input swipe {a[0]} {a[1]} {b[0]} {b[1]} {ms}']); t=time.time()
    for i,x in enumerate(at): time.sleep(max(0,ms/1000*x-(time.time()-t))); raws(f'{tag}-{i}')
    pr.wait(); time.sleep(2)
def tab(name): return go(f'(^|[|]){name}',wait=3)
def telcat25():
    hidem(); phone(U+'h.m3u'); snap('cat-main'); ok('phone: it opens',alive())
    r=still_dump(); say('all',texts(r)[:900]); 
    if go(r'[|]Категории|^Категории',wait=3): snap('cat-page')
    else: ok('the categories open',False)
    for name,nxt in (('Молдова','Россия'),):
        m=longtap('^'+name); snap('cat-menu'); m=m and go('^Скрыть',wait=3); r=snap('cat-hidden'); ok(f'phone: {name} is hidden',m and find(r,'^'+name) is None,texts(r)[:200])
    if longtap('^Узбекистан'): go('^Переименовать','cat-rename'); key(123); sh('input text XX'); time.sleep(1); raws('cat-rename-typed'); sh('input tap 540 2056'); time.sleep(4); r=snap('cat-renamed'); ok('phone: renamed',find(r,'XX') is not None,texts(r)[:200])
    if longtap('^Франция'): go('^Взрослая категория','cat-adult'); longtap('^Франция') and snap('cat-adult-menu'); key(4,wait=2)
    key(4,wait=3); snap('cat-after'); sh(f'am force-stop {P}'); time.sleep(2); front(); go(r'[|]Категории|^Категории',wait=3); r=snap('cat-restart'); ok('phone: it is kept after a restart',find(r,'^Молдова') is None and find(r,'XX') is not None,texts(r)[:200]); key(4,wait=3)
    tab('Поиск'); snap('cat-search'); sh('input text 5'); time.sleep(4); snap('cat-search-5'); key(4,wait=2); key(4,wait=2); ok('alive',alive()); journal('telcat')
def telset25():
    hidem(); phone(U+'h.m3u'); tab('Настройки'); snap('set-0'); 
    for i in range(6): sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(f'set-{i+1}')
    def top():
        for i in range(4): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
    def page(pat,tag,do=()):
        top()
        if not go(pat,scroll=8): ok('opens '+tag,False); return
        snap(tag); 
        for q in do: go(q,scroll=3); snap(tag+'-'+str(do.index(q)))
        sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(tag+'-low'); key(4,wait=2); ok(tag+': still alive',alive())
    page('^Теги[|]','set-tags',('^Большой','^Мягкие углы','^Обводка')); page('^Нижняя панель','set-bar'); page('^Анимации и вибрация','set-motion',('^Вибрация касаний',)); ok('alive',alive()); journal('telset')
def telpin25():
    hidem(); phone(U+'h.m3u'); tab('Настройки')
    def top():
        for i in range(4): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
    def page(pat,tag,do=()):
        top()
        if not go(pat,scroll=8): ok('opens '+tag,False); return
        snap(tag); 
        for q in do: go(q,scroll=3); snap(tag+'-'+str(do.index(q)))
        sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(tag+'-low'); key(4,wait=2); ok(tag+': still alive',alive())
    top(); go('^Когда выхожу',scroll=8); snap('set-leave'); key(4,wait=2)
    top(); see1('^Взрослые каналы по PIN',8); sh('input swipe 540 1700 540 1100 600'); time.sleep(2); snap('set-adult-0'); go('^Взрослые каналы по PIN',scroll=2); snap('set-adult'); sh('input text 1234'); time.sleep(2); raws('set-adult-1'); sh('input tap 540 2056'); time.sleep(3); raws('set-adult-1b'); sh('input text 1234'); time.sleep(2); sh('input tap 540 2056'); time.sleep(4); ok('the PIN is on',see1('Сменить PIN|Изменить PIN',1) is not None); snap('set-adult-2'); key(4,wait=2); ok('alive',alive()); journal('telpin')
def telthm25():
    hidem(); phone(U+'h.m3u'); tab('Настройки')
    def top():
        for i in range(4): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
    def page(pat,tag,do=()):
        top()
        if not go(pat,scroll=8): ok('opens '+tag,False); return
        snap(tag); 
        for q in do: go(q,scroll=3); snap(tag+'-'+str(do.index(q)))
        sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(tag+'-low'); key(4,wait=2); ok(tag+': still alive',alive())
    top(); go('^Тема[|]',scroll=8); go('^Светлая',wait=3); snap('set-light'); tab('Каналы'); snap('set-light-list'); tab('Записи'); snap('set-light-rec'); ok('alive',alive()); journal('telset')
def seamless():
    for i in range(4): subprocess.run(['ffmpeg','-loglevel','error','-y','-stream_loop','14','-i',f'c{i}.ts','-c','copy','-f','mpegts',f'x{i}.ts'],cwd='w'); os.replace(f'w/x{i}.ts',f'w/c{i}.ts')
    subprocess.run(['pkill','-f','server.py']); time.sleep(2); subprocess.Popen('LEN=900 nohup python3 server.py >> srv.log 2>&1 &',shell=True,cwd='w'); time.sleep(3)
def telplay25():
    seamless()
    phone(U+'pl.m3u'); m=len(srv()); n=see1(NAMES); tap(n); time.sleep(9); snap('pl-open'); ok('phone: a channel plays',bool(opens(m)) and any(moving() for i in range(3)),opens(m)[-1:])
    drag('pl-down',(540,400),(540,1700)); time.sleep(2); snap('pl-mini'); ok('mini: it goes on',moving(.0001)); 
    r=still_dump(); n=find(r,NAMES); snap('pl-mini-2'); b=[x for x in r.iter('node') if re.search(NAMES,label(x))]; tap(b[-1]) if b else None; time.sleep(3); snap('pl-up'); 
    sh('input tap 540 400'); time.sleep(1); raws('pl-buttons'); go('[|]Ещё','pl-more') ; key(4,wait=2); sh('input tap 540 400'); time.sleep(1)
    sh('settings put system user_rotation 1'); time.sleep(6); snap('pl-side'); sh('input tap 1200 540'); time.sleep(1); raws('pl-side-buttons'); ok('on its side it goes on',alive() and any(moving(.0005) for i in range(3))); sh('settings put system user_rotation 0'); time.sleep(5); snap('pl-back')
    drag('pl-close',(540,400),(540,1700),900,(.5,)); snap('pl-mini-3')
    if longtap(NAMES): snap('pl-menu'); go('^Обзор|^О передаче|^Описание|^Подробно','pl-about',wait=3); key(4,wait=2); key(4,wait=2)
    if longtap(NAMES): go('^Добавить в избранное',wait=0); raws('pl-heart'); time.sleep(3); snap('pl-heart-after')
    ok('alive',alive()); journal('telplay')
def telrec25():
    seamless()
    phone(U+'pl.m3u')
    if longtap(NAMES): m=go('^Записать',wait=8); snap('pl-rec'); ok('phone: the recording starts',m,'')
    time.sleep(15)
    if longtap(NAMES): raws('pl-rec-on'); sh('input tap 400 1945'); time.sleep(6); raws('pl-rec-off')
    if not tab('Записи'): tab('Настройки'); go('^Записи',scroll=8)
    snap('pl-recs'); 
    sh('input tap 976 790'); time.sleep(3); snap('pl-rec-menu')
    if True: go('^Сохранить в галерею',wait=2); snap('pl-gal'); answer(); time.sleep(8); snap('pl-gal-2'); say('gallery',sh('ls -lR /sdcard/Movies /sdcard/DCIM | tail -12'),sh('content query --uri content://media/external/video/media --projection _data:_size:duration')); 
    sh('input tap 976 790'); time.sleep(3); snap('pl-rec-menu-2')
    if True: go('^Сохранить без звука',wait=10); snap('pl-silent'); q=sh('content query --uri content://media/external/video/media --projection _data:_size:duration'); say('gallery',q); ok('phone: two files in the gallery',q.count('_data')>=2,q)
    ok('alive',alive()); journal('telrec')
def telaway25():
    seamless()
    phone(U+'pl.m3u')
    def play(): front(); n=see1(NAMES); tap(n); time.sleep(8)
    def choose(w):
        key(4,wait=3)
        tab('Настройки'); 
        for i in range(4): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
        go('^Когда выхожу',scroll=8); go('^'+w,wait=3); answer(); key(4,wait=1) if 'Когда выхожу' not in texts(still_dump()) else None; tab('Каналы'); time.sleep(2)
    def state(tag): say(tag,'session',sh('dumpsys media_session | grep -aE "package=|state=PlaybackState|description=" | head -8').replace('\n',' ; ')); say(tag,'notices',sh(f'dumpsys notification --noredact | grep -aE "pkg={P}|android.title|android.text|MediaStyle" | head -12').replace('\n',' ; ')); say(tag,'services',sh(f'dumpsys activity services {P} | grep -aE "ServiceRecord|isForeground" | head -8').replace('\n',' ; ')); say(tag,'pinned',sh('dumpsys activity activities | grep -aiE "pinned|PictureInPicture" | head -5').replace('\n',' ; '))
    def bytes_(): 
        a=[l for l in srv() if ' open ' in l]; return len(a)
    play(); gone(); snap('aw-stop'); state('stop'); ok('by default it stops','isForeground=true' not in sh(f'dumpsys activity services {P}'))
    front(); choose('Только звук'); play(); gone(); snap('aw-sound'); state('sound'); ok('the sound goes on in a service','isForeground=true' in sh(f'dumpsys activity services {P}')); sh('cmd statusbar expand-notifications'); time.sleep(3); snap('aw-shade'); n=see1('[|]Пауза|^Пауза|[|]Pause',0)
    if n is not None: tap(n); state('paused'); snap('aw-paused')
    n=see1('Следующий',0); m=len(srv()); n is not None and tap(n); time.sleep(6); ok('the next channel from the shade',bool(opens(m)),opens(m)[-1:]); snap('aw-next'); time.sleep(35); st=sh('dumpsys media_session | grep -A12 "package=uz.skmate.iptv" | grep -a state='); say('after 40s',st); ok('the sound of the next channel goes on','state=3' in st,st[:200]); sh('cmd statusbar collapse'); time.sleep(2)
    key(26,wait=4); key(26,wait=4); snap('aw-lock'); key(82,wait=3); front(); snap('aw-back'); ok('back: the picture is there',alive() and any(moving() for i in range(3)))
    choose('Картинка в картинке'); play(); gone(); time.sleep(3); snap('aw-pip'); state('pip'); ok('the small window plays',any(moving(.0002) for i in range(3))); front(); snap('aw-pip-back'); ok('back from the small window',alive()); journal('telaway')
def tellang25():
    hidem(); phone(U+'h.m3u')
    for tag in ('uz','tg','kk','ky'):
        put('owntv_locale',f'<string name="ui_language">{tag}</string>'); front(); r=snap('la-'+tag); b=[x for x in r.iter('node') if box(x)[1]>2150 and label(x)!='|'] if r is not None else []; say(tag,[label(x) for x in b])
        n=b[-1] if b else None
        if n is not None: tap(n); snap(f'la-{tag}-set'); sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(f'la-{tag}-set-2')
    sh('wm size 2560x1600; wm density 320'); put('owntv_locale','<string name="ui_language">ru</string>'); front(); snap('la-tablet'); r=still_dump(); n=find(r,'Настройки'); n is not None and tap(n); snap('la-tablet-set'); go(r'(^|[|])Каналы'); go('^Россия 1',wait=9); snap('la-tablet-play'); ok('alive',alive()); journal('tellang')
# --- the chat of 28.12, on a television
def held1():
    held(); return dump() or dump()
def onrow():
    # the first arrow after a tap only ends the touch mode
    for i in range(8):
        if re.match(r'\d+ ',focused()): return
        key(20,wait=1)
def docked():
    # the small window at the corner: colours there, the list beside it
    i=picture(); a=i[780:1000:3,1420:1860:3].astype(int); return round(float((a.max(2)-a.min(2)).mean()),1)
def men26():
    fresh(U+'pl.m3u'); start(); onrow(); r=held1(); snap('men-0'); f=focused(); ok('the menu of a channel: Watch has the cursor',f.startswith('Смотреть'),f[:120]); key(20,wait=1); g=focused(); ok('favourite is the second line','избранн' in g,g[:120]); snap('men-1')
    key(19,wait=1); m=len(srv()); key(23,wait=9); o=opens(m); snap('men-watch'); ok('OK on it: the channel is on, the list is away',bool(o) and not onlist(),o); fav=pull().execute('select count(*) from favorites').fetchone(); ok('and it is not a favourite',fav==(0,),fav)
    def bymenu(tag):
        start(); onrow(); held1(); g=''
        for i in range(12):
            g=focused()
            if g.startswith('Мини-плеер'): break
            key(20,wait=.5)
        snap(tag+'-menu'); ok(tag+': the mini player is in the menu',g.startswith('Мини-плеер'),g[:100]); m=len(srv()); key(23,wait=10); snap(tag+'-on'); c=docked(); ok(tag+': the small picture is on, the list beside it',c>40 and onlist(),c,opens(m)); return c
    bymenu('men-mini'); key(20,20,wait=1); snap('men-mini-moved')
    store('mini_player_style','OFF'); bymenu('men-off')
    full(); key(23,wait=2); shot('men-hud'); time.sleep(12); key(23,wait=1); key(22,22,wait=.4); shot('men-hud-mini'); key(23,wait=6); snap('men-hud-on'); c=docked(); ok('player: OK, right, right, OK docks it',c>40 and onlist(),c)
    # the zoom
    full(); store('live_keys','OK=ASPECT'); full(); key(23,wait=3); t=texts(snap('men-zoom')); ok('135% is among the zooms','135%' in t,t[:400])
    for i in range(9):
        if '135%' in focused(): break
        key(20,wait=.5)
    a=picture(); key(23,wait=2); key(4,wait=2); time.sleep(5); b=picture(); cv2.imwrite(OUT+'/men-zoom-on.jpg',cv2.resize(b,(960,540))); store('live_keys','')
def pls26():
    g=['Новости','Спорт','Кино']; e=lambda l,b: '\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="{g[i%3] if l!="Б" or i%3 else "Только Б"}",{l}-канал {i}\n{U}live/{b+i}.ts' for i in range(18)])+'\n'
    open('w/a.m3u','w',encoding='utf8').write(e('А',0)); open('w/b.m3u','w',encoding='utf8').write(e('Б',100)); fresh(U+'a.m3u'); start(); key(20,19); key(21,wait=3); t=texts(snap('pls-one')); ok('one playlist: no line for it','Плейлист' not in t and 'Все плейлисты' not in t,t[:300])
    ids=add(('Плейлист Б',U+'b.m3u',1,1)); long('default_source_id',-1); start(); key(20,19); a=seen(18); ok('all together: channels of both',only(a,'АБ'),len(a)); key(*[19]*20,wait=.05); key(21,wait=3); r=snap('pls-all'); t=texts(r); f=focused(); say('cursor',f)
    ok('all: every playlist is a line',all(x in t for x in ('Плейлист А','Плейлист Б','Все плейлисты')),t[:400])
    def line(name):
        for d in (19,20):
            for i in range(16):
                f=focused()
                if f.startswith(name): return True
                key(d,wait=.4)
        say('no line',name,focused()); return False
    for name,l in (('Плейлист Б','Б'),('Плейлист А','А'),('Все плейлисты','АБ')):
        start(); onrow(); key(21,wait=3); x=line(name); key(23,wait=4); f=focused(); t=texts(snap('pls-open-'+l)); ok(f'{name}: its channels are there at once','Здесь нет каналов' not in t,t[:200]); ok(f'{name}: opened, the cursor stays on it',x and f.startswith(name),f[:100]); ok(f'{name}: groups of its own',('Только Б' in t)==('Б' in l),t[:400])
        key(23,wait=2); t=texts(snap('pls-fold-'+l)); ok(f'{name}: folded','Новости' not in t and 'Спорт' not in t,t[:300]); key(23,wait=2); key(22,wait=3); onrow(); key(*[19]*20,wait=.05); key(20,wait=1); b=seen(18); ok(f'{name}: its channels',only(b,l),len(b),sorted(b)[:3])
    # a group both of them have, carried down (5778)
    long('default_source_id',-1); start(); onrow(); key(21,wait=3); line('Новости'); held1(); snap('pls-move-menu')
    for i in range(8):
        if focused().startswith('Переместить'): break
        key(20,wait=.5)
    key(23,wait=3); key(20,wait=1); snap('pls-move-down'); key(23,wait=1)
    for i in range(8):
        if re.match('Отмена|Сохранить',focused()): break
        key(20,wait=.5)
    if focused().startswith('Отмена'): key(22,wait=1)
    say('on',focused()); key(23,wait=4); r=snap('pls-moved'); t=texts(r); t=t[t.find('Группы'):]; ok('a group of two playlists moved down stays there',0<t.find('Только Б')<t.find('Новости'),t[:300]); start(); onrow(); key(21,wait=3); t=texts(snap('pls-moved-restart')); t=t[t.find('Группы'):]; ok('and after a restart',0<t.find('Только Б')<t.find('Новости'),t[:300])
def med26():
    x=[f'#EXTINF:-1 group-title="Фильмы | Папка {k}" tvg-logo="{U}p{k%4}.png",Фильм {k}-{i} (20{10+i})\n{U}movie/{k*10+i}.mp4' for k in range(40) for i in range(3)]+[f'#EXTINF:-1 group-title="Сериалы",Кухня S01E{i:02d}\n{U}movie/{900+i}.mp4' for i in range(1,9)]+[f'#EXTINF:-1 group-title="Кино",Метод 1x{i:02d}\n{U}movie/{950+i}.mp4' for i in range(1,5)]
    for k in range(4): cv2.imwrite(f'w/p{k}.png',np.full((600,400,3),((60*k+40),120,220-50*k),np.uint8))
    open('w/med.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+x)+'\n'); fresh(U+'med.m3u',2,'med'); r=count(); ok('films and series of one playlist: each in its own place',r['channels']==0 and r['movies']==120 and r['series']==2 and r['episodes']==12,r)
    ok('films open',goto('Фильмы')); time.sleep(3); key(22,wait=1)
    def gap(tag):
        r=still_dump(); f=[box(n) for n in r.iter('node') if n.get('focused')=='true']; i=picture(); y=bands(i,100,1700,95,1075); top=int(y[0])+95 if len(y) else 0; cv2.imwrite(f'{OUT}/{tag}.jpg',cv2.resize(i,(960,540)),[1,80]); say(tag,'first picture at',top,'cursor',f[-1:],focused()[:60]); return top,f[-1] if f else None
    a=gap('med-0'); T=a[0]; bad=[]
    for i in range(1,8):
        key(20,wait=2); g=gap(f'med-down{i}'); (abs(g[0]-T)>12 or not g[1] or g[1][3]>1080) and bad.append((i,g))
    for i in range(1,8):
        key(19,wait=2); g=gap(f'med-up{i}'); (abs(g[0]-T)>12) and bad.append((-i,g))
    ok('folders: whole rows from the top wherever the cursor goes',not bad,T,bad); key(23,wait=5); snap('med-titles'); goto('Сериалы'); snap('med-series')
    # the other look of the library
    store('vod_layout','SEPARATE'); goto('Фильмы'); time.sleep(3); key(22,22,wait=1); key(21,21,wait=1); key(19,wait=1); say('on',focused()); key(23,wait=3); key(22,22,wait=1); [(gap(f'med-sep{i}'),key(20,wait=1.5)) for i in range(5)]; [(key(19,wait=1.5),gap(f'med-sepup{i}')) for i in range(3)]; store('vod_layout','CINEMATIC')
def lite26():
    g=['Новости','Спорт','Кино','Детские']; e=lambda l,b: '\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="{g[i%4]}",{l}-канал {i}\n{U}live/{b+i}.ts' for i in range(24)])+'\n'
    open('w/a.m3u','w',encoding='utf8').write(e('А',0)); open('w/b.m3u','w',encoding='utf8').write(e('Б',100)); fresh(U+'a.m3u'); add(('Плейлист Б',U+'b.m3u',1,1)); long('default_source_id',-1); store('drm_prefs',json.dumps({'keys':{'blue':'categories'}})); store('design','DRM'); start(); time.sleep(12); snap('lt-0')
    m=len(srv()); held(); shot('lt-menu'); key(23,wait=9); o=opens(m); shot('lt-watch'); ok('Lite: the first line of the menu opens the channel',bool(o),o); ok('and it is no favourite',pull().execute('select count(*) from favorites').fetchone()==(0,)); start(); time.sleep(12)
    key(23,wait=9); key(23,wait=4); shot('lt-list'); held(); key(*[20]*4,wait=.6); shot('lt-mini-line'); key(23,wait=3); shot('lt-mini-on'); key(4,wait=3); shot('lt-mini-list'); start(); time.sleep(12); key(23,wait=9); key(23,wait=5); shot('lt-mini-restart')
    # a category carried down, both playlists have it
    start(); time.sleep(20); key(23,wait=4); shot('lt-list-again'); key(21,wait=3); shot('lt-cats'); key(20,wait=1); held(); shot('lt-cat-menu'); key(23,wait=3); shot('lt-cat-move'); key(20,wait=1); shot('lt-cat-down'); key(23,wait=3); shot('lt-cat-done'); time.sleep(5); shot('lt-cat-later'); start(); time.sleep(20); key(23,wait=4); shot('lt-list-again'); key(21,wait=3); shot('lt-cat-restart')
    say('order',adb('exec-out',f'cat {D}/files/datastore/owntv_customizations.preferences_pb',out=True)[:600])
def fill(place,text):
    # the fields of the form have no words of their own for the walker: counted down from the kind of the playlist
    for t in range(3):
        for i in range(12):
            if focused().startswith('Тип'): break
            key(19,wait=.5)
        key(*[20]*place,wait=.7); key(23,wait=2); sh(f"input text '{text}'"); time.sleep(2); key(66,wait=1)
        if b'mInputShown=true' in adb('shell','dumpsys input_method',out=True): key(4)
        if text in texts(still_dump()): return True
        snap(f'fill-{t}')
    return False
def form26():
    fresh(U+'pl.m3u'); adding(); snap('fr-kinds'); press('^Ввести здесь',10); time.sleep(3); snap('fr-form'); 
    fill(1,'portal::[key:1234]http://host.tv/list'); time.sleep(3); t=texts(snap('fr-portal')); ok('a link of another kind: said at once','Такая ссылка не поддерживается' in t,t[:600]); r=still_dump(); f=[label(n) for n in r.iter('node') if 'User-Agent' in label(n)]; say('agent row',f)
def agent26():
    fresh(U+'pl.m3u'); adding(); press('^Ввести здесь',10); time.sleep(3); fill(1,U+'own/pl.m3u'); time.sleep(12); t=texts(snap('ag-refused')); ok('refused, and told to check the User-Agent','User-Agent' in t,t[-500:]); x=fill(3,'MyBox/1.0'); time.sleep(10); t=texts(snap('ag-typed')); ok('the User-Agent is typed on the same form',x,t[-400:])
    n=imported('ag'); L=[l for l in srv() if ' agent ' in l and 'own' in l]; say(L[-6:]); ok('the playlist came with it',len(n)==2 and 'MyBox' in L[-1],n,L[-1:]); c=pull(); ids=[x[0] for x in c.execute('select id from sources order by id')]; ua=c.execute('select userAgent from sources order by id').fetchall(); c.close(); say(ua); long('default_source_id',ids[-1]); m=len(srv()); full(); time.sleep(5); q=[l for l in srv()[m-1:] if ' agent /live/' in l]; ok('and the channel is asked for with it too',bool(q) and all('MyBox' in l for l in q),q[:3])
# The page of a film or a show, 2.9.27. "old" measures 2.9.26 the same way.
FILMS=[('Начало',2010),('Интерстеллар',2014),('Властелин колец: Возвращение короля',2003),('Мстители: Финал',2019),('Матрица',1999),('Зелёная миля',1999),('Бойцовский клуб',1999),('Форрест Гамп',1994),('Джокер',2019),('Аватар',2009),('Титаник',1997),('Гладиатор',2000)]
SHOWS=[('Игра престолов',2011,8,6),('Шерлок',2010,3,3),('Чернобыль',2019,1,5),('Клан Сопрано',1999,1,40)]
def cards():
    x=[f'#EXTINF:-1 group-title="Кино",{n} ({y})\n{U}movie/{i}.mp4' for i,(n,y) in enumerate(FILMS)]
    x+=[f'#EXTINF:-1 group-title="Кино" tvg-logo="{U}p{i%4}.png",{n}\n{U}movie/{50+i}.mp4' for i,n in enumerate(['Абвгдейка дома у Петровых (2011)','Очень длинное название домашнего фильма, которое никак не помещается в одну строку и во вторую тоже (2012)']+[f'Домашнее видео {k} (2005)' for k in range(20)])]
    for j,(n,y,s,e) in enumerate(SHOWS): x+=[f'#EXTINF:-1 group-title="Сериалы",{n} S{a:02d}E{b:02d}\n{U}movie/{1000+j*200+a*20+b}.mp4' for a in range(1,s+1) for b in range(1,e+1)]
    for k in range(4): cv2.imwrite(f'w/p{k}.png',np.full((600,400,3),((60*k+40),120,220-50*k),np.uint8))
    open('w/cards.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+x)+'\n')
def budget():
    b=adb('exec-out',f'cat {D}/files/datastore/owntv_metadata_budget.preferences_pb 2>/dev/null',out=True); i=b.rfind(b'day_count'); 
    if i<0: return 0
    v=0; k=i+9
    while b[k:k+1]!=b'\x18' and k<i+20: k+=1
    k+=1; s=0
    while True:
        c=b[k]; v|=(c&127)<<s; s+=7; k+=1
        if c<128: return v
def quick(code=28):
    # a press as the remote makes it, with the moment of it on the clock of the frames
    if not dec26.KEYS: held()
    d=dec26.KEYS[0]; return float(sh(f"cut -d' ' -f1 /proc/uptime; sendevent {d} 1 {code} 1; sendevent {d} 0 0 0; sendevent {d} 1 {code} 0; sendevent {d} 0 0 0").split()[0])*1000
def frames():
    out=[]; win=''
    for l in sh(f'dumpsys gfxinfo {P} framestats').split('\n'):
        q=l.strip().split(',')
        if len(q)>13 and q[0].isdigit() and q[1].isdigit(): out.append((int(q[1])/1e6,int(q[13])/1e6,int(q[0])))
    return sorted(out)
def opened_in(tag,press=quick,secs=4):
    # from the press to the end of the frame that drew the page: the longest one of the first second and a half
    sh(f'dumpsys gfxinfo {P} reset'); t=press(); time.sleep(secs); f=[x for x in frames() if t-20<x[0]<t+1500]
    if not f: say(tag,'no frames'); return None
    big=max(f,key=lambda x:x[1]-x[0]); first=round(f[0][1]-t); say(tag,'press to page',round(big[1]-t),'ms; its frame',round(big[1]-big[0]),'ms; frames in 1.5 s',len(f),'first ready',first); return round(big[1]-t)
def scrolled(tag,codes,wait=.28):
    sh(f'dumpsys gfxinfo {P} reset'); time.sleep(.3)
    for c in codes: quick(c); time.sleep(wait)
    time.sleep(1); g=sh(f'dumpsys gfxinfo {P}'); a=re.findall(r'Total frames rendered: (\d+)|Janky frames: (\d+ \([\d.]+%\))|(9[059]th percentile: \d+ms)|(50th percentile: \d+ms)',g); say(tag,' '.join(''.join(x) for x in a[:6]))
def memory(tag):
    m=sh(f'dumpsys meminfo {P}'); g=lambda p: (re.search(p+r':?\s+(\d+)',m) or [0,'?'])[1]; say(tag,'PSS',g('TOTAL'),'java',g('Java Heap'),'native',g('Native Heap'),'graphics',g('Graphics'),'KB')
def onfilm(name):
    # inside a folder: the cursor on the film of that name
    for r in range(8):
        for i in range(14):
            f=focused()
            if name in f: return True
            key(22 if r%2==0 else 21,wait=.45)
            if focused()==f: break
        key(20,wait=.6)
    say('  not on',name,focused()); return False
def folder(section='Фильмы',word='Кино'):
    ok(section+' open',goto(section)); time.sleep(3); key(22,wait=1)
    if section=='Фильмы' and 'Начало (2010)' in texts(still_dump()):
        # the section shows the posters at once: from the first of them
        for i in range(14):
            if 'Начало' in focused(): return
            key(21,wait=.45)
        return
    if word not in focused() and section=='Фильмы':
        for i in range(6):
            if word in focused(): break
            key(22,wait=.6)
    r=still_dump()
    if section=='Фильмы' or not any(n in texts(r) for n,*_ in SHOWS): key(23,wait=4)
def about(tag):
    # the old card: held OK, О фильме
    held(); 
    for i in range(14):
        if re.match('О фильме|Подробности|О сериале',focused()): break
        key(20,wait=.4)
    say(tag,'on',focused()[:60])
def cols27():
    # the programme column keeps to its own place while the remote goes from column to column: eight times slower, both kinds of columns
    fresh(U+'rich.m3u'); time.sleep(40)
    for kind,on3 in (('two',False),('three',True)):
        flag('player_panel_columns',on3); moves_on(); start(); key(20,20,wait=2); snap(f'cols-{kind}-list'); sh('settings put global animator_duration_scale 8'); time.sleep(1)
        for name,keys in (('to-cats',[21]),('to-list',[22]),('to-guide',[22]),('from-guide',[21])):
            o=grab(lambda: key(*keys,wait=1),9); ds=[0]+[float((cv2.absdiff(a[1],b[1]).max(axis=2)>16).mean()) for a,b in zip(o,o[1:])]; hit=[i for i,d in enumerate(ds) if d>.001 and i>0]; say(kind,name,'frames',len(o),'moving',len(hit))
            if not hit: continue
            k=[hit[0]-1]+[hit[int(x)] for x in np.linspace(0,len(hit)-1,11)]; pick=[cv2.resize(o[i][1],(640,360)) for i in k]
            cv2.imwrite(f'out/cols-{kind}-{name}.jpg',np.vstack([np.hstack(pick[r:r+3]) for r in range(0,12,3)]))
        moves_on()
    ok('alive',alive()); journal('cols27')
def corner26():
    # 5852: the picture stayed in the top left corner at the small player's size: the window grows while the channel opens
    seamless(); phone(U+'pl.m3u'); bad=[]; n=0
    for k,d in enumerate([0,.1,.2,.3,.4,.5,.6,.7,.8,.9,1.0,1.1,1.25,1.4,1.6,1.8]*3):
        sh('settings put system user_rotation 0'); time.sleep(3); r=still_dump(); c=[] if r is None else [x for x in r.iter('node') if re.search(NAMES,label(x)) and box(x)[1]>300 and box(x)[3]<1900]
        if len(c)<3: key(4,wait=2); continue
        b=box(c[1+k%3]); x,y=b[0]+(b[2]-b[0])//2,(b[1]+b[3])//2; sh(f'input tap {x} {y}; sleep {d}; settings put system user_rotation 1'); time.sleep(8); a=whole_(k); n+=1; say(k,d,'height %.2f width %.2f'%a)
        if a[0]<.25 or a[1]<.8: bad.append((k,d,'%.2f %.2f'%a)); raws(f'co-bad-{k}')
        elif k<2: raws(f'co-good-{k}')
        key(4,wait=1.5)
    ok('the picture fills the screen every time',not bad and n>20,n,bad); ok('alive',alive()); journal('corner')
def film_(tag,job,w=1080,crop='',secs=4):
    sh(f'rm -f /sdcard/c.mp4; screenrecord --size 540x1200 --time-limit {secs} --bit-rate 8000000 /sdcard/c.mp4 & sleep 1.2; {job}; wait'); time.sleep(1); subprocess.run(['adb','pull','/sdcard/c.mp4','out/c.mp4'])
    subprocess.run(f'ffmpeg -loglevel error -y -i out/c.mp4 -vf "fps=14,{crop}tile=8x6" -frames:v 1 out/f-{tag}.jpg; rm -f out/c.mp4',shell=True)
def light(): sh('cmd uimode night no; settings put secure ui_night_mode 1')
def moves_on(): [sh(f'settings put global {a}_scale 1') for a in ('animator_duration','transition_animation','window_animation')]
def onlist_(): r=still_dump(); return r is not None and find(r,'Все каналы') is not None
def said(pat,tag=None):
    for i in range(3):
        r=dump(); t='' if r is None else texts(r)
        if re.search(pat,t): return True
        time.sleep(.4)
    return False
def telcat26():
    # nothing plays, so that the screen can always be read
    def tree():
        for i in range(6):
            r=still_dump()
            if r is not None: return r
            time.sleep(2)
        return ET.Element('x')
    def shot(tag): raws(tag)
    hidem(); phone(U+'h.m3u'); go(r'[|]Категории|^Категории',wait=3); ok('the page of categories',find(tree(),'^Молдова') is not None)
    longtap('^Молдова'); n=see1('^Скрыть',0); b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}; sleep 1.3'); shot('ca-hidden'); sh('input tap 976 150'); time.sleep(4); shot('ca-back')
    r=tree(); ok('still the page of categories',find(r,'^Поиск категорий|^Узбекистан') is not None,texts(r)[:200]); ok('a hidden category comes back',find(r,'^Молдова') is not None,texts(r)[:300])
    longtap('^Молдова'); n=see1('^Скрыть',0); b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(12); shot('ca-gone'); r=tree(); ok('left alone it stays hidden',find(r,'^Молдова') is None and find(r,'^Узбекистан') is not None,texts(r)[:300])
    key(4,wait=3); r=longtap('Армения 7([|]|$)'); n=see1('^Скрыть',0); b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}; sleep 1.3'); shot('ca-chan'); sh('input tap 976 150'); time.sleep(4); ok('a hidden channel comes back after the page is closed',find(tree(),'Армения 7([|]|$)') is not None)
    ok('alive',alive()); journal('telcat')
def telfind26():
    # a blinking cursor never lets the tree be read: by the eye, from the pictures
    hidem(); phone(U+'h.m3u'); lens=lambda: (sh('input tap 1006 137'),time.sleep(3))
    lens(); raws('se-start'); sh('input text 7'); time.sleep(.1); raws('se-wait-0'); time.sleep(4); raws('se-7'); m=len(srv()); sh('input tap 480 320 ; sleep 1; input tap 480 330'); time.sleep(8); say('opened',opens(m)); sh('input tap 480 640') if not opens(m) else None; time.sleep(6); ok('a found channel opens',bool(opens(m)),opens(m)); raws('se-play')
    key(4,wait=2); key(4,wait=2); front(); time.sleep(2); raws('se-back'); lens(); raws('se-again'); key(67,67,wait=.3); time.sleep(1); raws('se-recent'); sh('input text zzqx'); time.sleep(5); raws('se-none')
    key(67,67,67,67,wait=.3); sh('settings put system user_rotation 1'); time.sleep(5); raws('se-side'); sh('settings put system user_rotation 0'); time.sleep(3)
    key(4,wait=2); key(4,wait=2); sh('wm size 2560x1600; wm density 320'); time.sleep(4); front(); time.sleep(2); raws('se-tab-main'); r=still_dump(); n=None if r is None else find(r,'Поиск')
    if n is not None: tap(n); time.sleep(3); raws('se-tablet'); sh('input text 5'); time.sleep(4); raws('se-tablet-5')
    ok('alive',alive()); journal('telfind')
def telopt26():
    hidem(); phone(U+'h.m3u'); tab('Настройки')
    def out():
        for i in range(4):
            key(4,wait=2); r=still_dump()
            if r is not None and 'Назад' not in texts(r) and find(r,'^Настройки') is not None: break
    def top():
        for i in range(4): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
    def page(pat,tag,do=()):
        top()
        if not go(pat,scroll=9): ok('opens '+tag,False); return
        snap(tag)
        for i,q in enumerate(do): go(q,scroll=3,wait=1.5); raws(f'{tag}-{i}')
        sh('input swipe 540 1800 540 700 500'); time.sleep(2); snap(tag+'-low'); out(); ok(tag+': still alive',alive())
    page('^Вид списка каналов','op-rows',('^Размер','^Большой','^Текущая передача')); page('^Звук и субтитры','op-sub',('^Настроить субтитры','^Цвет','^Ж[её]лт','^Размер','^Большой','^Положение')); 
    top(); ok('own brightness',go('^Своя яркость',scroll=9,wait=2)); r=snap('op-bright'); n=find(r,'^Яркость')
    if n is not None: b=box(n); y=(b[1]+b[3])//2; sh(f'input swipe {b[0]+300} {y} {b[2]-40} {y} 700'); raws('op-bright-high'); sh(f'input swipe {b[2]-60} {y} {b[0]+60} {y} 700'); raws('op-bright-low'); say('prefs',sh(f'cat {D}/shared_prefs/phone_player.xml')); ok('the brightness is kept','brightness' in sh(f'cat {D}/shared_prefs/phone_player.xml'))
    go('^Скрывать кнопки через',scroll=3); raws('op-hide'); go('^10 ',wait=2); snap('op-hide-set'); page('^Жесты','op-touch',('^Скорость жестов',)); page('^Буфер и задержка','op-delay'); page('^DNS','op-dns',('^Cloudflare',)); top(); see1('^DNS',9); snap('op-net')
    tab('Каналы'); snap('op-list'); go('Армения 5([|]|$)',wait=8); sh('settings put system user_rotation 1'); time.sleep(5); w=sh('dumpsys window windows | grep -a "sbrt="'); say('window brightness',w[:300]); ok('full screen has its own brightness','sbrt=' in w,w[:200]); sh('settings put system user_rotation 0'); time.sleep(3); w=sh('dumpsys window windows | grep -a "sbrt="'); say('after',w[:200]); ok('and gives it back','sbrt=' not in w or 'sbrt=-1' in w,w[:200])
    light(); time.sleep(3); snap('op-light'); go('^Поиск|[|]Поиск',wait=3); snap('op-light-find'); ok('alive',alive()); journal('telopt')
def telstar26():
    moves_on(); hidem(); phone(U+'h.m3u'); say('touch',touchdev()); snap('st-main'); r=still_dump(); s=find(r,'Поиск'); ok('a magnifier over the lists',s is not None and box(s)[1]<400 and box(s)[0]>700,None if s is None else box(s))
    ok('two taps do not open the channel',twotimes('Армения 3([|]|$)',1)); raws('st-on-1'); time.sleep(3); snap('st-on')
    twotimes('Армения 3([|]|$)',0); raws('st-off-0'); g=said('Убрано из избранного'); raws('st-off-1'); ok('taken off, and it says so',g); go('Вернуть',wait=1); raws('st-undo'); time.sleep(2); snap('st-undone')
    m=len(srv()); go('Армения 5([|]|$)',wait=8); ok('one tap still opens',bool(opens(m)),opens(m)[-1:]); key(4,wait=3); snap('st-mini')
    if longtap('Армения 7([|]|$)'): go('^Скрыть',wait=.6); raws('st-hide'); g=said('Скрыто'); ok('hidden is said',g); r=still_dump(); gone_=find(r,'Армения 7([|]|$)') is None; go('Вернуть',wait=4); r=snap('st-hide-undo'); ok('hidden and brought back',gone_ and find(r,'Армения 7([|]|$)') is not None)
    if longtap('Армения 9([|]|$)'): go('^Скрыть',wait=1.2); raws('st-sheet'); sh('input swipe 540 230 540 20 120'); time.sleep(.8); raws('st-sheet-away'); ok('a push up sends it away',not re.search('Вернуть',texts(dump()) or ''))
    r=still_dump(); n=find(r,'Закрыть'); b=box(n) if n is not None else None; say('close',b)
    if b:
        x,y=(b[0]+b[2])//2,(b[1]+b[3])//2; sh(f'rm -f /sdcard/c.mp4; (screenrecord --time-limit 5 --bit-rate 8000000 /sdcard/c.mp4 &) ; sleep 1.5; input swipe {x} {y} {x} {y} 500; sleep 5'); subprocess.run(['adb','pull','/sdcard/c.mp4','out/close.mp4']); subprocess.run('ffmpeg -loglevel error -y -i out/close.mp4 -vf fps=12,scale=270:-1,tile=10x4 -frames:v 1 out/f-st-close.jpg; rm -f out/close.mp4',shell=True); snap('st-closed'); ok('the mini player is gone',find(still_dump(),'Закрыть') is None)
    go(r'[|]Категории|^Категории',wait=3)
    if longtap('^Молдова'): go('^Скрыть',wait=1); raws('st-cat'); go('Вернуть',wait=4); r=snap('st-cat-back'); ok('a category comes back',find(r,'^Молдова') is not None)
    ok('alive',alive()); journal('telstar')
def telundo26():
    moves_on(); hidem(); phone(U+'h.m3u'); undo='input tap 976 150'
    film_('un-star','(input tap 400 1000 &); (sleep 0.12; input tap 400 1000)',crop='scale=200:-1,'); time.sleep(2); snap('un-star-after'); key(4,wait=1) if find(still_dump(),'Закрыть') is None and not onlist_() else None
    front(); time.sleep(2)
    def hide(pat,tag):
        longtap(pat); n=see1('^Скрыть',0); b=box(n); x,y=(b[0]+b[2])//2,(b[1]+b[3])//2; sh(f'input tap {x} {y}; sleep 1.3; screencap -p /sdcard/h.png; {undo}'); subprocess.run(['adb','pull','/sdcard/h.png','out/h.png']); i=cv2.imread('out/h.png'); os.remove('out/h.png'); cv2.imwrite(f'out/f-{tag}.jpg',cv2.resize(i,None,fx=.5,fy=.5)); time.sleep(4); return snap(tag+'-back')
    r=hide('Армения 7([|]|$)','un-hide'); ok('a hidden channel comes back',find(r,'Армения 7([|]|$)') is not None)
    n=see1('Армения 5([|]|$)'); tap(n); time.sleep(8); key(4,wait=3); r=still_dump(); b=box(find(r,'Закрыть')); x,y=(b[0]+b[2])//2,(b[1]+b[3])//2
    film_('un-close',f'input swipe {x} {y} {x} {y} 400',crop='scale=200:-1,'); snap('un-closed'); ok('closed',find(still_dump(),'Закрыть') is None)
    go(r'[|]Категории|^Категории',wait=3); r=hide('^Молдова','un-cat'); ok('a hidden category comes back',find(r,'^Молдова') is not None); key(4,wait=2)
    tab('Настройки'); ok('own brightness',go('^Своя яркость',scroll=9,wait=2)); tab('Каналы'); tap(see1('Армения [0-9]([|]|$)')); time.sleep(8); sh('settings put system user_rotation 1'); time.sleep(5); w=sh('dumpsys window windows | grep -a "sbrt="'); ok('full screen has its own brightness','sbrt=0.6' in w,w[:300]); sh('settings put system user_rotation 0'); time.sleep(4); w=sh('dumpsys window windows | grep -a "sbrt="'); ok('and gives it back','sbrt=0.6' not in w,w[:200])
    ok('alive',alive()); journal('telundo')
def touchdev():
    o=sh('getevent -lp'); d=None
    for l in o.split('\n'):
        m=re.search(r'add device \d+: (\S+)',l)
        if m: d=m[1]
        m=re.search(r'ABS_MT_POSITION_X.*max (\d+)',l)
        if m and d: return d,int(m[1])
    return None
def twice(x,y,w=1080,h=2400):
    t=touchdev()
    if t:
        d,mx=t; k=min(1920/w,1080/h); X=int(((1920-w*k)/2+x*k)/1920*mx); Y=int(((1080-h*k)/2+y*k)/1080*mx)
        one=f'sendevent {d} 3 47 0;sendevent {d} 3 57 7;sendevent {d} 3 53 {X};sendevent {d} 3 54 {Y};sendevent {d} 3 58 50;sendevent {d} 1 330 1;sendevent {d} 0 0 0;sleep 0.03;sendevent {d} 3 57 -1;sendevent {d} 1 330 0;sendevent {d} 0 0 0;'
        sh(one+'sleep 0.07;'+one)
    else: sh(f'(input tap {x} {y} &); sleep 0.11; input tap {x} {y}')
def two(pat):
    n=see1(pat); b=box(n); x,y=b[0]+(b[2]-b[0])//3,(b[1]+b[3])//2; sh(f'(input tap {x} {y} &); (sleep 0.12; input tap {x} {y}); sleep 0.3')
def twotimes(pat,done):
    # two taps by hand are never as far apart as two processes may be: a try that opened the channel does not count
    for i in range(6):
        m=len(srv()); two(pat); raws('two-last'); time.sleep(.2)
        if not opens(m): say('two taps, try',i); return True
        key(4,wait=2)
        for q in range(2):
            c=find(still_dump() or ET.Element('x'),'Закрыть')
            if c is not None: tap(c); time.sleep(1.5)
    return False
def vitr26():
    # the pictures for the post: made up channels, an open film (Sintel, Blender Foundation, CC BY 3.0)
    sh_=lambda c: subprocess.run(c,shell=True,cwd='w'); sh_('sudo apt-get install -y -q fonts-dejavu-core >/dev/null; pip install -q --break-system-packages pillow; curl -sfL --retry 3 -o sintel.mp4 https://download.blender.org/durian/trailer/sintel_trailer-1080p.mp4')
    for k,a in enumerate((13,21,30,37)): sh_(f'ffmpeg -loglevel error -y -ss {a} -t 6 -i sintel.mp4 -vf scale=1280:-2,fps=25 -c:v libx264 -preset veryfast -b:v 3M -minrate 3M -maxrate 3M -bufsize 3M -g 25 -c:a aac v{k}.mp4 && ffmpeg -loglevel error -y -stream_loop 9 -i v{k}.mp4 -c copy -f mpegts c{k}.ts')
    sh_(f'python3 ../.github/tv/demo.py {U.rstrip("/")} vit; sed -i "s#{U}epg.xml#{U}vit/epg.xml#g; s#{U}logo/#{U}vit/logo/#g" vit/pl.m3u; head -4 vit/pl.m3u; head -c 600 vit/epg.xml'); seamless()
    def png(name): open(f'out/{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
    def demo(c): sh('am broadcast -a com.android.systemui.demo -e command '+c)
    sh('settings put global sysui_demo_allowed 1; cmd uimode night yes; settings put secure ui_night_mode 2')
    for c in ('enter','clock -e hhmm 1200','battery -e level 100 -e plugged false','network -e wifi show -e level 4 -e fully true','network -e mobile hide','notifications -e visible false'): demo(c)
    phone(U+'vit/pl.m3u'); time.sleep(45); demo('notifications -e visible false'); png('v-list'); snap('v-list')
    n=see1('Кинозал'); b=box(n); x,y=b[0]+(b[2]-b[0])//3,(b[1]+b[3])//2; sh(f'(input tap {x} {y} &); (sleep 0.12; input tap {x} {y}); sleep 0.35'); png('v-star'); time.sleep(4); png('v-star-after'); key(4,wait=2) if find(still_dump() or ET.Element('x'),'Программа$') is not None else None
    front(); longtap('Арена Спорт'); n=see1('^Скрыть',0); png('v-menu'); b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}; sleep 1.4'); png('v-hide'); sh('input tap 976 150'); time.sleep(5)
    sh('input tap 1006 137'); time.sleep(4); png('v-find'); sh('input text HD'); time.sleep(5); png('v-found'); key(4,wait=2); key(4,wait=2); front()
    n=see1('Премьера'); tap(n); time.sleep(10); png('v-play'); key(4,wait=4); png('v-mini')
    tab('Настройки'); go('^Своя яркость',scroll=9,wait=2); png('v-bright'); go('^Скрывать кнопки',scroll=2); key(4,wait=2)
    for i in range(5): sh('input swipe 540 700 540 2000 200'); time.sleep(1)
    go('^Вид списка',scroll=8,wait=3); png('v-look'); key(4,wait=2); tab('Каналы'); go(r'[|]Категории|^Категории',wait=3); png('v-cat'); ok('alive',alive())
    # the same channels on a television
    demo('exit'); sh('wm size reset; wm density reset; settings put system user_rotation 0'); fresh(U+'vit/pl.m3u'); start(); time.sleep(50); key(20,20,wait=.6); time.sleep(9); png('t-list'); snap('t-list')
    sh('input keyevent --longpress 23'); time.sleep(3); png('t-menu'); snap('t-menu'); key(4,wait=2); key(23,wait=9); key(23,wait=1); png('t-play'); time.sleep(6); key(21,wait=3); png('t-over'); key(4,wait=2); key(4,wait=3); png('t-back'); journal('vitr')
def whole_(tag):
    # how much of the screen's height and width the picture takes, once the buttons are gone
    im=picture(); g=im.max(axis=2)>40; H,W=g.shape; rows=np.where(g.mean(axis=1)>.2)[0]; cols=np.where(g.mean(axis=0)>.2)[0]
    a=((rows[-1]-rows[0]+1)/H if len(rows) else 0,(cols[-1]-cols[0]+1)/W if len(cols) else 0); return a
def zoom135():
    # the name of the new zoom has one percent sign wherever it is shown
    hidem(); phone(U+'h.m3u'); tab('Настройки')
    if find(still_dump() or ET.Element('x'),'^Масштаб по умолчанию') is None and see1('^Масштаб по умолчанию',1) is None:
        go('^(Плеер|Воспроизведение|Просмотр)',scroll=5,wait=3); snap('z-page')
    def shown(tag):
        r=snap(tag); t=texts(r) if r is not None else ''; ok(tag+': 135% and one sign','135%' in t and '135%%' not in t,re.findall('135%+',t) or t[:400])
    ok('the row of the zoom',go('Масштаб по умолчанию',scroll=8,wait=3)); shown('z-choices'); go('135%',scroll=2,wait=3); shown('z-chosen')
    ok('alive',alive()); journal('zoom135')
def white27():
    # the lit row of the list over the picture: a light bar, dark words, its line and marks seen on it
    fresh(U+'rich.m3u'); time.sleep(40)
    for th in ('DARK','OLED','LIGHT'):
        store('theme_mode',th); store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=4); shot(f'white-{th}-on-air'); key(20,wait=2); shot(f'white-{th}-next'); key(22,wait=3); shot(f'white-{th}-guide'); store('live_keys','')
    store('theme_mode','DARK'); start(); ok('alive',alive()); journal('white27')
def card27():
    # numbers on 1 GB and two cores: opening, scrolling, memory, requests
    cards(); fresh(U+'cards.m3u',2,'card'); say(count()); say('memory of the device',sh('grep MemTotal /proc/meminfo')); quick(29); L=[]
    for n,y in FILMS[:6]:
        folder(); 
        if not onfilm(n): continue
        time.sleep(4); a=budget()
        if OLD: about(n)
        L.append(opened_in(f'film {n}')); time.sleep(6); say('  requests: before the page',a,'after',budget()); 
        if n==FILMS[0][0]: snap('num-film')
        for i in range(2): scrolled(f'  scroll {i}',[108]*7+[103]*7)
        memory('  open'); key(4,wait=2)
    say('FILMS open ms',L,'median',sorted(x for x in L if x)[len([x for x in L if x])//2] if any(L) else None); M=[]
    for n,y,s,e in SHOWS[:3]:
        goto('Сериалы'); time.sleep(3); key(22,wait=1); onfilm(n); time.sleep(4); a=budget(); M.append(opened_in(f'show {n}',secs=6)); time.sleep(6); say('  requests: before the page',a,'after',budget()); snap(f'num-show-{len(M)}')
        for i in range(2): scrolled(f'  scroll {i}',[108]*8+[103]*8)
        memory('  open'); key(4,wait=2)
    say('SHOWS open ms',M)
def fshots(tag):
    # the same page on this size of the screen, top to foot
    r=snap(tag); key(20,wait=1.5); snap(tag+'-low'); key(20,wait=1.5); snap(tag+'-lists'); key(23,wait=1.5); snap(tag+'-open'); key(20,wait=2.5); key(20,wait=2.5); snap(tag+'-cast'); return r
def film27():
    # everything the page does, 1920x1080
    cards(); fresh(U+'cards.m3u',2,'film'); folder(); onfilm('Начало'); time.sleep(1); snap('fl-grid'); a=budget(); key(23,wait=0); time.sleep(.4); shot('fl-0'); time.sleep(6); b=budget(); r=snap('fl-1'); t=texts(r); f=focused()
    ok('OK on the poster opens the page, the cursor on Watch',f.startswith('Смотреть'),f[:80]); ok('the name without the year','Начало' in t and 'Начало (2010)' not in t,t[:500]); ok('the year and the country are there',re.search(r'2010, \S+',t) is not None,t[:200]); ok('rating with its name, age and status','TMDB' in t and re.search(r'\d+\+',t) and 'Вышел' in t,t[:500]); ok('one card: a search and one details request at most',b-a<=2,a,b)
    row=pull().execute("select title,extraJson from metadata_cache where type='movie'").fetchall(); say('kept',[x for x in row if x[1]][-1:]); 
    start(); folder(); onfilm('Начало'); key(23,wait=5)
    for i,w in enumerate(('избранн','просмотр','трейлер')): key(22,wait=.8); f=focused(); shot(f'fl-btn{i}'); ok('icon button says '+w,w in (f+texts(still_dump())).lower(),f[:80])
    key(21,21,wait=.8); key(23,wait=2); shot('fl-fav'); ok('favourite is kept',pull().execute('select count(*) from favorites').fetchone()==(1,)); start(); folder(); onfilm('Начало'); key(23,wait=5)
    key(20,wait=2); snap('fl-about'); ok('down: the plot has the cursor',len(focused())>60,focused()[:100]); key(20,wait=1.5); t0=texts(still_dump()); f=focused(); ok('then the lists',f.startswith('Жанр'),f); key(22,22,wait=.7); f=focused(); key(23,wait=1.5); t1=texts(snap('fl-tags')); ok('OK unfolds the tags',f.startswith('Теги') and len(t1)>len(t0)+60,f); key(23,wait=1.5); t2=texts(still_dump()); ok('OK again folds them',len(t2)<len(t1)-60); key(23,wait=1.5); key(20,wait=3); snap('fl-cast'); say('cast',focused()[:80]); key(*[22]*7,wait=.4); time.sleep(2); snap('fl-cast-far'); key(*[19]*6,wait=.6); time.sleep(1); f=focused(); shot('fl-top'); ok('up again: the buttons',re.match('Смотреть|Доб|Убр|Жанр',f) is not None,f)
    key(4,wait=2); f=focused(); snap('fl-back'); ok('Back: the same poster',f.startswith('Начало'),f); held(); snap('fl-menu'); t=texts(still_dump()); ok('held OK: the menu as before','избранн' in t and 'начала' in t.lower(),t[:300]); key(4,wait=2)
    # play, back to the page, go on
    m=len(srv()); key(23,wait=4); key(23,wait=0); time.sleep(25); shot('fl-play'); ok('the second OK plays',any('/movie/0' in l for l in srv()[m-1:])); key(4,wait=5); f=focused(); snap('fl-returned'); ok('Back from the player: the page, to go on from the place',f.startswith('Продолжить'),f); key(22,wait=1); ok('and from the start','начала' in focused(),focused()); key(4,wait=2); ok('Back: the same poster',focused().startswith('Начало'),focused())
    key(126,wait=2)
    # nobody knows it
    for n,tag in (('Абвгдейка','fl-none'),('Очень длинное','fl-long')): start(); folder(); onfilm(n); key(23,wait=5); r=snap(tag); t=texts(r); ok(tag+': no empty fields','Дата выхода' not in t and 'Бюджет' not in t and 'TMDB' not in t,t[:300]); key(20,wait=1); key(4,wait=2)
def show27():
    cards(); fresh(U+'cards.m3u',2,'show')
    def at(n): goto('Сериалы'); time.sleep(3); key(22,wait=1); onfilm(n); key(23,wait=9)
    at('Игра'); r=snap('sh-1'); f=focused(); t=texts(r); ok('the cursor on Watch',f.startswith('Смотреть') or 'S1' in f or 'Воспроизвести' in f,f); ok('details and trailer are there','Подробно' in t,t[:500]); key(20,wait=1.2); f=focused(); shot('sh-seasons'); ok('down: the season on screen',f.startswith('Сезон 1'),f); key(20,wait=1.2); f=focused(); shot('sh-ep'); say('episode',f)
    m=len(srv()); key(23,wait=25); ok('an episode plays',any('/movie/' in l for l in srv()[m-1:])); key(4,wait=5); snap('sh-returned'); say('after the player',focused()); key(*[19]*4,wait=.8); f=focused(); shot('sh-resume'); say('main button',f)
    for k in (21,21,21,21,21,22,22,22,22,22,22):
        if focused().startswith('Подробно'): break
        key(k,wait=.6)
    key(23,wait=3); snap('sh-details'); key(20,wait=1); key(23,wait=1.5); snap('sh-details-open'); key(4,wait=2); f=focused(); ok('Back from the details: their button',f.startswith('Подробно'),f); key(4,wait=2); ok('Back: the same show',focused().startswith('Игра'),focused())
    for n,tag in (('Чернобыль','sh-one'),('Клан','sh-long')): at(n); t=texts(snap(tag)); say(tag,t[:400]); key(20,wait=1); say(tag,'down',focused()[:80]); key(4,wait=2)
def sizes27():
    cards(); fresh(U+'cards.m3u',2,'size')
    for tag,s,d in (('720','1280x720',213),('540','960x540',160),('1080','1920x1080',285)):
        sh(f'wm size {s}; wm density {d}'); folder(); onfilm('Властелин'); key(23,wait=7); fshots('sz-'+tag); goto('Сериалы'); time.sleep(3); key(22,wait=1); onfilm('Шерлок'); key(23,wait=8); snap('sz-'+tag+'-show')
    sh('wm size 1920x1080; wm density 285; settings put system font_scale 1.3'); folder(); onfilm('Властелин'); key(23,wait=7); snap('sz-big'); goto('Сериалы'); time.sleep(3); key(22,wait=1); onfilm('Шерлок'); key(23,wait=8); snap('sz-big-show'); sh('settings put system font_scale 1.0')
    store('theme_mode','LIGHT'); folder(); onfilm('Интерстеллар'); key(23,wait=7); snap('sz-light'); key(22,wait=1); shot('sz-light-fav'); key(20,20,wait=1); shot('sz-light-lists'); goto('Сериалы'); time.sleep(3); key(22,wait=1); onfilm('Шерлок'); key(23,wait=8); snap('sz-light-show'); store('theme_mode','DARK')
    ok('alive',alive())
def arab27():
    # from right to left: the menu is to the right, five steps from the last button of the empty channels
    cards(); fresh(U+'cards.m3u',2,'ar'); folder(); lang('ar'); start(); time.sleep(3); key(*[22]*7,wait=.8); shot('ar-rail'); key(*[19]*14,wait=.3); key(20,20,wait=.6); key(23,wait=6); shot('ar-films'); key(21,wait=1); key(23,wait=4)
    for i in range(12):
        if 'Начало' in focused(): break
        key(21,wait=.6)
    shot('ar-grid'); say('film',focused()[:80]); key(23,wait=9); r=snap('ar-film'); ok('the page in Arabic is there','2010' in texts(r),texts(r)[:300]); key(20,wait=2); shot('ar-low'); key(20,wait=2); shot('ar-lists'); key(20,wait=2); key(20,wait=3); shot('ar-cast'); ok('alive',alive())
def tel27():
    cards(); phone(U+'cards.m3u'); tab('Фильмы'); time.sleep(4); snap('te-films'); go('^Кино',wait=4); go('Начало','te-film',scroll=3,wait=8); t=texts(still_dump()); ok('phone: the page',re.search('Смотреть',t) is not None and '2010' in t,t[:400])
    up=lambda: (sh('input swipe 540 1800 540 700 500'),time.sleep(3)); up(); snap('te-low'); go('^Теги','te-tags'); up(); snap('te-cast'); up(); snap('te-end'); key(4,wait=3); snap('te-back')
    go('Начало',scroll=3,wait=5); sh('settings put system user_rotation 1'); time.sleep(6); snap('te-side'); sh('input swipe 1200 900 1200 300 500'); time.sleep(2); snap('te-side-low'); sh('settings put system user_rotation 0'); time.sleep(5); go('^Смотреть',wait=14); shot('te-play'); key(4,wait=3); snap('te-after'); key(4,wait=3)
    tab('Сериалы'); time.sleep(4); go('Клан','te-long',scroll=3,wait=9); up(); up(); snap('te-long-low'); go('^Все серии','te-long-all',scroll=2); key(4,wait=3); go('Игра','te-show',scroll=3,wait=9); up(); snap('te-show-low'); key(4,wait=3)
    tab('Фильмы'); time.sleep(3); go('Абвгдейка|Очень','te-none',scroll=6,wait=6); key(4,wait=2)
    for tag,s,d in (('small','720x1280',320),('tab','1600x2560',320)):
        sh(f'wm size {s}; wm density {d}'); time.sleep(4); front(); tab('Фильмы'); time.sleep(4); go('^Кино',wait=4); go('Властелин',f'te-{tag}',scroll=0,wait=8)
        if tag=='tab': sh('settings put system user_rotation 1'); time.sleep(6); snap('te-tab-side'); sh('input swipe 1200 1300 1200 500 500'); time.sleep(2); snap('te-tab-low'); sh('settings put system user_rotation 0'); time.sleep(4)
        key(4,wait=3)
    ok('alive',alive())
def names_(r,top): 
    # the cards of the row under the picture, left to right
    out=[] 
    for n in ([] if r is None else r.iter('node')):
        if label(n)=='|': continue
        b=box(n)
        if b[1]>=top and re.search(NAMES+'|^(Телегид|История|Мини)',label(n).strip('|')): out.append((b[1]//60,b[0],label(n).strip('|')[:24]))
    return out
def where(r=None):
    # what the cursor is on: the search field has no words of its own, so its place names it
    for i in range(3):
        if r is None or i: r=dump()
        f=[] if r is None else [n for n in r.iter('node') if n.get('focused')=='true']
        if f: break
        time.sleep(2)
    if not f: return '?'
    b=box(f[-1]); w=' '.join(label(x).strip('|') for x in f[-1].iter('node') if label(x)!='|')
    return ('КНОПКИ ' if 140<(b[1]+b[3])//2<225 and b[2]<1000 else '')+(w[:60] or 'поле')+f' {b[0]},{b[1]}'
def order27():
    # the viewer's order of the row after OK: the channels watched before first, the history away, then the usual one
    fresh(U+'pl.m3u'); store('info_hide_secs',30); full()
    for i in range(4): key(166,wait=5)
    def row(tag,steps=(0,1,12)):
        # the row hides by itself: opened anew for each look
        out=[]
        for n in steps:
            for go_ in range(5):
                # the test stream sometimes stands still and the dump then waits longer than the row is on screen
                full(); time.sleep(6); key(23,wait=.7); key(*[22]*n,wait=.15); r=dump()
                if names_(r,900): break
            say(tag,n,'tries',go_+1); out.append(where(r)); sh('input keyevent 22; input keyevent 21'); shot(f'order-{tag}-{n}'); say(tag,n,'cursor',out[-1],'cards',names_(r,900))
        return out
    a=row('usual'); ok('the usual row begins with the guide','Телегид' in a[0],a[0]); ok('the history is next','История' in a[1],a[1])
    store('player_tiles','RECENTS,GUIDE,-HISTORY'); b=row('recents')
    ok('the channels first',bool(re.match(NAMES,b[0])),b[0]); ok('the row ends with the last card, the guide before it',bool(re.search('Мини|Телегид',b[2])),b[2])
    store('player_tiles',''); c=row('back',(0,)); ok('the usual order again','Телегид' in c[0],c)
    # the page is found in the settings of the player
    start(); goto(SET); key(*[19]*15,wait=.3); r=to('^Настройки плеера','^Плитки плеера')
    if r: key(23,wait=4); snap('order-page')
    ok('the page is in the settings of the player',r)
    if r: key(23,wait=2); say('first row',where()); key(23,wait=2); key(22,wait=2); t=texts(snap('order-moved')); say(t[:300]); key(4,wait=3); w=where(); ok('back lands on its row','Плитки' in w,w)
    ok('alive',alive()); journal('order27')
def up27():
    # up from the first channel and the first category: to the buttons over the list, never its end
    def walk(tag,on):
        fresh(U+'rich.m3u'); time.sleep(30); flag('cyclic_scroll',on); start(); key(20,wait=2); a=where(); say(tag,'first',a)
        for i in range(12):
            t=where()
            if 'КНОПКИ' in t: break
            key(19,wait=1)
        snap(f'up-{tag}-tools'); ok(tag+': up from the first channel leads to the buttons','КНОПКИ' in t,i,t)
        key(19,wait=2.5); u=where(); snap(f'up-{tag}-over')
        ok(tag+(': one more up is the last channel' if on else ': one more up leaves the cursor there'),' 240' in ' '+u or '240 ' in u if on else 'КНОПКИ' in u,u)
        if on: key(20,wait=2.5); d=where(); ok(tag+': down from the last is the first',re.sub(r'·.*','',d)==re.sub(r'·.*','',a) or '1 Первый канал 1' in d,d,a)
        start(); key(*[20]*5,wait=1); b=where(); hold(103,5); time.sleep(2); h=where(); snap(f'up-{tag}-held'); ok(tag+': a held key stops at the buttons','КНОПКИ' in h or '1 Первый канал 1' in h,b,h)
        start(); key(20,wait=1.5); key(21,wait=2.5); s=[where()]; snap(f'up-{tag}-cats')
        for i in range(12):
            if 'КНОПКИ' in s[-1]: break
            key(19,wait=1.2); s.append(where())
        snap(f'up-{tag}-cats-tools'); say(tag,'from the categories',s); ok(tag+': up from the first category leads to the buttons','КНОПКИ' in s[-1],s[-1])
    walk('plain',False); walk('loop',True); ok('alive',alive()); journal('up27')
def logo27():
    # the viewer's own logos: a folder matched by names, one picked by hand, one gone, one broken, the usual one back
    D='/sdcard/Logos'; sh(f'rm -rf {D}; mkdir -p {D}'); fresh(U+'pl.m3u'); sh(f'pm grant {P} android.permission.READ_EXTERNAL_STORAGE')
    def pic(name,c):
        im=np.zeros((300,500,3),np.uint8); im[:]=c; cv2.imwrite('lg.png',im); adb('push','lg.png','/sdcard/lg.png'); sh(f'mv /sdcard/lg.png "{D}/{name}"')
    pic('Первый канал 1.png',(0,0,255)); pic('россия 1 2.png',(0,200,0)); pic('Матч ТВ 3.PNG',(255,0,0)); pic('Другой.png',(0,255,255)); sh(f'echo text > "{D}/ТНТ4 4.png"')
    for i in range(30): pic(f'Разное {i}.png',(200,100+i,50))
    def rows():
        # the colours of the first four logos in the list
        im=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1); r=dump(); out=[]
        for k in (1,2,3,4):
            ns=[n for n in ([] if r is None else r.iter('node')) if re.search(rf'(Первый канал|Россия 1 HD|Матч ТВ|ТНТ4 HD) {k}[|]?$',label(n)) and box(n)[0]<900]
            if not ns or im is None: out.append('?'); continue
            b=box(ns[0]); y=(b[1]+b[3])//2; c=im[y-6:y+6,100:190].reshape(-1,3); m=np.median(c,0).astype(int); out.append('red' if m[2]>200 and m[1]<90 else 'green' if m[1]>150 and m[2]<90 and m[0]<90 else 'blue' if m[0]>200 and m[1]<90 else 'yellow' if m[1]>200 and m[2]>200 and m[0]<90 else str(list(m)))
        return out
    start(); a=rows(); snap('lg-none'); say('before',a)
    # the folder by the remote, through the settings
    goto(SET); key(*[19]*15,wait=.3); r=to('^Внешний вид|^Оформление|^Вид','^Папка логотипов'); snap('lg-row'); say('row',focused()[:200]); ok('the folder is in the settings',r)
    if r: key(23,wait=4); snap('lg-browse'); say('browser',focused()[:200]); key(4,wait=2); key(4,wait=2)
    store('channel_logo_folder',D); start(); time.sleep(4); b=rows(); snap('lg-folder'); ok('the folder\'s logos by names',b[:3]==['red','green','blue'],b); ok('a broken one: the usual logo',b[3] not in ('red','green','blue','yellow','?'),b[3],a[3])
    def ways():
        start(); key(20,wait=2)
        for i in range(6):
            w=where()
            if re.match('1 Первый канал 1( |$)',w): break
            key(19 if re.match(r'\d',w) else 20,wait=1)
        say('on',w); key(82,wait=2.5); r=to('^Свой логотип')
        if r: key(23,wait=2.5)
        else: snap('lg-menu'); key(4,wait=2)
        return r
    ok('the menu has the logo',ways()); r=snap('lg-ways'); t=texts(r); ok('all the ways are there',all(w in t for w in ('Из файла','Из папки','Из телегида','По ссылке')),t[-400:]); say('first',focused()[:80])
    to('^Из папки'); key(23,wait=4); r=snap('lg-pick'); t=texts(r); f=focused(); ok('the like one is first','Первый канал 1' in f,f); ok('the others after it','Разное' in t and 'Все логотипы' in t,t[-500:])
    for i in range(40):
        if 'Другой' in focused(): break
        key(20,wait=.4)
    key(23,wait=4); c=rows(); snap('lg-set'); ok('the picked one is on the channel',c[0]=='yellow' and c[1]=='green',c)
    sh(f'mv {D} /sdcard/Gone'); start(); time.sleep(4); d=rows(); snap('lg-gone'); ok('the folder is gone: the picked one stays, the others are usual',d[0]=='yellow' and d[1] not in ('red','green','blue','yellow','?'),d)
    sh(f'mv /sdcard/Gone {D}'); start(); time.sleep(4); e=rows(); ok('the folder is back',e[:3]==['yellow','green','blue'],e)
    ways(); to('^По ссылке'); key(23,wait=3); snap('lg-link'); key(4,wait=1.5); snap('lg-link-back'); key(4,wait=1.5); say('after',where())
    ways(); to('^Из файла'); key(23,wait=5); snap('lg-file'); say('on top',sh('dumpsys activity activities | grep -E "mResumedActivity|ResumedActivity"')[:200]); key(4,wait=2)
    ways(); r=to('^Вернуть обычный'); ok('the usual one can be taken back',r); key(23,wait=4); g=rows(); snap('lg-usual'); ok('without the own one: the folder\'s again',g[0]=='red',g)
    ok('alive',alive()); journal('logo27')
def pauza27():
    # a recording paused for long goes on from its place, though the server dropped it and sends only from the start (5886)
    fresh(U+'pl.m3u'); bring(); seamless(); calm(); store('live_keys','LEFT=REWIND,RIGHT=FORWARD'); u=lambda x: int(re.search(r'utc=(\d+)',x)[1])
    for m in ('eof','len'):
        open('w/pauza','w').write(m); full(); n=len(srv()); key(*[21]*12,wait=1); time.sleep(12); a=[x for x in opens(n) if 'utc=' in x]
        if not a: ok(f'pause {m}: the archive opens',False,opens(n)); continue
        time.sleep(60); shot(f'pa-{m}-before'); sh('input keyevent 127'); time.sleep(45); shot(f'pa-{m}-paused'); n=len(srv()); sh('input keyevent 126'); time.sleep(75); r=[x.split(' ',1)[1] for x in srv()[n-1:] if 'archive' in x or 'utc=' in x]; b=[x for x in opens(n) if 'utc=' in x]
        say(m,'first',a[-1:],'after',r); key(23,wait=0); snap(f'pa-{m}-after'); ok(f'pause {m}: the server had dropped it',any('dropped' in x for x in srv()),srv()[-6:]); ok(f'pause {m}: it goes on from its place',bool(b) and u(b[-1])-u(a[-1])>=50,[u(x)-u(a[-1]) for x in b])
    os.remove('w/pauza'); store('live_keys',''); say(sh('logcat -d | grep -iE "started over|reconnect|http.*(error|connect)" | tail -40')); ok('alive',alive())
def hud(tag):
    # the player's row: OK shows it, down goes to the tiles, right to their end
    key(23,wait=1.5); r=still_dump(); got=[]
    for i in range(3): got+=[label(n).split('|')[0] or label(n).split('|')[-1] for n in r.iter('node') if label(n)!='|'] if r is not None else []; key(20,wait=.8); (shot(f'{tag}-{i}')); r=still_dump()
    for i in range(12): got.append(focused()); key(22,wait=.5)
    shot(tag+'-end'); return ' / '.join(dict.fromkeys(got))
def film28():
    # the film's buttons, an episode listed twice, the sound in the viewer's language
    cards(); store('info_hide_secs',30); fresh(U+'cards.m3u',2,'fb'); store('info_hide_secs',30); folder(); onfilm('Начало'); key(23,wait=5); key(23,wait=20); t=hud('fb-film'); say('film row',t)
    for w in ('начала','збранн','Звук','корость','ормат','аймер','астройки'): ok('film: '+w,w in t)
def copies():
    f=[f'#EXTINF:-1 group-title="Как делают вещи",{s} сезон {e} серия\n{U}movie/{1000+s*100+e*10+k}.mp4' for s in (1,2) for e in range(1,4) for k in (1,2)]
    open('w/kopii.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+f)+'\n'); fresh(U+'kopii.m3u',2,'cp'); store('info_hide_secs',30)
    r=pull().execute('select count(*),count(distinct seriesId) from episodes').fetchone(); ok('one show of the group, both copies kept',r==(12,1),r)
    goto('Сериалы'); time.sleep(3); key(22,wait=1); ok('the show is called by its group',onfilm('Как делают вещи')); key(23,wait=6); snap('cp-show'); m=len(srv()); key(23,wait=20)
    now=lambda m:list(dict.fromkeys(int(x) for l in srv()[max(0,m-1):] for x in re.findall(r'agent /movie/(\d+)',l)))
    a=now(m); say('plays',a); t=hud('cp-row'); ok('the row has the episodes','Серии' in t,t); key(4,wait=1.5); m=len(srv()); key(87,wait=15); b=now(m); snap('cp-next'); m=len(srv()); key(88,wait=15); c=now(m)
    ok('next steps over the copy',bool(a and b) and a[0]//10==111 and b[-1]//10==112,a,b); ok('and back to the first',bool(c) and c[-1]//10==111,c); snap('cp-after'); ok('alive',alive())
def sound28():
    # English first, Russian second: the app in Russian takes the second by itself, the viewer's own choice stays
    subprocess.run('ffmpeg -y -loglevel error -f lavfi -i testsrc2=size=1280x720:rate=25 -f lavfi -i sine=440 -f lavfi -i sine=880 -t 60 -map 0:v -map 1:a -map 2:a -c:v libx264 -preset veryfast -profile:v main -bf 0 -g 50 -sc_threshold 0 -b:v 2500k -c:a aac -metadata:s:a:0 language=eng -metadata:s:a:1 language=rus -f mpegts w/two.ts',shell=True)
    open('w/zvuk.m3u','w',encoding='utf8').write(f'#EXTM3U\n#EXTINF:-1 group-title="Кино",Две дорожки\n{U}live/900.ts\n#EXTINF:-1 group-title="Кино",Другой\n{U}live/1.ts\n')
    # OK opens the window of the sound by itself: the cursor stands on the track that plays
    fresh(U+'zvuk.m3u'); eng=ENG28; eng.endswith('ONLY') and store('live_engine',eng); eng=='VLC' and bring(); store('live_keys','OK=AUDIO')
    def window(tag):
        key(23,wait=3); t=''
        for i in range(4):
            t=texts(still_dump())
            if 'Звуковая дорожка' in t: break
            time.sleep(2)
        f=focused(); snap('sd-'+tag); key(4,wait=2); return t,f
    full(); time.sleep(6); t,f=window('first'); ok('both sounds are listed','усск' in t and 'нглийск' in t,t[:300]); ok("the app's language plays by itself",'усск' in f,f)
    key(23,wait=3); key(19,wait=1); key(23,wait=3); t,f=window('picked'); ok('the other one is taken by hand','нглийск' in f,f)
    key(4,wait=2); m=len(srv()); start(); key(23,wait=7); shot('sd-start'); 'Звуковая дорожка' in texts(still_dump()) or key(23,wait=9); 'Звуковая дорожка' in texts(still_dump()) and key(4,wait=3); t,f=window('again'); o=opens(m); ok('the same channel after a new start',bool(o) and ' 900' in o[-1],o); ok('and stays after a new start','нглийск' in f,f)
    say('engine',sh("logcat -d | grep -aoiE 'opening .{0,60}(vlc|exo|mpv)[^ ]*|engine=[a-z]+' | sort | uniq -c | sort -rn | head -5")); ok('alive',alive())
ENG28=''
def sound28exo():
    global ENG28; ENG28='EXO_ONLY'; sound28()
def sound28mpv():
    global ENG28; ENG28='MPV_ONLY'; sound28()
def sound28vlc():
    global ENG28; ENG28='VLC'; sound28()
def back28():
    # Back in the channel list: to the channel that was on (as before), or, when chosen so, out of the app by the second press
    fresh(U+'pl.m3u')
    full(); ok('usual: the picture leads to the list',tolist() and on()); n=len(srv()); key(4,wait=7); snap('b28-return'); ok('usual: the list leads to the channel',on() and not listed(),opens(n))
    tolist(); sh('input keyevent 4; sleep 0.6; input keyevent 4'); time.sleep(4); ok('usual: two presses from the list close the app',not on())
    store('back_to_channel',False); full(); tolist(); key(4,wait=.1); shot('b28-ask'); time.sleep(6); ok('chosen: one press stays in the list',on() and listed()); snap('b28-stays')
    sh('input keyevent 4; sleep 0.6; input keyevent 4'); time.sleep(4); ok('chosen: the second press closes the app',not on())
    store('back_to_channel',True); full(); tolist(); key(4,wait=7); ok('and back to the usual again',on() and not listed())
    store('live_keys','BACK=CHANNEL_LIST'); full(); shot('b28-job-0'); key(4,wait=4); t=texts(still_dump()); snap('b28-job'); ok("a job on Back: the player's list opens over the picture",len(re.findall(NAMES,t))>=5 and 'Ваши каналы' not in t,t[:200])
    key(4,wait=4); ok('a job on Back: the second one leaves the picture',on() and listed()); store('live_keys','')
    for w,k in (('Exit',111),('Back',4)):
        start(); a=menu16(); key(k,wait=3); t=texts(still_dump()); snap('b28-menu-'+w); ok(w+' closes the menu of a channel and only it',a and 'Упорядочить' not in t and on(),a,t[:100])
    ok('alive',alive())
exit28=exit16

def hall():
    # the films of the library: name -> source
    import urllib.request,json
    q=urllib.request.Request('https://nutrokstore.xyz/skmate/tv/kino/v1.json',headers={'User-Agent':'Mozilla/5.0'})
    for i in range(8):
        try: return json.loads(urllib.request.urlopen(q,timeout=30).read())['films']
        except OSError as e: say('hall again',repr(e)); time.sleep(10)
    raise RuntimeError('no hall')
def tohall():
    for n in (1,2,3,0):
        start(); away(n); t=texts(still_dump())
        if 'Источник' in t and 'Категория' in t: snap('kn-first'); return True
        say('  place',n,t[:200])
    snap('kn-lost'); return False
def moving30(tag,secs=100):
    # without a hardware decoder the first engine gives up here and the second one starts later
    t=time.time(); d=0
    while time.time()-t<secs:
        d=differs(tag,4)
        if d>.004: break
    say(tag,'moves after',round(time.time()-t),'s',d); return d
def differs(tag,secs=5):
    a=picture(); shot(tag+'-a'); time.sleep(secs); b=picture(); shot(tag+'-b'); return a is not None and b is not None and float((np.abs(a.astype(int)-b.astype(int)).max(2)>24).mean())
def kino30():
    F=hall(); say('films',len(F),[k for k in F[0]]); name=lambda x:x.get('n') or x.get('t') or ''; world={name(x) for x in F if x.get('s')=='world'}; say('world',len(world),list(world)[:5])
    cards(); fresh(U+'cards.m3u',2,'kn'); ok('the library is one place in the menu',tohall()); time.sleep(6); r=snap('kn-top'); t=texts(r); ok('the rows are there','Топ-10' in t and 'Студии' in t,t[:400]); memory('kn')
    seen=[]; was=''
    for i in range(24):
        key(20,wait=1.2); f=focused(); seen.append(f[:60])
        if i<8 or i%5==0: snap(f'kn-row{i}')
        if f and f==was: break
        was=f
    say('down',seen); ok('the cursor goes down the rows',len(set(seen))>10,len(set(seen))); memory('kn-foot')
    for i in range(len(seen)+2): key(19,wait=.35)
    snap('kn-up'); ok('and up again to the head',(lambda t:'Топ-10' in t and 'Студии' in t)(texts(still_dump())),focused()[:80])
    # the source: world classics, the first film plays
    n=find(still_dump(),'^Источник'); ok('the filter of sources',n is not None)
    if n is not None: tap(n); snap('kn-from'); ok('world classics are a source',press('^Мировая классика',10)); time.sleep(4); snap('kn-world')
    for i in range(5):
        f=focused()
        if any(w and w in f for w in world): break
        key(20,wait=1)
    f=focused(); ok('a classic film has the cursor',any(w and w in f for w in world),f[:100]); key(23,wait=7); r=snap('kn-page'); f=focused(); ok('its page, the cursor on Watch','мотреть' in f or 'родолжить' in f,f[:80])
    key(23,wait=20); d=moving30('kn-play'); ok('a classic plays',d>.004,d); key(4,wait=2); 'мотреть' in texts(still_dump()) or 'родолжить' in texts(still_dump()) or key(4,wait=3); snap('kn-after'); key(4,wait=3); f=focused(); ok('Back: the same card',any(w and w in f for w in world),f[:100]); snap('kn-grid')
    # a film of a studio: YouTube may refuse the address of this machine, so the picture only
    ok('the hall again',tohall()); n=find(still_dump(),'^Источник'); n is not None and (tap(n),press('^Киностудии',10)); time.sleep(4); key(20,wait=1); key(20,wait=1); say('studio film',focused()[:80]); key(23,wait=7); snap('kn-studio'); key(23,wait=25); say('moves',differs('kn-tube')); say(texts(still_dump())[:300]); key(4,4,wait=3); ok('alive',alive())
def kino30b(): kino30()
def kinow():
    # the first entry only: where the cursor stands
    cards(); fresh(U+'cards.m3u',2,'kw')
    for i in range(4):
        start(); away(1); time.sleep(16); t=texts(snap(f'kw-{i}')); ok(f'entry {i}: the head is in sight','Топ-10' in t or 'Продолжить' in t,t[:200]); f=focused(); ok(f'entry {i}: the cursor is on the first film','Интерстеллар' in f,f[:80]); key(22,wait=2); g=focused(); ok(f'entry {i}: the right key goes on','Начало' in g,g[:80])
def kinowb(): kinow()
def okno30():
    # a zoom that cuts the picture: the video may not come out of its small window under the pages of the app (6281)
    def colour(tag):
        time.sleep(3); i=picture(); cv2.imwrite(OUT+f'/ok-{tag}.jpg',cv2.resize(i,(960,540))); a=i[::3,::3].astype(int); return round(float(((a.max(2)-a.min(2))>90).mean()),4)
    fresh(U+'pl.m3u'); base={}
    def window():
        # the last channel may be on by itself, and one more OK would open the full screen
        start(); onrow(); time.sleep(8); c=colour('try')
        if c<.05: key(23,wait=9)
    for z in ('FIT','ORIGINAL','SCALE_135','FILL'):
        store('default_zoom',z); got={}
        window(); got['window']=colour(z+'-window'); say('list',onlist()); away(-2); got['settings']=colour(z+'-settings'); key(20,23,wait=3); got['deeper']=colour(z+'-deeper')
        window(); key(21,wait=4); got['groups']=colour(z+'-groups')
        say(z,got); base=base or got
        for k in got: ok(f'{z} {k}: the video stays in its window',.02<got[k]<=base[k]*1.12+.01,got[k],'whole',base[k])
    ok('alive',alive())
def tel30():
    cards(); phone(U+'cards.m3u'); snap('tk-start'); ok('the tab of the library',tab('Кино|Медиатека')); time.sleep(8); r=snap('tk-top'); t=texts(r); ok('the rows are there','Топ-10' in t,t[:400])
    for i in range(5): sh('input swipe 540 1800 540 700 500'); time.sleep(3); snap(f'tk-{i}')
    sh('input swipe 540 700 540 2200 200;'*4); time.sleep(3); ok('the sources',go('^Источник|[|]Источник','tk-from',wait=3)); ok('world classics',go('^Мировая классика','tk-world',wait=5))
    F=hall(); w=[x.get('n') or x.get('t') or '' for x in F if x.get('s')=='world']; r=still_dump(); hit=next((n for n in r.iter('node') if any(x and label(n).split('|')[0].startswith(x) for x in w)),None); ok('a film to open',hit is not None)
    if hit is not None: tap(hit); time.sleep(5); snap('tk-page'); ok('watch',go('мотреть',None,wait=25)); d=moving30('tk-play'); ok('a classic plays on the phone',d>.004,d); key(4,wait=3); snap('tk-after')
    ok('alive',alive())
def vid(): vid_(1)
def vid2(): vid_(2)
def vid_(half):
    # the light look, before and after: the same steps on both apks, the screen as it is, at its full size
    tag=os.environ.get('TV','x')
    def png(n): time.sleep(1.5); open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); say('png',n)
    def lost(): return [l for l in sh('logcat -d -b crash').split('\n') if P in l][:3]
    def frames(what,n,go):
        sh(f'dumpsys gfxinfo {P} reset >/dev/null')
        for i in range(n): go()
        t=sh(f'dumpsys gfxinfo {P}'); say('FRAMES',tag,what,' '.join(re.sub(r'\s+',' ',x.strip())+';' for x in t.split('\n') if re.search(r'Total frames|Janky frames|50th|90th|95th|99th',x)))
    fresh(U+'rich.m3u'); time.sleep(30)
    for th in ('DARK','LIGHT') if half==1 else ():
        t=th.lower(); store('theme_mode',th); store('player_panel_columns',False); start(); key(20,20,wait=2); time.sleep(6); png(f'{t}-01-kanaly')
        key(21,wait=3); png(f'{t}-02-kategorii'); say('focus in the categories',focused()[:120])
        key(21,wait=3); png(f'{t}-03-kategorii-menu'); key(4,wait=3); png(f'{t}-04-menu-zakryto'); key(4,wait=3); png(f'{t}-05-spisok'); f=focused(); ok(f'{t}: back closed the menu, then the categories',bool(re.match(r'\d+ ',f)),f[:120])
        # Settings (More): the way in, the menu over it, a page of it, and out again
        away(-2); time.sleep(2); png(f'{t}-06-nastroiki'); a=focused(); ok(f'{t}: a row of Settings has the focus',a not in ('','?'),a[:120])
        n=sh('date +%s'); m=len(srv()); key(21,wait=3); png(f'{t}-07-nastroiki-menu'); key(4,wait=3); b=focused(); ok(f'{t}: back from the menu onto the same row',a==b,a[:80],'|',b[:80])
        key(20,20,20,wait=.6); key(23,wait=5); png(f'{t}-08-stranica'); key(20,20,wait=.6); png(f'{t}-09-stranica-stroka'); key(4,wait=4); png(f'{t}-10-nazad'); key(4,wait=6); png(f'{t}-11-kanaly-snova'); ok(f'{t}: back to the channels',onlist(),focused()[:120])
        say('opened meanwhile',opens(m))
        # the player's own list, two columns and three
        for col in (False,True):
            c='3k' if col else '2k'; store('player_panel_columns',col); store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=5); png(f'{t}-12-pleer-{c}'); key(21,wait=3); png(f'{t}-13-pleer-{c}-kategorii'); key(21,wait=3); png(f'{t}-14-pleer-{c}-menu'); key(4,wait=2); key(4,wait=2); ok(f'{t} {c}: alive',alive())
        store('live_keys',''); start(); key(20,20,wait=2); time.sleep(6); png(f'{t}-15-3k-kanaly'); key(21,wait=3); png(f'{t}-16-3k-kategorii'); key(20,20,wait=2.5); png(f'{t}-17-3k-kategorii-vniz'); key(4,wait=3); store('player_panel_columns',False)
    if half==1: ok('no crash',not lost(),lost()); return
    # the picture larger, and three columns with it: the categories end where the list does
    store('theme_mode','DARK')
    for share in (65,75):
        flag('panel_w_live_on',True); store('live_stage_sheet',25); store('live_stage_list',100-share); store('live_stage_preview',share); start(); key(20,20,wait=2); time.sleep(6); png(f'okno-{share}-1-kanaly'); key(21,wait=3); png(f'okno-{share}-2-kategorii'); key(21,wait=3); png(f'okno-{share}-3-menu')
    flag('panel_w_live_on',False)
    # a mouse: Back beside the title, a click beside the panels
    store('theme_mode','DARK'); start(); away(-2); sh('input mouse swipe 1500 700 1500 720 100'); time.sleep(1.5); png('mysh-01-nastroiki'); sh('input mouse tap 81 99'); time.sleep(5); png('mysh-02-posle-strelki')
    if tag!='do': r=dump(); ok('mouse: the arrow leads back to the channels',r is not None and 'Поиск по всем настройкам' not in texts(r))
    start(); key(20,20,wait=2); key(21,wait=3); sh('input mouse tap 1300 900'); time.sleep(3); png('mysh-03-ryadom-s-kategoriyami'); r=texts(dump()); say('after the click',r[:200])
    # Arabic: the menu and the categories come from the right
    lang('ar'); start(); key(20,20,wait=2); time.sleep(4); key(22,wait=3); png('ar-01-kategorii'); key(22,wait=3); png('ar-02-kategorii-menu'); key(4,4,wait=2); key(22,22,22,wait=1.2); key(*[20]*14,wait=.3); key(19,wait=.5); key(23,wait=6); png('ar-03-nastroiki'); lang('ru')
    # the frames of the same moves
    sh('settings put global animator_duration_scale 1'); start(); key(20,20,wait=2); time.sleep(8)
    frames('categories x20',20,lambda: key(21,22,wait=.7)); key(21,wait=1.5); frames('menu x20',20,lambda: key(21,22,wait=.7)); key(4,4,wait=2); start(); away(-2); frames('menu over settings x20',20,lambda: key(21,22,wait=.7))
    ok('no crash',not lost(),lost()); ok('alive at the end',alive())
def palec():
    tag=os.environ.get('TV','x')
    def png(n): time.sleep(1.5); open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); say('png',n)
    fresh(U+'rich.m3u'); time.sleep(30); store('theme_mode','DARK')
    # a finger: the menu with nothing open brings the categories, a tap on a group opens it, a tap beside closes both
    start(); key(20,20,wait=2); sh('input tap 1000 110'); time.sleep(3); png('palec-01-kanaly'); r=still_dump(); say('buttons',[label(x) for x in r.iter('node') if 'Меню' in label(x)] if r is not None else None); bar=picture()[60:1000,0:140]; ok('finger: the buttons are there',float(bar.max(axis=2)[340:680].mean())>40,float(bar.max(axis=2)[340:680].mean()))
    def menu(): sh('input tap 75 420'); time.sleep(3)
    if True:
        menu(); png('palec-02-menu'); r=still_dump(); t=texts(r); say('with the menu',t[:160]); g=find(r,'^Спорт[|]') if r is not None else None
        if tag!='do': ok('finger: the menu brings the categories',g is not None)
        if g is not None: tap(g); time.sleep(2); png('palec-03-sport'); t=texts(still_dump()); ok('finger: a group picked beside the menu closes both','Избранное' not in t,t[:160])
        menu(); key(22,wait=2); png('palec-04-vpravo'); f=focused(); ok('finger: right from the menu is back on a channel',bool(re.match(r'\d+ ',f)),f[:120])
    ok('alive',alive())
def dve():
    # Settings in two columns: the list on the left, the section under the cursor on the right
    tag=os.environ.get('TV','x')
    def png(n): time.sleep(1.2); open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); say('png',n)
    def shown(): return texts(still_dump())
    fresh(U+'rich.m3u'); time.sleep(20); put('look','<string name="interface_look">FULL</string>')
    for th in ('DARK','LIGHT'):
        t=th.lower(); store('theme_mode',th); start(); away(-2); time.sleep(1); png(f'{t}-n1-bystrye'); a=focused()
        key(20,20,wait=.7); png(f'{t}-n2-pleylisty'); r=shown(); ok(f'{t}: the rows stand beside the list','Плейлисты' in r and 'EPG' in r,r[:300])
        key(20,20,20,wait=.7); png(f'{t}-n3-vid'); f=focused(); r=shown(); v={'DARK':'Тёмная','LIGHT':'Светлая'}[th]; ok(f'{t}: the values are seen before it is opened',v in r and '#' in r,r[-400:]); key(22,wait=4); png(f'{t}-n4-vid-otkryt'); g=focused(); ok(f'{t}: right goes into the section',g not in ('','?',f),f[:60],'|',g[:60]); r=shown(); ok(f'{t}: the list stays on the left','Плейлисты' in r,r[:200])
        key(20,wait=.6); key(21,wait=3); h=focused(); ok(f'{t}: left goes back onto the same line',h==f,f[:60],'|',h[:60]); png(f'{t}-n5-nazad')
        key(21,wait=2.5); png(f'{t}-n6-menu'); key(4,wait=2); h=focused(); ok(f'{t}: the menu and back',h==f,h[:60])
        key(20,20,20,wait=.7); png(f'{t}-n7-pleer'); key(23,wait=4); png(f'{t}-n8-pleer-otkryt'); key(4,wait=3)
        key(*[20]*9,wait=.4); time.sleep(1); png(f'{t}-n9-pomosch'); key(23,wait=3); png(f'{t}-n10-pomosch-otkryta'); key(4,wait=2)
    store('theme_mode','DARK'); start(); away(-2); key(20,20,wait=.6); key(23,wait=3); f=focused(); key(23,wait=4); png('dark-n11-vtoroy-uroven'); key(21,wait=3); g=focused(); ok('left on a deeper page is one step back',f==g,f[:60],'|',g[:60]); key(4,wait=2)
    # the pages beside the list ask for the focus themselves (the design, the profile): it stays on the list
    start(); away(-2); time.sleep(1)
    for i,w in enumerate(('Быстрые','Мой профиль','Плейлисты','Телегид','Дизайн','Внешний вид','Вид экрана','Категории','Настройки плеера','Качество','Аудио','Эфир','Мультиэкран','Общие','Резервные','Синхронизация','Пульт','Как польз','О прилож')):
        time.sleep(2); f=focused(); png(f'ryad-{i:02d}'); ok(f'the cursor stays on the list: {w}',f.startswith(w[:6]) or w[:6] in f,f[:80]); key(20,wait=.5)
    start(); away(-2); key(20,20,wait=.6); key(23,wait=3)
    # a mouse: a section on the left opens at once, then the picture on the right of the list does
    key(23,wait=3); sh('input mouse swipe 1500 700 1500 720 100'); r=dump(); n=find(r,'^Дизайн') if r is not None else None; ok('mouse: the section is there',n is not None)
    if n is not None: tap(n); time.sleep(3); png('mysh-n1-dizayn'); t=shown(); ok('finger: a tap on the left opens that section','Простой список каналов' in t,t[-300:])
    key(4,wait=3); png('mysh-n2-spisok'); t=shown(); ok('finger, then Back of the remote: the list at once','Поиск по всем настройкам' in t and 'Простой список каналов' not in t,t[-300:]); key(20,wait=1); say('then down',focused()[:80])
    def ar(): lang('ar'); start(); key(*[22]*4,wait=1.2); key(*[20]*14,wait=.3); key(19,wait=.6); key(23,wait=6)
    ar(); key(20,20,wait=.7); png('ar-n1-spisok'); a=focused(); key(21,wait=4); png('ar-n2-otkryt'); b=focused(); key(22,wait=3); ok('arabic: the sides are swapped',a not in ('','?') and b!=a and focused()==a,a[:60],'|',b[:60],'|',focused()[:60])
    # the light look: one list in the middle, the page in its place
    lang('ru'); put('look','<string name="interface_look">LIGHT</string>')
    for th in ('DARK','LIGHT'):
        t=th.lower(); store('theme_mode',th); start(); away(-2); time.sleep(1); png(f'legkiy-{t}-1-spisok'); key(20,20,20,20,20,wait=.7); f=focused(); r=dump(); n=find(r,'^Внешний вид') if r is not None else None; say('light: the line',box(n) if n is not None else None)
        key(22,wait=4); png(f'legkiy-{t}-2-otkryt'); g=focused(); ok(f'light look, {t}: right opens the page',g not in ('','?',f),g[:60]); q=shown(); ok(f'light look, {t}: the page alone','Поиск по всем настройкам' not in q,q[-200:])
        key(4,wait=3); ok(f'light look, {t}: Back onto the same line',focused()==f,focused()[:60]); key(21,wait=2.5); png(f'legkiy-{t}-3-menu')
    ok('alive',alive())
def para():
    # every section beside the list and the same section opened: nothing but the cursor may differ
    tag=os.environ.get('TV','x')
    def png(n): time.sleep(1.2); open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); return cv2.imread(f'out/{n}-{tag}.png')
    fresh(U+'rich.m3u'); time.sleep(20); store('theme_mode','DARK'); put('look','<string name="interface_look">FULL</string>'); start(); away(-2); time.sleep(3)
    for i in range(19):
        a=png(f'p{i:02d}-ryadom'); f=focused(); key(22,wait=4); b=png(f'p{i:02d}-otkryt'); d=(abs(a.astype(int)-b.astype(int)).max(2)>25)[60:,740:]
        y=[int(v)+60 for v in d.any(1).nonzero()[0]]; g=[]
        for v in y:
            if g and v-g[-1][1]<12: g[-1][1]=v
            else: g.append([v,v])
        say('PARA',i,f[:30],'differs at',g); key(4,wait=3); same=focused()==f
        if not same: say('PARA',i,'the cursor is on',focused()[:40]); start(); away(-2); key(*[20]*i,wait=.6); time.sleep(1)
        key(20,wait=1.5)
    ok('alive at the end',alive())
def ramka():
    # the frame around the chosen item in another width or colour: every start and every screen, on the published apk
    tag=os.environ.get('TV','x'); isphone='phone' in tag; res=[]
    def png(n): b=adb('exec-out','screencap -p',out=True); i=cv2.imdecode(np.frombuffer(b,np.uint8),1); cv2.imwrite(f'out/{n}-{tag}.jpg',cv2.resize(i,None,fx=.5,fy=.5)) if i is not None else say('no picture',n)
    def go_on(): front() if isphone else start()
    def fell(what):
        c=sh('logcat -d -b crash'); a=sh(f'logcat -d | grep -E "ANR in {P}" | head -5'); bad=P in c or bool(a) or not alive()
        if bad:
            open(f'out/crash-{len(res)}-{tag}.txt','a').write(what+'\n'+c+'\n'+a+'\n'+sh(f'logcat -d -t 400')); say('CRASH',tag,what,(c or a)[:2500]); png(f'crash-{len(res)}'); sh('logcat -b crash -c; logcat -c')
        res.append((what,bad)); say('STEP',tag,what,'CRASH' if bad else 'ok'); return bad
    def tour(w,short=False):
        go_on(); time.sleep(6)
        if fell(w+': start'): go_on(); time.sleep(8); fell(w+': the second start'); return
        png('t-'+re.sub('[^A-Za-z0-9]','_',w))
        if isphone:
            for what,act in (('open a channel',lambda:(sh('input tap 540 900'),time.sleep(8))),('back',lambda:key(4,4,wait=2)),('keys',lambda:key(20,20,20,61,61,wait=.8)),('front',lambda:front())):
                act(); 
                if fell(w+': '+what): return
            return
        steps=[('list',lambda:key(20,20,20,19,wait=.6)),('categories',lambda:key(21,20,20,wait=1)),('menu',lambda:key(21,20,20,19,wait=1)),('back',lambda:key(4,4,wait=1.5)),('preview',lambda:key(20,23,wait=5)),('player',lambda:key(23,wait=6)),('player hud',lambda:key(23,22,22,21,20,20,wait=1.2)),('player list',lambda:key(4,21,20,21,20,wait=1.5)),('out',lambda:(start(),time.sleep(4)))]
        if not short:
            steps+=[(f'section {n}',lambda n=n:(away(n),key(20,20,22,22,20,19,wait=.8),key(4,4,wait=1),start())) for n in (1,2,3,4)]
            steps+=[('settings',lambda:(away(-2),key(20,20,20,23,20,20,wait=1),key(4,wait=1)))]
        for what,act in steps:
            act()
            if fell(w+': '+what): return
    phone(U+'rich.m3u') if isphone else fresh(U+'rich.m3u'); time.sleep(30); sh('logcat -b crash -c; logcat -c'); flag('update_check_on_start',False); go_on(); time.sleep(5); fell('usual: start'); png('usual')
    # by hand, as the viewer did it
    if not isphone and 'light' not in tag:
        try:
            goto(SET); key(*[19]*15,wait=.3); say('to the row',to('^Внешний вид','^Подсветка фокуса')); png('row'); key(23,wait=4); png('popup'); r=still_dump(); say('popup',texts(r)[-500:] if r is not None else None)
            n=None
            for pat in ('Тонк','^1 (dp|dip|пикс)','^1[|]'):
                n=find(r,pat) if r is not None else None
                if n is not None: break
            say('thin',n is not None)
            if n is not None: tap(n); time.sleep(3); png('thin'); fell('thin by hand'); key(4,wait=2); key(20,20,wait=1); fell('after thin'); sh(f'am force-stop {P}'); tour('thin by hand, new start',short=True)
        except Exception as e: say('by hand',repr(e))
    for th in ('DARK','LIGHT') if isphone else ('LIGHT',) if 'light' in tag else ('DARK',):
        store('theme_mode',th)
        for w,hx in ((1,''),(4,''),(6,''),(2,'#F5B400'),(1,'#F5B400')):
            store('focus_highlight_width',w); store('focus_highlight_color',hx); tour(f'{th} {w} {hx or "none"}',short=not(w==1 and not hx))
    store('focus_highlight_color',''); store('focus_highlight_width',1)
    for m in ('LAST_CHANNEL','FAVORITES'):
        flag('resume_last_channel',True); store('startup_mode_1',m); go_on(); time.sleep(10); fell('1: start with '+m); png('start-'+m)
    for v in (0,3,99): store('focus_highlight_width',v); go_on(); time.sleep(6); fell(f'odd width {v}')
    long('focus_highlight_width',1); go_on(); time.sleep(8); fell('the width kept as a long')
    say('RAMKA',tag,'crashed:',[a for a,b in res if b] or 'none','of',len(res)); ok('nothing crashed',not any(b for _,b in res))
def ramka4(): ramka3(only=True)
def ramka3(only=False):
    # the published 2.9.33 over a 2.9.32 that went down: the start, the colour changed by the remote, a backup with its own colour, the guide
    import zipfile
    tag=os.environ.get('TV','x'); res=[]; CP=f'{D}/files/kopiya'
    def png(n): b=adb('exec-out','screencap -p',out=True); i=cv2.imdecode(np.frombuffer(b,np.uint8),1); cv2.imwrite(f'out/{n}-{tag}.jpg',i) if i is not None else say('no picture',n)
    def kept(k):
        # the value as it lies in the settings file, the last one written
        b=adb('exec-out',f'cat {D}/files/datastore/owntv_settings.preferences_pb',out=True); i=b.rfind(b'\x0a'+bytes([len(k)])+k.encode()+b'\x12')
        if i<0: return None
        i+=3+len(k); n=b[i]; v=b[i+1:i+1+n]; return v[2:].decode('utf8','replace') if v[:1]==b'\x2a' else v[1] if v[:1]==b'\x18' else v.hex()
    def fell(what):
        c=sh('logcat -d -b crash'); a=sh(f'logcat -d | grep -E "ANR in {P}" | head -5'); bad=P in c or bool(a) or not alive()
        if bad: open(f'out/crash-{len(res)}-{tag}.txt','a').write(what+'\n'+c+'\n'+a); say('CRASH',tag,what,(c or a)[:1500]); png(f'crash-{len(res)}'); sh('logcat -b crash -c; logcat -c')
        res.append((what,bad)); say('STEP',tag,what,'CRASH' if bad else 'ok'); return bad
    def walk(w):
        for what,act in (('start',lambda:(start(),time.sleep(6))),('list',lambda:key(20,20,20,19,wait=.6)),('categories',lambda:key(21,20,20,wait=1)),('menu',lambda:key(21,20,20,19,wait=1)),('back',lambda:key(4,4,wait=1.5)),('preview',lambda:key(20,23,wait=5)),('player',lambda:key(23,wait=6)),('player hud',lambda:key(23,22,22,21,20,20,wait=1.2)),('player list',lambda:key(4,21,20,21,20,wait=1.5))):
            act()
            if fell(w+': '+what): return True
        return False
    def restore(w,hx,width):
        json.dump({'version':25,'sections':['SETTINGS'],'settings':{'focus_highlight_color':hx,'focus_highlight_width':width}},open('backup.json','w'))
        zipfile.ZipFile('ramka.own','w').write('backup.json'); sh(f'mkdir -p {CP}'); adb('push','ramka.own',f'{CP}/ramka.own'); o=sh(f'stat -c %U:%G {D}'); sh(f'chown -R {o} {CP}; restorecon -R {CP}')
        long('last_backup_at',int(time.time()*1000)); store('last_backup_path',f'{CP}/ramka.own'); goto(SET); key(*[19]*15,wait=.3); to('^Резервн'); key(23,wait=5); png('kopiya-stranica-'+w)
        a=press('^ramka',15); time.sleep(4); see('^Что восстановить',4) or key(23,wait=4); png('kopiya-'+w); b=press('^Восстановить$|^Восстановить[|]$',10); time.sleep(8); png('kopiya-posle-'+w); bad=fell(w+': the backup restored')
        c=(kept('focus_highlight_color'),kept('focus_highlight_width')); say('KOPIYA',tag,w,'found',a,'pressed',b,'stored',c); return bad,c
    fresh(U+'rich.m3u'); time.sleep(30); sh('logcat -b crash -c; logcat -c'); flag('update_check_on_start',False); store('theme_mode','DARK')
    say('before',sh(f'dumpsys package {P} | grep -E "versionName"'))
    bad,c=restore('old','#F5B400',4); bad=bad or walk('old, after the backup')
    say('OLD WITH THE BACKUP',tag,'CRASH' if bad else 'no crash')
    store('focus_highlight_width',1); store('focus_highlight_color',''); down=walk('old, thin'); ok('2.9.32 went down before the update',down); res.clear()
    say('over it',adb('install','-r','f/next.apk')); v=sh(f'dumpsys package {P} | grep -E "versionName"'); say('version',v); ok('the published 2.9.33 is in place',os.environ.get('WANT','2.9.33') in v,v); sh('logcat -b crash -c; logcat -c')
    ok('opens with the settings that closed it',not walk('over it, thin') and kept('focus_highlight_width')==1,kept('focus_highlight_width')); png('poverh')
    was=None
    if not only:
        # the colour by the remote: the popup stands on the first circle, the next ones are to the right
        def popup(): goto(SET); key(*[19]*15,wait=.3); a=to('^Внешний вид','^Подсветка фокуса'); key(23,wait=4); return a
        ok('the popup is there',popup()); png('cvet-0')
        for n,want in ((1,'yellow'),(2,'white'),(3,'the third')):
            key(22,wait=.6); key(23,wait=2.5); got=kept('focus_highlight_color'); png(f'cvet-{n}'); fell(f'colour by hand {n}'); ok(f'colour {n} is written at once',bool(got) and got!=was,want,got); was=got
        ok('the button is there',press('^Использовать этот цвет',10)); time.sleep(3); png('cvet-gotov'); fell('colour kept'); ok('the colour stays after the button',kept('focus_highlight_color')==was,was)
        bad=walk('own colour, new start'); png('cvet-novyy-start'); ok('and after a new start',not bad and kept('focus_highlight_color')==was,kept('focus_highlight_color'),was)
    bad,c=restore('new','#F5B400',4); ok('the backup gives its own colour and width',c==('#F5B400',4),c); ok('no crash with it',not bad and not walk('after the backup')); start(); key(20,20,wait=1); png('kopiya-spisok')
    # the guide with the frame
    start(); time.sleep(4); a=press('^Вид телегида',12); time.sleep(8); key(20,20,22,wait=1); png('telegid'); fell('guide'); key(22,22,20,wait=1); png('telegid-2'); fell('guide, further'); ok('the guide is there',a)
    say('RAMKA',tag,'crashed:',[a for a,b in res if b] or 'none','of',len(res)); ok('nothing crashed after the update',not any(b for _,b in res))
    # the crashes of the old one are not of the new one
    sh('logcat -b crash -c')
def ramka2():
    # the frame around the chosen item in another width or colour: every start and every screen, on the published apk
    tag=os.environ.get('TV','x'); isphone='phone' in tag; res=[]
    def png(n): b=adb('exec-out','screencap -p',out=True); i=cv2.imdecode(np.frombuffer(b,np.uint8),1); cv2.imwrite(f'out/{n}-{tag}.jpg',cv2.resize(i,None,fx=.5,fy=.5)) if i is not None else say('no picture',n)
    def go_on(): front() if isphone else start()
    def fell(what):
        c=sh('logcat -d -b crash'); a=sh(f'logcat -d | grep -E "ANR in {P}" | head -5'); bad=P in c or bool(a) or not alive()
        if bad:
            open(f'out/crash-{len(res)}-{tag}.txt','a').write(what+'\n'+c+'\n'+a+'\n'+sh(f'logcat -d -t 400')); say('CRASH',tag,what,(c or a)[:2500]); png(f'crash-{len(res)}'); sh('logcat -b crash -c; logcat -c')
        res.append((what,bad)); say('STEP',tag,what,'CRASH' if bad else 'ok'); return bad
    def tour(w,short=False):
        go_on(); time.sleep(6)
        if fell(w+': start'): go_on(); time.sleep(8); fell(w+': the second start'); return
        png('t-'+re.sub('[^A-Za-z0-9]','_',w))
        if isphone:
            for what,act in (('open a channel',lambda:(sh('input tap 540 900'),time.sleep(8))),('back',lambda:key(4,4,wait=2)),('keys',lambda:key(20,20,20,61,61,wait=.8)),('front',lambda:front())):
                act(); 
                if fell(w+': '+what): return
            return
        steps=[('list',lambda:key(20,20,20,19,wait=.6)),('categories',lambda:key(21,20,20,wait=1)),('menu',lambda:key(21,20,20,19,wait=1)),('back',lambda:key(4,4,wait=1.5)),('preview',lambda:key(20,23,wait=5)),('player',lambda:key(23,wait=6)),('player hud',lambda:key(23,22,22,21,20,20,wait=1.2)),('player list',lambda:key(4,21,20,21,20,wait=1.5)),('out',lambda:(start(),time.sleep(4)))]
        if not short:
            steps+=[(f'section {n}',lambda n=n:(away(n),key(20,20,22,22,20,19,wait=.8),key(4,4,wait=1),start())) for n in (1,2,3,4)]
            steps+=[('settings',lambda:(away(-2),key(20,20,20,23,20,20,wait=1),key(4,wait=1)))]
        for what,act in steps:
            act()
            if fell(w+': '+what): return
    phone(U+'rich.m3u') if isphone else fresh(U+'rich.m3u'); time.sleep(30); sh('logcat -b crash -c; logcat -c'); flag('update_check_on_start',False); go_on(); time.sleep(5); fell('usual: start'); png('usual')
    # the published one is left with a thin frame, then the mended one is put over it, nothing cleared
    store('focus_highlight_width',1); go_on(); time.sleep(8); say('PUBLISHED with a thin frame',tag,'CRASH' if fell('published, thin: start') else 'opens')
    before=len(res); say('over it',adb('install','-r','f/next.apk')); say('version',sh(f'dumpsys package {P} | grep -E "versionName|lastUpdateTime"')); sh('logcat -b crash -c; logcat -c')
    tour('mended over it, thin',short=False)
    if not isphone:
        # changed on the go, by hand
        goto(SET); key(*[19]*15,wait=.3); say('to the row',to('^Внешний вид','^Подсветка фокуса')); key(23,wait=4); png('popup')
        for pat in ('^Тонкая','^Толстая','^Очень','^Обычная','^Тонкая'):
            r=still_dump(); n=None if r is None else find(r,pat); say('width',pat,n is not None)
            if n is not None: tap(n); time.sleep(2); fell('by hand '+pat); png('popup-'+str(len(res)))
        r=still_dump(); say('popup',texts(r)[-600:] if r is not None else None)
        for pat in ('^Жёлт','^Бел','^Зел','^Голуб','^Крас'):
            r=still_dump(); n=None if r is None else find(r,pat); say('colour',pat,n is not None)
            if n is not None: tap(n); time.sleep(2); fell('by hand '+pat)
        png('popup-colour'); key(4,wait=3); key(20,20,19,wait=1); fell('back in the settings')
    for w,hx in ((4,''),(6,'#F5B400'),(2,'#F5B400'),(1,'')):
        store('focus_highlight_width',w); store('focus_highlight_color',hx); store('theme_mode','LIGHT'); tour(f'mended LIGHT {w} {hx or "none"}',short=w!=1)
    flag('resume_last_channel',True); store('startup_mode_1','LAST_CHANNEL'); go_on(); time.sleep(10); fell('mended: straight into the player'); png('start-player')
    res=res[before:]
    say('RAMKA',tag,'crashed:',[a for a,b in res if b] or 'none','of',len(res)); ok('nothing crashed',not any(b for _,b in res))
def spisok():
    # what the right column costs: the list of settings walked by single presses and with the key held
    import statistics as S
    tag=os.environ.get('TV','x')
    def hist(go):
        sh(f'dumpsys gfxinfo {P} reset >/dev/null'); go(); g=sh(f'dumpsys gfxinfo {P}'); h=[]
        for ms,n in re.findall(r'(\d+)ms=(\d+)',(re.search(r'^HISTOGRAM:(.*)$',g,re.M) or [0,''])[1]): h+=[int(ms)]*int(n)
        return h
    def held(code,ms):
        d=sh('getevent -pl 2>/dev/null | grep -B30 -m1 KEY_DOWN | grep -oE "/dev/input/event[0-9]+" | tail -1').strip(); ev={20:108,19:103}[code]
        sh(f'sendevent {d} 1 {ev} 1; sendevent {d} 0 0 0; sleep {ms/1000}; sendevent {d} 1 {ev} 0; sendevent {d} 0 0 0')
    fresh(U+'rich.m3u'); time.sleep(30); sh('settings put global animator_duration_scale 1'); store('theme_mode','DARK'); put('look','<string name="interface_look">'+('FULL' if 'full' in tag else 'LIGHT')+'</string>'); res={}
    ways=[(l,a) for l in ('LIGHT','FULL') for a in ('OFF','FULL')]
    for turn in range(2):
        for look,an in (ways if turn else ways[::-1]):
            put('look',f'<string name="interface_look">{look}</string>'); store('animation_level',an); put('motion',''); start(); time.sleep(12); w=f'{look} anim {an}'; rest=hist(lambda: time.sleep(8)); away(-2); time.sleep(8); m={'rest on settings':hist(lambda: time.sleep(8)),'rest on channels':rest}
            m|={'steps':hist(lambda: key(*[20]*12,wait=.7)),'held':hist(lambda: held(20,3500))}
            time.sleep(1); held(19,4000); m['pages']=hist(lambda: [key(23,wait=2) or key(4,wait=1.5) for i in range(4)])
            for k,h in m.items(): res.setdefault(k+' '+w,[]).append(h)
    for k,r in res.items(): say('SPISOK',tag,k,'frames',[len(h) for h in r],'median',[S.median(h) if h else 0 for h in r],'90%',[sorted(h)[int(len(h)*.9)] if h else 0 for h in r],'max',[max(h,default=0) for h in r],'over 32 ms, n',[sum(x>32 for x in h) for h in r],'sum ms',[sum(h) for h in r])
    ok('alive at the end',alive())
def sboku():
    # the menu beside the library, the guide and the search: they make room, their places come back, the channels stand
    tag=os.environ.get('TV','x')
    def png(n): time.sleep(1.2); open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); say('png',n)
    def shift(x,y):
        # how far the middle of the screen has gone sideways
        g=[cv2.cvtColor(i,cv2.COLOR_BGR2GRAY) for i in (x,y)]; m=cv2.matchTemplate(g[1][60:900,:1700],g[0][100:860,200:1300],cv2.TM_CCOEFF_NORMED); _,v,_,at=cv2.minMaxLoc(m); return at[0]-200,at[1]-40,round(v,3)
    def frames(what,go):
        sh(f'dumpsys gfxinfo {P} reset >/dev/null')
        for i in range(12): go()
        g=sh(f'dumpsys gfxinfo {P}'); h=[]
        for ms,n in re.findall(r'(\d+)ms=(\d+)',(re.search(r'^HISTOGRAM:(.*)$',g,re.M) or [0,''])[1]): h+=[int(ms)]*int(n)
        h.sort(); say('SBOKU',tag,what,'frames',len(h),'median',h[len(h)//2] if h else 0,'90%',h[int(len(h)*.9)] if h else 0,'over 32 ms',sum(x>32 for x in h),'work ms',sum(h))
    fresh(U+'rich.m3u'); time.sleep(20); sh('settings put global animator_duration_scale 1')
    for th,places in (('DARK',(1,2,3,4)),('LIGHT',(2,3,4))):
        t=th.lower(); store('theme_mode',th)
        for n in places:
            start(); away(n); time.sleep(4); x=picture(); png(f'{t}-b{n}-ekran')
            for i in range(6):
                key(21,wait=1.5); y=picture(); d=shift(x,y)
                if d[0]: break
            png(f'{t}-b{n}-menu'); ok(f'{t} {n}: the screen makes room',abs(d[0]-84)<=2,d)
            key(4,wait=2.5); d=shift(x,picture()); ok(f'{t} {n}: Back puts it where it was',d[0]==0,d); ok(f'{t} {n}: alive',alive())
    store('theme_mode','DARK')
    for look in ('LIGHT','FULL'):
        put('look',f'<string name="interface_look">{look}</string>'); start(); away(1); time.sleep(6); key(*[21]*4,wait=.8); key(22,wait=1.5); frames(look+' menu x12',lambda: key(21,22,wait=.7))
    lang('ar'); start(); key(*[22]*4,wait=1.2); key(*[19]*14,wait=.3); key(20,wait=.6); key(23,wait=8); png('ar-b1-ekran'); key(*[22]*4,wait=1.2); png('ar-b1-menu'); lang('ru')
def avatar():
    # who draws while nothing moves: the menu, the settings just opened, the profiles; then the usual look after two crashes
    tag=os.environ.get('TV','x'); isphone='phone' in tag; new='do' not in tag; db=f'{D}/databases/owntv.db'
    def png(n): b=adb('exec-out','screencap -p',out=True); i=cv2.imdecode(np.frombuffer(b,np.uint8),1); cv2.imwrite(f'out/{n}-{tag}.jpg',i,[1,88]) if i is not None else say('no picture',n)
    def count(what,go,secs=8,rest=0):
        go(); time.sleep(rest); sh(f'dumpsys gfxinfo {P} reset >/dev/null'); time.sleep(secs); g=sh(f'dumpsys gfxinfo {P}'); h=[]
        for ms,n in re.findall(r'(\d+)ms=(\d+)',(re.search(r'^HISTOGRAM:(.*)$',g,re.M) or [0,''])[1]): h+=[int(ms)]*int(n)
        say('KADRY',tag,what,'frames',len(h),'work ms',sum(h)); return len(h)
    def sql(q): sh(f'am force-stop {P}'); time.sleep(1); c=pull(); c.execute(q); c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.close(); o=sh(f'stat -c %u:%g {D}'); adb('push','d/owntv.db',db); sh(f'rm -f {db}-wal {db}-shm; chown {o} {db}; restorecon {db}')
    def look(x): put('look',f'<string name="interface_look">{x}</string>')
    phone(U+'rich.m3u') if isphone else fresh(U+'rich.m3u'); time.sleep(25); sh('settings put global animator_duration_scale 1'); flag('update_check_on_start',False); store('theme_mode','DARK'); look('FULL')
    open('own.png','wb').write(cv2.imencode('.png',np.full((256,256,3),(60,160,240),np.uint8))[1].tobytes()); adb('push','own.png',f'{D}/files/own.png'); sh(f'chown $(stat -c %U:%G {D}) {D}/files/own.png; restorecon {D}/files/own.png')
    for who,q in (('avatar','avatarId=1,avatarPath=null'),('own',f"avatarId=1,avatarPath='{D}/files/own.png'")):
        sql('update profiles set '+q)
        if isphone: front(); time.sleep(6); png(who+'-nachalo'); continue
        start(); key(20,20,wait=1); time.sleep(4); n=count(who+' menu',lambda: key(21,21,21,21,wait=.8)); png(who+'-menu'); new and ok(who+': the menu stands still',n<30,n)
        start(); key(20,20,wait=1); time.sleep(4); key(21,21,21,21,wait=1); key(*[20]*14,wait=.3); key(19,wait=1); time.sleep(6)
        n=count(who+' settings opened',lambda: key(23,wait=0),rest=1.5); png(who+'-nastroiki'); new and ok(who+': the settings opened stand still',n<30,n)
    if not isphone:
        key(20,20,20,20,wait=.5); a=focused(); key(23,wait=3); key(4,wait=2); b=focused(); ok('back is on the same line',a==b and a not in ('','?'),a[:60],'|',b[:60])
        key(*[20]*12,wait=.3); key(19,wait=.6); a=focused(); png('nizhe'); key(23,wait=3); key(4,wait=2); b=focused(); png('nizhe-nazad'); ok('back is on the same line further down',a==b and a not in ('','?'),a[:60],'|',b[:60])
        key(4,wait=2); f=focused(); say('back from the settings',f[:80]); ok('back leaves the settings',alive() and f!=b,f[:80])
        sql("update profiles set avatarId=1,avatarPath=null"); start(); key(20,20,wait=1); key(21,21,21,21,wait=1); key(*[19]*14,wait=.3); say('profile row',focused()[:80])
        d=sh('getevent -pl 2>/dev/null | grep -B30 -m1 KEY_DOWN | grep -oE "/dev/input/event[0-9]+" | tail -1').strip(); sh(f'for e in /dev/input/event*; do sendevent $e 1 28 1; sendevent $e 0 0 0; done; sleep 1.2; for e in /dev/input/event*; do sendevent $e 1 28 0; sendevent $e 0 0 0; done'); time.sleep(1.5); png('vybor-1'); time.sleep(1); png('vybor-2'); n=count('avatar window after its move',lambda:0,rest=6); png('vybor-stoit'); say('window',texts(still_dump())[:200]); new and ok('the window stands after one move',n<30,n)
    c=pull(); cols=[x[1] for x in c.execute('pragma table_info(profiles)')]; one=dict(zip(cols,c.execute('select * from profiles').fetchone())); c.close(); one.update(id=one['id']+50,name='Второй',avatarId=4,avatarPath=None)
    q=lambda v:'null' if v is None else str(v) if isinstance(v,(int,float)) else "'"+str(v)+"'"
    sql(f"insert into profiles ({','.join(one)}) values ({','.join(q(v) for v in one.values())})"); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1') if not isphone else sh('am start -n '+sh(f'cmd package resolve-activity --brief -c android.intent.category.LAUNCHER {P} | tail -1').strip())
    for i in range(6): time.sleep(2); png(f'profili-{i}')
    n=count('profiles after the move',lambda:0,rest=5); png('profili-stoit'); new and ok('the profiles stand',n<30,n)
    if isphone: ok('alive',alive()); return
    key(22,wait=1.5); png('profili-sosed'); n=count('the next profile after its move',lambda:0,rest=6); new and ok('the next profile stands',n<30,n)
    look('LIGHT'); start(); n=count('profiles, light look',lambda:key(22,21,wait=.5),rest=1); png('profili-legkiy'); new and ok('nothing moves on a weak box',n<30,n)
    if not new: return
    # two starts that ended in a crash: the usual look is back, and says so
    store('focus_highlight_width',6); store('focus_highlight_color','#F5B400'); store('theme_mode','LIGHT'); sh(f'mkdir -p {D}/no_backup; echo -n 2 > {D}/no_backup/early-crashes; chown -R $(stat -c %U:%G {D}) {D}/no_backup; restorecon -R {D}/no_backup'); sh('logcat -c')
    sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1')
    for i in range(7): time.sleep(1); png(f'sbros-{i}')
    time.sleep(6); b=adb('exec-out',f'cat {D}/files/datastore/owntv_settings.preferences_pb',out=True); say('kept before',sh(f'cat {D}/shared_prefs/look_before.xml')[:900]); ok('the frame is the usual one',b'#F5B400' not in b); ok('the count began anew','No such' in sh(f'ls {D}/no_backup/early-crashes 2>&1')); ok('alive after the reset',alive())
def moves():
    # the picture is another one three seconds later: a clock in the corner is too small to count
    x=picture(); time.sleep(3); y=picture(); return float((abs(x.astype(int)-y.astype(int))>25).mean())
def nastr():
    # the channel under Settings by the look, then Settings over the full screen and back
    tag=os.environ.get('TV','x')
    def png(n): open(f'out/{n}-{tag}.png','wb').write(adb('exec-out','screencap -p',out=True)); say('png',n)
    fresh(U+'rich.m3u'); time.sleep(30); store('theme_mode','DARK'); flag('live_preview',True); flag('live_preview_audio',True)
    for look in ('LIGHT','FULL'):
        put('look',f'<string name="interface_look">{look}</string>'); start(); key(20,20,wait=2); key(23,wait=9); a=moves(); png(f'{look}-1-kanal'); ok(f'{look}: the channel plays beside the list',a>.004,a)
        m=len(srv()); away(-2); png(f'{look}-2-nastroiki'); time.sleep(8); c=sh('dumpsys media.resource_manager | grep -cE "graphic-memory|video-codec|secure-codec"'); say(look,'codecs under Settings',c)
        key(4,wait=1.5)
        if onlist() is False: key(4,wait=1.5)
        time.sleep(7); png(f'{look}-3-snova'); a=moves(); o=opens(m); say(look,'opened since Settings',o)
        ok(f'{look}: the picture is back by itself',a>.004,a)
        if 'do' not in tag: ok(f'{look}: '+('it stopped and was opened again' if look=='LIGHT' else 'it went on, never opened again'),bool(o)==(look=='LIGHT'),o)
        # the player, its list, the menu, Settings: the picture waits in its corner, Back brings it
        store('live_keys','OK=CHANNEL_LIST'); full(); key(23,wait=5); key(21,wait=3); key(21,wait=3); key(*[20]*14,wait=.3); key(19,wait=.6); png(f'{look}-4-menu'); key(23,wait=7); png(f'{look}-5-nastroiki-iz-pleera'); a=moves(); say(look,'the corner moves',a)
        key(4,wait=6); png(f'{look}-6-nazad'); a=moves(); r=dump(); ok(f'{look}: back from Settings to the picture',a>.02 and 'Поиск по всем настройкам' not in texts(r),a); ok(f'{look}: alive',alive()); store('live_keys','')
def anim():
    # the same moves with the animations and without them, by turns, three rounds: what the animations cost
    import statistics as S
    tag=os.environ.get('TV','x'); res={}
    def hist(go):
        sh(f'dumpsys gfxinfo {P} reset >/dev/null'); go(); g=sh(f'dumpsys gfxinfo {P}'); h=[]
        for ms,n in re.findall(r'(\d+)ms=(\d+)',(re.search(r'^HISTOGRAM:(.*)$',g,re.M) or [0,''])[1]): h+=[int(ms)]*int(n)
        return h
    def held(code,ms):
        # a held key as the remote sends it: one press, then repeats
        d=sh('getevent -pl 2>/dev/null | grep -B30 -m1 KEY_DOWN | grep -oE "/dev/input/event[0-9]+" | tail -1').strip(); ev={20:108,19:103}[code]
        sh(f'sendevent {d} 1 {ev} 1; sendevent {d} 0 0 0; sleep {ms/1000}; sendevent {d} 1 {ev} 0; sendevent {d} 0 0 0')
    fresh(U+'rich.m3u'); time.sleep(30); sh('settings put global animator_duration_scale 1'); store('theme_mode','DARK')
    put('look','<string name="interface_look">LIGHT</string>')
    for turn in range(3):
        for on in (False,True) if turn%2 else (True,False):
            store('animation_level','FULL' if on else 'OFF'); put('motion',''); start(); key(20,20,wait=2); time.sleep(8); w='on' if on else 'off'
            def nav(a,b): 
                for i in range(5): key(a,b,wait=.6)
            m={}
            m['categories']=hist(lambda: nav(21,22)); key(21,wait=1.5)
            m['rows of categories']=hist(lambda: nav(20,20)); key(21,wait=1.5)
            m['menu']=hist(lambda: nav(22,21)); key(4,wait=1); key(4,wait=1.5)
            m['list held']=hist(lambda: held(20,4000)); time.sleep(1)
            away(-2); time.sleep(1)
            def pages():
                for i in range(4): key(23,wait=2); key(4,wait=1.5); key(20,wait=.5)
            m['settings pages']=hist(pages)
            for k,h in m.items(): res.setdefault((k,w),[]).append(h)
            say('motion',w,turn,sh(f'cat /data/data/{P}/shared_prefs/motion.xml | tr -d "\\n"')[-160:])
    for k in dict.fromkeys(k for k,_ in res):
        for w in ('off','on'):
            r=res[k,w]; say('ANIM',tag,k,w,'frames',[len(h) for h in r],'median',[S.median(h) if h else 0 for h in r],'max',[max(h,default=0) for h in r],'over 32 ms, %',[round(100*sum(x>32 for x in h)/max(1,len(h)),1) for h in r],'over 32 ms, n',[sum(x>32 for x in h) for h in r],'work ms',[sum(h) for h in r])
    ok('alive at the end',alive())
def part(f):
    # a scenario that did not reach its end is not a passed one
    try: f()
    except Exception as e: ok('scenario to the end '+f.__name__,False,repr(e))
still(True); sh('wm size 1920x1080; wm density 285'); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(20)
for f in sys.argv[1].split(','): say('=====',f); part(globals()[f])
c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',dec26.bad2 or 'none'); sys.exit(1 if dec26.bad2 else 0)
