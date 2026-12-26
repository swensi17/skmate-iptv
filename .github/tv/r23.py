# The complaints about 2.9.21, each on the minified apk; "old" runs the same on the published one.
import json,sqlite3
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
def still_dump():
    # a picture that is still loading keeps the helper from reading the screen
    for i in range(5):
        r=dump()
        if r is not None: return r
        time.sleep(3)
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
        if want!=path[-1]: key(23,wait=4)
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
    goto(SET); press('^Поиск',10); key(23,wait=2); sh("input text 'mini'"); time.sleep(3); key(66,wait=3); t=texts(snap('ok-search')); ok('found by "mini": the window, the auto-switch and the mini player',all(w in t for w in ('Предпросмотр эфира','Автопереключение канала в списке','Мини-плеер','Вид экрана › Каналы в списке')),t[:600])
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
    away(-1); say('away',texts(still_dump())[:80]); key(23,wait=10); here('back-profile',n)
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
    if press('^Вид телегида',10): time.sleep(6); snap('same-guide'); a=seen(18); ok('АБ: the same group in the guide',only(a,'АБ') and len(a)==12,len(a),sorted(a))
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
        key(223,wait=1); time.sleep(20); key(224,wait=1); key(82,wait=1) if 'mShowingLockscreen=true' in sh('dumpsys window') else None; time.sleep(7)
        p=sh(f'pidof {P}'); say('  after waking on the list') if onlist() else None; m=sh(f'dumpsys meminfo {P} | grep -m1 -E "TOTAL"').split(); a=sh('grep MemAvailable /proc/meminfo').split(); mem.append(int(m[1]) if len(m)>1 and m[1].isdigit() else 0)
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
def longhour(): fresh(U+'rich.m3u'); time.sleep(40); hour()
still(True); sh('wm size 1920x1080; wm density 285'); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(20)
for f in sys.argv[1].split(','): say('=====',f); part(globals()[f])
c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',dec26.bad2 or 'none'); sys.exit(1 if dec26.bad2 else 0)
