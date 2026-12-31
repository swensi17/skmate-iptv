# The acceptance of a release, all scenarios of the list: python3 priyomka.py <steps|short|refresh|memory> <apks>. Lines "R {json}" go to out/num.txt, svodka.py makes the table.
# Two cores, 2 GB, 10 000 channels with a guide, animations on. ROUND turns the order of the apks.
from osnova import *
import subprocess, plavno, obnova
KIND,NAMES=sys.argv[1],sys.argv[2].split(','); ROUND=int(os.environ.get('ROUND','0')); API=sh('getprop ro.build.version.sdk').strip()
BACK=None  # the device of the keys has no Back that reaches the app: it is sent by the system's own command
def one_(k): sh(tap1(k)) if k else sh('input keyevent 4')
def put(v,state,what,**m):
    for k,x in m.items(): rec('R',json.dumps({'v':v,'api':API,'box':BOX,'state':state,'what':what,'m':k,'x':x,'round':ROUND},ensure_ascii=False))
def rows_():
    g=sh(f'dumpsys gfxinfo {P} framestats'); out={}; head=None
    for l in g.splitlines():
        c=l.strip().rstrip(',').split(',')
        if c[0]=='Flags': head=c
        elif head and len(c)==len(head) and c[0].isdigit(): r=dict(zip(head,map(int,c))); out[(r['IntendedVsync'],r['FrameCompleted'])]=r
    return sorted((r for r in out.values() if 0<r['FrameCompleted']<9e18 and r['SyncQueued']>0),key=lambda r:r['FrameCompleted'])
class Keys:
    # When the keys went down, by the clock the frames are told in.
    def __enter__(s): s.f=open('ev.txt','wb'); s.p=subprocess.Popen(['adb','shell','-tt',f'getevent -t {D}'],stdout=s.f,stdin=subprocess.DEVNULL); time.sleep(.7); return s
    def __exit__(s,*a): time.sleep(.3); s.p.terminate(); s.f.close(); s.downs=[float(m[1])*1e9 for m in re.finditer(r'\[\s*([\d.]+)\] 0001 [0-9a-f]{4} 00000001',open('ev.txt',encoding='utf8',errors='replace').read())]
def answer(v,state,what,act,secs=2.5):
    # One press: when its first frame came and when the last one of the burst.
    fresh0(); a=threads()
    with Keys() as k: act(); time.sleep(secs)
    b=threads(); r=rows_()
    if not k.downs:
        if what.startswith('возврат') and r: t0=r[0]['OldestInputEvent']; k.downs=[t0 if 0<t0<9e18 else r[0]['IntendedVsync']]
        else: say('no press',what); return
    t=k.downs[-1]; f=[x for x in r if x['HandleInputStart']>=t-2e6 or x['IntendedVsync']>=t]
    if not f: put(v,state,what,**{'кадров нет':1}); return
    last=f[0]
    for x in f[1:]:
        if (x['IntendedVsync']-last['FrameCompleted'])/1e6>400: break
        last=x
    put(v,state,what,**{'первый кадр, мс':round((f[0]['FrameCompleted']-t)/1e6),'готов без отрисовки, мс':round((f[0]['SyncQueued']-t)/1e6),'последний кадр, мс':round((last['FrameCompleted']-t)/1e6),'главный поток, мс':b['main']-a['main']})
def held(v,state,what,k,secs=4):
    fresh0(); hold(k,secs); r=rows_(); d=[(x['FrameCompleted']-x['IntendedVsync'])/1e6 for x in r]; u=[(x['SyncQueued']-x['HandleInputStart'])/1e6 for x in r if x['HandleInputStart']>0]
    if not d: say('no frames',what); return
    put(v,state,what,**{'кадров':len(d),'самый долгий кадр, мс':round(max(d)),'кадров дольше 32 мс, %':round(100*sum(x>32 for x in d)/len(d),1),'главный поток дольше 32 мс, %':round(100*sum(x>32 for x in u)/len(u),1) if u else -1,'главный поток, худший, мс':round(max(u)) if u else -1})
def idle(v,state,what,secs=20):
    time.sleep(4); fresh0(); a=threads(); time.sleep(secs); b=threads(); put(v,state,'бездействие: '+what,**{'кадров за 20 с':gfx().get('drawn',-1),'процессор за 20 с, мс':b['all']-a['all']})
def cold(v,state):
    sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {launcher()}')); time.sleep(12); l=dict(re.findall(r'OwnTVPerf\s*:\s*([\w-]+)[^@\n]*@(\d+)ms',sh('logcat -d'))); a=threads()
    put(v,state,'холодный запуск',**{'первый кадр, мс':int(m[1]) if m else -1,'оболочка готова, мс':int(l.get('shell-composed',-1)),'список, мс':int(l.get('home-data',-1)),'процессор за 12 с, мс':a['all'],'главный поток, мс':a['main']})
def go_hall():
    i=plavno.WAY.get('Медиатека')
    if not i: plavno.go('Медиатека'); plavno.scale(True); i=plavno.WAY.get('Медиатека')
    return i
def begin(): sh(f'am force-stop {P}'); time.sleep(2); sh(f'am start -W -n {launcher()}'); time.sleep(13); obnova.on_list('-','-')
PART=os.environ.get('PART','')
def steps(v,state,short=False):
    if PART=='2': return steps2(v,state)
    for i in range(1 if short else 3): cold(v,state)
    begin(); shot_=lambda n:ROUND==0 and snap(f'{v}-{state[:5]}-{n}')
    for i in range(3): answer(v,state,'список: шаг вниз',lambda:one_(DOWN),1)
    held(v,state,'удержание: список',DOWN); held(v,state,'удержание: список',UP); idle(v,state,'список')
    for i in range(3): answer(v,state,'категории открыты',lambda:one_(LEFT),1.5); i==0 and shot_('cat'); answer(v,state,'меню открыто',lambda:one_(LEFT),1.5); i==0 and shot_('menu'); key(22,wait=1.2); key(22,wait=1.2)
    if PART=='1' or short: return
    steps2(v,state)
def steps2(v,state):
    shot_=lambda n:ROUND==0 and snap(f'{v}-{state[:5]}-{n}'); i=go_hall()
    if i:
        for j in range(2): begin(); to_rail(i); answer(v,state,'медиатека открыта',lambda:one_(OK),6)
        shot_('hall')
        # The cursor stands on the first poster of the hall. What has opened is read from the screen: a list of the filters is not a film.
        for j in range(3):
            was=focused(); answer(v,state,'фильм открыт',lambda:one_(OK),4); j==0 and shot_('card'); r=dump(); t='' if r is None else texts(r); film=int(bool(re.search('Смотреть|Трейлер|Продолжить|В избранное',t))); put(v,state,'фильм открыт',**{'это фильм, 1 да':film}); film or say('NOT A FILM',v,was[:120],'|',t[:300])
            answer(v,state,'возврат в медиатеку',lambda:one_(BACK),3); now=focused(); same=int(bool(film and was==now and was not in ('','?'))); put(v,state,'возврат в медиатеку',**{'та же карточка, 1 да':same}); same or say('другая карточка',was[:120],'|',now[:120])
        key(20,wait=2); held(v,state,'удержание: медиатека вниз',DOWN,3); held(v,state,'удержание: медиатека вверх',UP,3); held(v,state,'удержание: медиатека вправо',RIGHT,2); idle(v,state,'медиатека')
    for j in range(2): begin(); to_rail(5); answer(v,state,'все настройки открыты',lambda:one_(OK),9); j==0 and shot_('all-settings')
    for job,name in (('SETTINGS','настройки открыты'),('GUIDE','гид открыт')):
        # From the channel on the whole screen: OK is given that work.
        store('live_keys','OK='+job); full(); time.sleep(3)
        for j in range(2): answer(v,state,name,lambda:one_(OK),4); j==0 and shot_(job.lower()); j==0 and (key(4,wait=3),)
        held(v,state,'удержание: '+('настройки' if job=='SETTINGS' else 'гид'),DOWN,3); held(v,state,'удержание: '+('настройки' if job=='SETTINGS' else 'гид'),UP,3)
    store('live_keys',''); begin(); answer(v,state,'канал на весь экран',lambda:(one_(OK),time.sleep(1.5),one_(OK)),4); shot_('player'); time.sleep(6)
    for i in range(3): answer(v,state,'панель плеера',lambda:one_(OK),1.5); key(4,wait=3)
def refresh(v):
    # The lists are a day old. The channel is opened at once and watched for four minutes, OK every twelve seconds.
    say('install',adb('install','-r','-d',f'a/{v}.apk')); sh(f'cmd package compile -m speed-profile -f {P}'); obnova.files('1'); obnova.back(); obnova.age(); obnova.files('2'); sh(f'am force-stop {P}'); time.sleep(3); t0=time.time(); sh('logcat -c'); sh(f'am start -W -n {launcher()}'); time.sleep(13); obnova.on_list(v,'refresh'); key(23,wait=2); key(23,wait=8); import threading; box={}
    a=threads(); q=threading.Thread(target=lambda:box.update(video(225))); q.start(); s='список просрочен'
    for i in range(17): answer(v,s,'просмотр во время обновления: панель',lambda:one_(OK),1.5); time.sleep(6)
    q.join(); b=threads(); ask=obnova.asked(t0); put(v,s,'просмотр во время обновления',**{'пауз видео дольше 100 мс':box['video gaps>100'],'худшая пауза видео, мс':box['video worst'],'процессор, мс':b['all']-a['all'],'обновление шло, 1 да':int(len(ask)>1)}); say(v,'video',box,ask); ROUND==0 and snap(f'{v}-refresh')
    key(4,wait=2); key(4,wait=2); obnova.on_list(v,'after'); a=threads(); z=0; t=time.time()
    while time.time()-t<360 and z<3: held(v,s,'удержание: список после канала',DOWN,3); hold(UP,3); time.sleep(1); c=threads()['all']; time.sleep(4); z=z+1 if threads()['all']-c<300 and len(obnova.asked(t0))>1 else 0
    put(v,s,'после канала',**{'процессор до тишины, мс':threads()['all']-a['all'],'до тишины, с':round(time.time()-t),'обновление прошло, 1 да':int(len(obnova.asked(t0))>1)}); obnova.guide_state(v,'refresh'); crash(v)
def home_(v):
    # Back to the channels in the same process: one Back leads there from any screen, a second one soon after would close the app.
    dark=0
    for i in range(8):
        r=dump(); s='' if r is None else texts(r)
        if 'Вид телегида' in s: return
        if not s:
            # Unreadable means video beside the list: the Back above has already led out of the full screen.
            dark+=1
            if dark>3: say('moving picture, taken for the list',v); snap(f'{v}-home'); return
            time.sleep(2); continue  # the picture moves, nothing to read yet
        say('not home yet',v,i,s[:200]); key(4,wait=4)
    say('NOT HOME',v); begin()
def heap_(name):
    # Read and thrown away on the runner: the dump itself holds keys and is never kept.
    p=pid(); sh('rm -f /data/local/tmp/h.hprof'); sh(f'kill -10 {p}'); time.sleep(4); sh(f'am dumpheap -g {p} /data/local/tmp/h.hprof' if int(sh('getprop ro.build.version.sdk'))>=26 else f'am dumpheap {p} /data/local/tmp/h.hprof'); was=-1
    for i in range(40):
        time.sleep(3); n=int((sh('stat -c %s /data/local/tmp/h.hprof 2>/dev/null') or '0').split()[0]); 
        if n and n==was: break
        was=n
    say('heap',name,adb('pull','/data/local/tmp/h.hprof',f'/tmp/{name}.hprof'),was); sh('rm -f /data/local/tmp/h.hprof')
def memory_(v):
    # Half an hour of turning over the same screens; after every lap the garbage is collected and the memory read.
    begin(); i=go_hall(); begin(); t=time.time(); n=0; first=None
    while time.time()-t<1800:
        n+=1; [ (hold(DOWN,6),hold(UP,6)) for _ in range(3) ]; key(21,wait=1.5); key(20,wait=1); key(23,wait=3); home_(v)
        if i: to_rail(i); key(23,wait=5); hold(DOWN,3); hold(UP,3); [ (key(23,wait=4),key(4,wait=3),key(22,wait=.6)) for _ in range(4) ]; key(4,wait=5); home_(v)
        key(20,wait=1); key(23,wait=2); key(23,wait=6); key(4,wait=4); home_(v); p=pid(); sh(f'kill -10 {p}'); time.sleep(6); m=sh(f'dumpsys meminfo {P}'); g=lambda q:int((re.search(q,m) or [0,'0'])[1])//1024; x={'всего, МБ':g(r'TOTAL[: ]+(\d+)'),'java, МБ':g(r'Java Heap: +(\d+)'),'native, МБ':g(r'Native Heap: +(\d+)')}; rec('LAP',v,n,round(time.time()-t),p,json.dumps(x,ensure_ascii=False)); first=first or (n>=2 and (x,p)) or None; n==2 and heap_('rano')
    heap_('pozdno'); o=subprocess.run(['python3','.github/tv/kucha.py','/tmp/rano.hprof','/tmp/pozdno.hprof',f'a/{v}.map'],capture_output=True,text=True); open(f'out/kucha-{v}.txt','w',encoding='utf8').write(o.stdout+o.stderr); os.system('rm -f /tmp/*.hprof')
    put(v,'профиль','память, 30 минут',**{'кругов':n,**x,**{'рост '+k:x[k]-first[0][k] for k in x},'процесс тот же, 1 да':int(first[1]==p)}); crash(v)
def wizard(v):
    say('install',v,adb('install','-r','-d',f'a/{v}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); sh('logcat -c'); dec26.fresh('http://10.0.2.2:8000/big.m3u'); dec26.see('^(Ваши каналы|Все каналы)[|]',240)
    for i in range(60):
        if 'linked' in sh("logcat -d | grep -aE 'linked [0-9]+ channels'"): break
        time.sleep(5)
    time.sleep(40); plavno.scale(True)
def import_(v):
    # The very first thing a viewer does: this build alone on a clean device, the playlist by its address. The other parts start from a base made by an older build and never see it.
    tel=os.environ.get('WHERE')=='phone'; state='телефон, чистая установка' if tel else 'чистая установка'; what='импорт по ссылке'; want=open('w/big.m3u',encoding='utf8').read().count('#EXTINF')
    adb('uninstall',P); sh('logcat -G 16M; logcat -c'); t=time.time()
    if tel: import slab; os.system('cp w/big.m3u w/vse.m3u'); slab.setup(v)
    else:
        say('install',v,adb('install','-g',f'a/{v}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); dec26.fresh('http://10.0.2.2:8000/big.m3u'); dec26.see('^(Ваши каналы|Все каналы)[|]',120)
        for i in range(36):
            if 'linked' in sh("logcat -d | grep -aE 'linked [0-9]+ channels'"): break
            time.sleep(5)
        time.sleep(20)
    snap(f'{v}-import'); log=sh("logcat -d | grep -aE 'M3U phase|sync failed|sync finished|IOException|closed|NotAPlaylist|incremental sync|full sync|FATAL'"); say('import log',v,log[-2500:])
    def base_():
        sh(f'am force-stop {P}'); time.sleep(2); c=obnova.pull(); n=lambda q:c.execute(q).fetchone()[0]; x=(n('select count(*) from channels'),n('select count(*) from epg_programmes'),n('select max(coalesce(lastSyncAt,0)) from sources') or 0); c.close(); return x
    try: ch,pr,at=base_()
    except Exception as e: say('no base',v,e); ch=pr=at=0
    put(v,state,what,**{'прошёл, 1 да':int(ch==want and at>0),'каналов сохранено':ch,'каналов в файле':want,'передач сохранено':pr})
    import slab
    # A tap leaves the whole system in touch mode, where the app opens otherwise: a key first, as the remote has it.
    still(True); tel or key(3,20,19,wait=1); sh(f'am start -W -n {launcher()}'); time.sleep(20); there=slab.spot('Первый канал',10,10); put(v,state,'список после перезапуска',**{'есть, 1 да':int(there is not None)}); snap(f'{v}-import-again')
    if at:
        # The same way of reading the file, asked for by hand in the settings: Playlists, the playlist, sync again.
        c=obnova.pull(); name=c.execute('select name from sources').fetchone()[0]; c.close(); sh('logcat -c')
        if tel: way=['^Настройки','^Плейлисты[|]',re.escape(name),'^(Обновить сейчас|Повторная синхр)']
        else: begin(); to_rail(5); key(23,wait=6); way=['^Плейлисты и EPG','^Плейлисты[|]',re.escape(name),'^Повторная синхр','^Повторно синхронизировать сейчас']
        for n,w in enumerate(way):
            m=None
            for k in range(4):
                m=slab.spot(w,10,3)
                if m: break
                if n>2 and k==0 and not tel: key(23,wait=3); continue  # a tap may only bring the cursor to the row
                sh('input swipe 500 1300 500 600 400') if tel else key(20,20,20,wait=.5)
            say('way',v,w,m); snap(f'{v}-hand-{n}')
            if not m and n==0 and not tel: continue
            if not m: break
            slab.touch(m); time.sleep(4)
        time.sleep(60); snap(f'{v}-import-hand'); say('hand log',v,sh("logcat -d | grep -aE 'SyncManager|HttpClient|enqueue'")[-1800:])
        try: a=base_()
        except Exception as e: say('no base',v,e); a=(0,0,0)
        put(v,state,'обновление вручную',**{'прошло, 1 да':int(a[2]>at and a[0]==want)}); say('by hand',v,a,at)
        # A thin frame around the focused item: kept in the settings, met when the app is opened again.
        for how,colour,wide in (('рамка 1 и свой цвет','#FF6D00',1),('рамка 1, цвет обычный','',1),('рамка 4 и свой цвет','#FF6D00',4),('рамка 6 и свой цвет','#FF6D00',6)):
            store('focus_highlight_color',colour); store('focus_highlight_width',wide); sh('logcat -b crash -c')
            for k in range(2):
                # The keys below may change the group, so any row of a channel is the list.
                sh(f'am force-stop {P}'); time.sleep(2); tel or key(3,20,19,wait=1); sh(f'am start -W -n {launcher()}'); time.sleep(12); a=pid(); there=slab.spot(r'Первый канал|Передача \d+ на канале',10,8)
                if tel: sh('input swipe 500 1300 500 600 400')
                else: key(20,20,21,20,wait=1)
                time.sleep(3); b=pid(); bad=sh('logcat -d -b crash'); ok=int(bool(a) and a==b and on() and there is not None and P not in bad); say('frame',v,how,k,a,b,on(),there,bad[-1200:]); snap(f'{v}-frame{wide}-{len(colour)}-{k}'); put(v,state,how,**{'открылось и живо, 1 да':ok})
        store('focus_highlight_color',''); store('focus_highlight_width',2)
    crash(v)
def seconds_(secs):
    # Frames by the second after now, with the work of the main thread in them: the system keeps 120 of a window, so they are asked for often.
    up=lambda:float(sh('cat /proc/uptime').split()[0])*1e9; t0=up(); got={}
    while (up()-t0)/1e9<secs: [got.__setitem__((x['IntendedVsync'],x['FrameCompleted']),x) for x in rows_()]; time.sleep(.5)
    out=[]
    for i in range(int(secs)):
        f=[x for x in got.values() if t0+i*1e9<=x['IntendedVsync']<t0+(i+1)*1e9]; out.append([len(f),round(sum(x['SyncQueued']-x['HandleInputStart'] for x in f)/1e6)])
    return out
def moves_(name):
    # Which part of the screen is changing: pictures taken one after another and compared.
    import cv2,numpy as n
    g=[]
    for i in range(6): g.append(cv2.imdecode(n.frombuffer(adb('exec-out','screencap -p',out=True),n.uint8),1)); time.sleep(.3)
    out=[]
    for a,b in zip(g,g[1:]):
        m=(n.abs(a.astype(int)-b.astype(int)).max(2)>6); m[:45]=False; y,x=n.nonzero(m); out.append([int(x.min()),int(y.min()),int(x.max()),int(y.max()),int(m.sum())] if len(x) else None)
    cv2.imwrite(f'out/m-{name}.png',cv2.resize(g[-1],(960,540))); return out
def settings_(v):
    # What draws after the settings are open. The menu alone, the settings, the settings with the animations of the system off.
    import perf
    perf.ready(); dex('speed')
    for how in ('список без меню','меню без нажатия','все настройки','все настройки, анимации выключены','все настройки через 20 с'):
        begin(); plavno.scale('выключены' not in how)
        if how!='список без меню': to_rail(5)
        if how.startswith('все'): sh(tap1(OK))
        if '20 с' in how: time.sleep(20)
        fresh0(); a=threads(); r=seconds_(12); b=threads(); rec('SEC',v,how,'кадров и мс главного потока по секундам',json.dumps(r),'всего мс',{k:b[k]-a.get(k,0) for k in b})
        begin(); how=='список без меню' or to_rail(5)
        if how.startswith('все'): sh(tap1(OK))
        time.sleep(1.5); rec('MOVES',v,how,json.dumps(moves_(f'{v}-{len(how)}')))
    plavno.scale(True); begin(); to_rail(5); perf.prof(v,'открытие настроек',lambda:sh(tap1(OK)),1.5)
    perf.prof(v,'после открытия настроек',lambda:None,5); crash(v)
def quiet_(v):
    # Who asks for the frames after the settings are open: whole stacks of the main thread from the first second on, and any pixel that changes.
    import perf,cv2,numpy as n
    perf.ready(); dex('speed'); M=f'a/{v}.map'
    for k in range(3):
        begin(); to_rail(5); sh(tap1(OK)); time.sleep(.3); g=[]
        for i in range(8): g.append((round(time.time(),1),cv2.imdecode(n.frombuffer(adb('exec-out','screencap -p',out=True),n.uint8),1)))
        for (t,a),(u,b) in zip(g,g[1:]):
            m=n.abs(a.astype(int)-b.astype(int)).max(2); m[:45]=0; y,x=n.nonzero(m); rec('PIX',v,k,round(u-g[0][0],1),[int(x.min()),int(y.min()),int(x.max()),int(y.max()),len(x),int(m.max())] if len(x) else None)
    inc=collections.Counter(); own=collections.Counter(); chains=collections.Counter(); total=0
    for k in range(4):
        begin(); to_rail(5); p=pid(); q=subprocess.Popen(['adb','shell',f'{perf.TOOL} record -t {p} -e cpu-clock -f 2000 --call-graph dwarf,32768 --duration 9 -o /data/local/tmp/perf.data'],stdout=subprocess.PIPE,stderr=subprocess.STDOUT); time.sleep(2); t=float(sh('cat /proc/uptime').split()[0]); sh(tap1(OK)); q.communicate(timeout=300); adb('pull','/data/local/tmp/perf.data','.')
        r=subprocess.run(['python3',perf.NDK[0]+'/report_sample.py','-i','perf.data','--proguard-mapping-file',M],capture_output=True,text=True,errors='replace'); cur=None; got=[]; heads=[]
        for l in r.stdout.splitlines():
            if l and not l[0].isspace(): cur=[]; m=re.search(r'\s(\d+\.\d+):',l); got.append((float(m[1]) if m else 0,cur)); heads.append(l)
            elif l.strip() and cur is not None: m=re.match(r'\s+[0-9a-f]+ (.*) \((.*)\)$',l); m and cur.append(perf.named(M,re.sub(r'\+0x[0-9a-f]+$','',m[1])))
        say('head',heads[:2],'up',t,'samples',len(got)); base=t if got and abs(got[0][0]-t)<60 else (got[0][0]+2 if got else 0)
        late=[f for x,f in got if f and base+1.2<x<base+4.6]; total+=len(late)
        for f in late:
            own[f[0]]+=1; [inc.update([z]) for z in set(f)]
            chains[' < '.join(z for z in f if re.match('androidx|tv\\.own|kotlinx|android\\.(view|animation|widget)',z))[:900]]+=1
    with open('out/quiet.txt','w',encoding='utf8') as w:
        print(v,'samples of half a ms',total,file=w)
        for t,c,k in (('inclusive',inc,220),('own',own,40),('chains',chains,40)): print('--',t,file=w); [print(f'{x:6d} {z}',file=w) for z,x in c.most_common(k)]
    crash(v)
def person_(i):
    # The profile's avatar by its number, -1 is none; returns what it was.
    sh(f'am force-stop {P}'); time.sleep(2); c=obnova.pull(); was=c.execute('select avatarId,avatarPath from profiles').fetchall(); c.execute('update profiles set avatarId=?',(i,)); c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close()
    d=obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); obnova.own(d); return was
def avatar_(v):
    # Is it the avatar that draws: with it, without it, with it again. On a strong device also what it costs at rest.
    strong=os.environ.get('STRONG'); dex('speed-profile')
    for k,i in enumerate((1,-1,1,-1)):
        was=person_(i); how='с аватаром' if i>=0 else 'без аватара'; say('avatar was',was)
        begin(); to_rail(5); fresh0(); a=threads(); sh(tap1(OK)); r=seconds_(8); b=threads(); rec('AVA',v,BOX,how,k,'настройки открыты, кадров и мс главного по секундам',json.dumps(r),{x:b[x]-a.get(x,0) for x in b}); snap(f'{v}-ava{k}-settings')
        if strong:
            for name,go in (('список',lambda:None),('меню открыто',lambda:to_rail(0)),('настройки открыты',lambda:(to_rail(5),sh(tap1(OK))))):
                begin(); go(); time.sleep(20); fresh0(); a=threads(); time.sleep(30); b=threads(); rec('REST',v,BOX,how,k,name,'за 30 с кадров',gfx().get('drawn'),{x:b[x]-a.get(x,0) for x in b}); k<2 and snap(f'{v}-ava{k}-{name[:4]}')
    crash(v)
def touchmode_(v):
    # Opened after a tap and after a key: what is on the screen, with nothing pressed since.
    still(True)
    for i in range(3):
        for how in ('после касания','после пульта'):
            sh(f'am force-stop {P}'); time.sleep(2); key(3,wait=2); sh('input tap 960 200') if how=='после касания' else key(20,19,wait=1)
            time.sleep(1); sh(f'am start -W -n {launcher()}'); time.sleep(15); d=dump(); t='' if d is None else texts(d); rec('OPEN',v,how,i,'категории' if 'Недавно просмотренные' in t else 'без категорий','список виден' if 'Поставщик' in t else 'список закрыт',t[:160]); i==0 and snap(f'{v}-open-{len(how)}')
def seen_(v,state,q):
    # When the viewer sees the finished screen: pictures from the start on, against the one that stays. The first frame of an app may be an empty one.
    import cv2,numpy as n
    get=lambda:cv2.imdecode(n.frombuffer(adb('exec-out','screencap -p',out=True),n.uint8),1)[60:]
    sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); g=[]; t=time.time(); sh(f'am start -n {launcher()} >/dev/null')
    while time.time()-t<6: a=time.time()-t; x=get(); g.append((a,time.time()-t,x))
    time.sleep(6); last=get(); same=[(round(1000*a),round(1000*b),round(100*float((n.abs(x.astype(int)-last.astype(int)).max(2)<=12).mean()),1)) for a,b,x in g]; rec('SEEN',v,q,json.dumps(same))
    for name,lim in (('почти весь экран, мс',90),('экран готов, мс',99)):
        i=next((i for i in range(len(same)) if all(z[2]>=lim for z in same[i:])),None); i is None or put(v,state,'запуск глазами',**{name:same[i][1]})
def frames_():
    # Each frame since the last reset: when it was wanted, the main thread's work in it, the whole of it, ms.
    r=rows_(); return [[round((x['IntendedVsync']-r[0]['IntendedVsync'])/1e6),round((x['SyncQueued']-x['HandleInputStart'])/1e6,1),round((x['FrameCompleted']-x['IntendedVsync'])/1e6)] for x in r]
def tri_():
    # Three places only: cold start, a step down, holding. The apks take turns on one machine, the order turns over every round, the first start after an install is not counted.
    how=os.environ.get('HOW','speed-profile'); state='повтор, '+how; t=time.time()
    for q in range(int(os.environ.get('ROUNDS','6'))):
        if time.time()-t>float(os.environ.get('TILL','2300')): break
        for v in (NAMES if q%2==0 else NAMES[::-1]):
            adb('install','-r','-d',f'a/{v}.apk'); obnova.back(); begin(); time.sleep(6); dex(how)
            if q==0: say('dexopt',v,sh(f'dumpsys package {P} | grep -A6 -m1 "Dexopt state"; dumpsys package dexopt | grep -A5 {P}')[-500:])
            def round_():
                for i in range(2):
                    cold(v,state); rec('PERF',v,q,i,json.dumps(re.findall(r'OwnTVPerf\s*:\s*([\w-]+)[^@\n]*@(\d+)ms',sh('logcat -d'))))
                    rec('COLD',v,q,i,json.dumps(frames_()[:60]))
                for i in range(2): seen_(v,state,q)
                begin()
                for i in range(4): answer(v,state,'список: шаг вниз',lambda:one_(DOWN),1); rec('STEP',v,q,i,json.dumps(frames_()))
                held(v,state,'удержание: список',DOWN); held(v,state,'удержание: список',UP)
            part(round_)
        rec('ROUND',q,round(time.time()-t))
    for v in NAMES: crash(v)
def update_(old,new):
    # The new build over the published one, with everything a viewer had: favourites, what was watched, a frame and a look of their own.
    import slab
    tel=os.environ.get('WHERE')=='phone'; state='телефон, обновление' if tel else 'обновление'; what='запуск поверх 2.9.33'
    if tel: os.system('cp w/big.m3u w/vse.m3u'); slab.setup(old)
    else: wizard(old)
    sh(f'am force-stop {P}'); time.sleep(2); c=obnova.pull(); q=lambda x:c.execute(x).fetchall(); now=int(time.time()*1000); pr=q('select id from profiles')[0][0]
    for (i,) in q('select id from channels order by id limit 5 offset 3'): c.execute('insert or ignore into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(pr,'LIVE',i,now))
    c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); c.close(); d=obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); obnova.own(d)
    store('focus_highlight_color','#FF6D00'); store('focus_highlight_width',1 if tel else 4); store('theme_mode','DARK')
    if not tel: full(); key(20,wait=6); key(20,wait=6)
    f=f'{obnova.DD}/files/datastore/owntv_settings.preferences_pb'
    def have():
        sh(f'am force-stop {P}'); time.sleep(3); c=obnova.pull(); t=[x[0] for x in c.execute("select name from sqlite_master where type='table' and name not like '%fts%' and name not like 'sqlite%'")]; o={x:c.execute(f'select count(*) from `{x}`').fetchone()[0] for x in t}; o['version']=c.execute('pragma user_version').fetchone()[0]; c.close(); return o,adb('exec-out',f'cat {f}',out=True)
    a,sa=have(); say('install over',old,new,adb('install','-r','-d',f'a/{new}.apk')); sh('logcat -b crash -c'); alive=0
    for k in range(3):
        sh(f'am force-stop {P}'); time.sleep(2); tel or key(3,20,19,wait=1); sh(f'am start -W -n {launcher()}'); time.sleep(20); i=pid(); there=slab.spot(r'Первый канал|Передача \d+ на канале',10,8)
        sh('input swipe 500 1300 500 600 400') if tel else key(20,20,20,19,wait=1)
        time.sleep(2); fine=bool(i) and i==pid() and on() and there is not None and P not in sh('logcat -d -b crash'); alive+=fine; say('over',k,i,pid(),on(),there); snap(f'{new}-over-{k}')
    b,sb=have(); lost={x:(a[x],b.get(x)) for x in a if x!='version' and b.get(x)!=a[x]}; say('tables',json.dumps(a)); say('changed',json.dumps(lost),'version',a['version'],b['version'])
    kept=all(a.get(x)==b.get(x) for x in ('profiles','sources','favorites','channels')); same=all(x in sb for x in (b'#FF6D00',b'focus_highlight_width',b'DARK'))
    put(new,state,what,**{'открылось и живо, из 3':alive,'данные на месте, 1 да':int(kept),'настройки на месте, 1 да':int(same)}); crash(new)
def after_(v):
    # The lists are a day old. A channel is watched for five minutes, then the TV is left alone on its home screen: the refresh that gave way has to come by itself.
    say('install',adb('install','-r','-d',f'a/{v}.apk')); obnova.files('1'); obnova.back(); obnova.age(); obnova.files('2'); sh(f'am force-stop {P}'); time.sleep(3); t0=time.time(); sh('logcat -c'); sh(f'am start -W -n {launcher()}'); time.sleep(13); obnova.on_list(v,'after'); key(23,wait=2); key(23,wait=8); time.sleep(300); snap(f'{v}-after-watch'); at=len(obnova.asked(t0)); key(3); t=time.time()
    while time.time()-t<1500 and len(obnova.asked(t0))<2: time.sleep(10)
    w=time.time()-t; came=len(obnova.asked(t0))>1; time.sleep(240 if came else 0); g=obnova.guide_state(v,'after'); say(v,'asked',at,obnova.asked(t0),json.dumps(g,ensure_ascii=False,default=str))
    [say('log',x[:200]) for x in sh("logcat -d | grep -aE 'puts itself off|sync finished|sync failed|file unchanged|incremental sync'").splitlines()[-14:]]
    put(v,'список просрочен','после просмотра, приложение убрано',**{'обновление пришло, 1 да':int(came),'через, с':round(w)}); crash(v)
def launch_():
    # Every launch is timed from the press itself: the app's own marks count from the birth of the process, which a background job may have started earlier.
    T=lambda l:sum(float(x)*k for x,k in zip(l[6:18].split(':'),(3600,60,1)))
    for k in range(5):
        for v in (NAMES if (k+ROUND)%2==0 else NAMES[::-1]):
            adb('install','-r','-d',f'a/{v}.apk'); begin()
            for n in range(2):
                sh(f'am force-stop {P}'); time.sleep(3); sh('logcat -c'); m=re.search(r'TotalTime: (\d+)',sh(f'am start -W -n {launcher()}')); time.sleep(12); L=sh("logcat -d -v threadtime | grep -aE 'START u0|Start proc|OwnTVPerf|Displayed uz|Compiler|dexopt|SystemJobService|puts itself off|sync (finished|failed)'").splitlines()
                open(f'out/launch-{v}-{k}-{n}.txt','w',encoding='utf8').write('\n'.join(L)); go=[T(l) for l in L if 'START u0' in l and P in l]; mark={}; born=[(T(l),l) for l in L if re.search(rf'Start proc \d+:{P}/',l)]
                for l in L:
                    q=re.search(r'OwnTVPerf\s*:\s*([\w-]+)[^@]*@(\d+)ms',l)
                    if q and go and T(l)>=go[0]: mark.setdefault(q[1],(round((T(l)-go[0])*1000),int(q[2])))
                g=lambda w,i:mark.get(w,(-1,-1))[i]; early=round((go[0]-born[0][0])*1000) if go and born else None
                rec('LAUNCH',v,k,n,'кадр',m and m[1],'от нажатия',json.dumps({w:x[0] for w,x in mark.items()}),'раньше',early,re.findall(r'for (\S+)',born[0][1])[:1] if born else None)
                put(v,'запуск',"от нажатия",**{'первый кадр, мс':int(m[1]) if m else -1,'оболочка готова, мс':g('shell-composed',0),'список, мс':g('home-data',0),'список по меткам процесса, мс':g('home-data',1),'процесс поднят заданием, 1 да':int(bool(early and early>500))}); crash(v)
def screen():
    # The touch screen itself: its device and the size of its field.
    d=None
    for l in sh('getevent -lp').splitlines():
        if l.startswith('add device'): d=l.split()[-1]
        m=re.search(r'ABS_MT_POSITION_X.*max (\d+)',l)
        if m and d: x=int(m[1])
        m=re.search(r'ABS_MT_POSITION_Y.*max (\d+)',l)
        if m and d: return d,x,int(m[1])
def tap_at(p):
    # The moment the finger leaves the glass, by the clock the frames are told by.
    global GLASS
    if 'GLASS' not in globals(): GLASS=screen(); say('glass',GLASS)
    d,mx,my=GLASS; w=int(os.environ.get('SIZE','1920x1080').split('x')[0]); h=int(os.environ.get('SIZE','1920x1080').split('x')[1]); e=lambda *q:''.join(f'sendevent {d} {a}; ' for a in q)
    o=sh(e('3 47 0','3 57 7',f'3 53 {p[0]*mx//w}',f'3 54 {p[1]*my//h}','3 58 50','1 330 1','0 0 0')+'sleep 0.05; '+e('3 57 4294967295','1 330 0')+f'cat /proc/uptime; sendevent {d} 0 0 0'); return float(o.split()[0])*1e9
def finger(v,state,what,p,secs=2.5):
    fresh0(); a=threads(); t=tap_at(p); time.sleep(secs); b=threads(); f=[x for x in rows_() if x['HandleInputStart']>=t]
    if not f: say('no frames after the touch',what); return
    last=f[0]
    for x in f[1:]:
        if (x['IntendedVsync']-last['FrameCompleted'])/1e6>400: break
        last=x
    put(v,state,what,**{'первый кадр, мс':round((f[0]['FrameCompleted']-t)/1e6),'готов без отрисовки, мс':round((f[0]['SyncQueued']-t)/1e6),'последний кадр, мс':round((last['FrameCompleted']-t)/1e6),'главный поток, мс':b['main']-a['main']})
def swiped(v,state,what,up=True):
    fresh0(); slab.swipes(6,up); time.sleep(.5); r=rows_(); d=[(x['FrameCompleted']-x['IntendedVsync'])/1e6 for x in r]; u=[(x['SyncQueued']-x['HandleInputStart'])/1e6 for x in r if x['HandleInputStart']>0]
    if d: put(v,state,what,**{'кадров':len(d),'самый долгий кадр, мс':round(max(d)),'кадров дольше 32 мс, %':round(100*sum(x>32 for x in d)/len(d),1),'главный поток дольше 32 мс, %':round(100*sum(x>32 for x in u)/len(u),1) if u else -1,'главный поток, худший, мс':round(max(u)) if u else -1})
def phone(v,state):
    for i in range(3): cold(v,state)
    wake=lambda:(sh(f'am force-stop {P}'),time.sleep(2),sh(f'am start -W -n {launcher()}'),time.sleep(15),'Позже' in slab.names_() and slab.press('^Позже',2)); shot_=lambda n:ROUND==0 and snap(f'{v}-{state[:5]}-tel-{n}')
    wake(); m=slab.spot('^Настройки[|]',10); m and slab.touch(m); time.sleep(4); c=(138,m[1]) if m else None; c and finger(v,state,'каналы открыты',c,3); shot_('list')
    for up in (True,False): swiped(v,state,'пролистывание: каналы',up)
    idle(v,state,'каналы'); q=slab.spot(r'Первый канал \d')
    if q: finger(v,state,'канал открыт',q,6); shot_('player'); key(4,wait=3)
    wake(); h=slab.spot('^Кино[|]|^Медиатека')
    if h:
        finger(v,state,'медиатека открыта',h,7); shot_('hall')
        for up in (True,False): swiped(v,state,'пролистывание: медиатека',up)
        time.sleep(2); f=slab.spot(r'(19|20)\d\d',20)
        for i in range(3):
            if f: finger(v,state,'фильм открыт',f,4); i==0 and shot_('card'); key(4,wait=3)
    wake(); m=slab.spot('^Настройки|^Ещё|^Меню|^Профиль',10); m and finger(v,state,'настройки открыты',m,4); shot_('settings')
def stands():
    for _ in range(5):
        if dump() is not None and focused() not in ('','?') or os.environ.get('LCDW')=='1080': break
        time.sleep(2)
    # Every word on the screen with its place, and the card under the cursor.
    r=dump()
    return ({},'') if r is None else ({(label(n).strip('|'),n.get('bounds')) for n in r.iter('node') if label(n)!='|' and not re.fullmatch(r'\W*\d\d:\d\d\W*',label(n))},focused())
def way_(v,what,there,back):
    # There and back again: the same words have to stand in the same places, the cursor on the same card.
    a,fa=stands(); there(); r=dump(); t='' if r is None else texts(r); film=int(bool(re.search('Смотреть|Трейлер|Продолжить|В избранное',t))); back(); b,fb=stands(); both=len(set(a)&set(b)); share=round(100*both/max(1,len(set(a)|set(b))))
    n=what.replace(' ','-'); rec('WAY',v,what,'фильм',film,'на месте, %',share,'карточка',int(fa==fb and fa not in ('','?')),'|',fa[:80],'|',fb[:80]); put(v,'возврат',what,**{'открылся фильм, 1 да':film,'слов на том же месте, %':share,'та же карточка, 1 да':int(fa==fb and fa not in ('','?'))})
    if share<100: say('ушло',sorted(map(str,set(a)-set(b)))[:6],'пришло',sorted(map(str,set(b)-set(a)))[:6])
def back_(v):
    i=go_hall(); page=lambda:(one_(OK),time.sleep(6)); out=lambda:(one_(BACK),time.sleep(5))
    def hall(): begin(); to_rail(i); one_(OK); time.sleep(8)
    for down,right,name in ((0,5,'первый ряд'),(3,6,'ряд ниже'),(40,4,'последний ряд')):
        hall(); key(*[20]*down,wait=.5); time.sleep(1); key(*[22]*right,wait=.5); time.sleep(3); way_(v,name,page,out); snap(f'{v}-back-{down}'); way_(v,name+' ещё раз',page,out)
    # From the page of a film into another one out of its rows, and back by both.
    hall(); key(*[20]*2,wait=.5); key(*[22]*3,wait=.5); time.sleep(3)
    def deep(): page(); key(*[20]*3,wait=.8); key(*[22]*3,wait=.6); time.sleep(3); snap(f'{v}-page'); way_(v,'фильм со страницы фильма',page,out)
    way_(v,'через страницу фильма',deep,out)
    hall(); key(*[20]*3,wait=.5); key(*[22]*6,wait=.5); time.sleep(3); way_(v,'через другой раздел',lambda:(to_rail(i),key(20,wait=1),key(23,wait=6)),lambda:(to_rail(i),key(23,wait=8))); snap(f'{v}-back-tab'); crash(v)
def backtel_(v,look):
    import feat; feat.put('look',f'<string name="interface_look">{look}</string>')
    sh(f'am force-stop {P}'); time.sleep(2); sh(f'am start -W -n {launcher()}'); time.sleep(15); 'Позже' in slab.names_() and slab.press('^Позже',2)
    h=slab.spot('^Кино[|]|^Медиатека')
    if h: slab.touch(h); time.sleep(8)
    t=slab.names_(); snap(f'{v}-{look}-hall')
    if 'Жанр' not in t: say('no hall',v,look); return
    # The light look has the hall in a grid, a row picked by its name; the full one has rows that go sideways.
    grid=v!='v32' and look=='LIGHT'
    if grid: r_=slab.spot('^Шоу и юмор'); r_ and slab.touch(r_); time.sleep(5)
    for n in (0,1):
        if n: slab.swipes(n)
        time.sleep(3); f=slab.spot(r'(19|20)\d\d',20)
        if not f: continue
        if not grid: sh(f'input swipe 900 {f[1]} 350 {f[1]} 400'); time.sleep(3); f=slab.spot(r'(19|20)\d\d',20) or f
        for q in ('','ещё раз'): way_(v,f'телефон {look}, пролистано {n} {q}'.strip(),lambda:(slab.touch(f),time.sleep(6)),lambda:(key(4,wait=5))); snap(f'{v}-{look}-back-{n}')
    c=slab.spot('^Каналы[|]'); k=slab.spot('^Кино[|]')
    c and k and way_(v,f'телефон {look}, через каналы',lambda:(slab.touch(c),time.sleep(5)),lambda:(slab.touch(k),time.sleep(7))); snap(f'{v}-{look}-back-tab'); crash(v)
def look_(n,want):
    t=slab.names_(); ok=bool(re.search(want,t)) and on(); snap('s34-'+n); say('VIEW','да' if ok else 'НЕТ',n,'|',t[:260]); return ok
def signed_(old,new):
    # The signed files as a viewer gets them: the old one with its data, the new one over it, then every screen.
    import slab as s_; globals()['slab']=s_; tel=os.environ.get('WHERE')=='phone'
    say('abi',sh('getprop ro.product.cpu.abilist')); update_(old,new); say('installed',sh(f'dumpsys package {P} | grep -E "versionCode|versionName|primaryCpuAbi"')); sh('logcat -b crash -c'); a=None
    if tel:
        begin_=lambda:(sh(f'am force-stop {P}'),time.sleep(2),sh(f'am start -W -n {launcher()}'),time.sleep(18),'Позже' in slab.names_() and slab.press('^Позже',2))
        begin_(); a=pid(); look_('список',r'Первый канал \d|Передача \d+ на канале'); f=slab.spot(r'Первый канал \d|Передача \d+ на канале')
        if f: slab.touch(f); time.sleep(12); look_('канал','.'); q=slab.spot('Программа|Телепрограмма|Передачи',tries=2); q and (slab.touch(q),time.sleep(5)); look_('телегид','Передача'); key(4,4,wait=3)
        begin_()
        for w,n,x in (('^Кино[|]','медиатека','Медиатека'),('^Избранное[|]','избранное','Избранное'),('^Настройки[|]','настройки','Плейлисты')): m=slab.spot(w); m and slab.touch(m); time.sleep(9); look_(n,x)
    else:
        begin(); a=pid(); look_('список',r'Передача \d+ на канале'); key(20,wait=3); key(23,wait=9); key(23,wait=6); look_('канал','.'); say('playing',sh("dumpsys media_session | grep -m3 -E 'state=PlaybackState|state=3'"),sh('dumpsys media.codec 2>/dev/null | head -3'))
        store('live_keys','OK=GUIDE'); full(); time.sleep(3); key(23,wait=8); look_('телегид','Передача'); store('live_keys','')
        i=go_hall(); begin(); i and (to_rail(i),key(23,wait=12)); look_('медиатека','Медиатека'); begin(); to_rail(5); key(23,wait=9); look_('настройки','Плейлисты')
    n=0
    for k in range(2):
        sh(f'am force-stop {P}'); time.sleep(2); sh(f'am start -W -n {launcher()}'); time.sleep(18); n+=look_(f'повторный запуск {k}',r'Первый канал|Передача \d+ на канале')
    c=sh('logcat -d -b crash'); say('VIEW','НЕТ' if P in c else 'да','без вылетов',c[-1500:] if P in c else ''); say('ANR',sh(f"logcat -d | grep -a 'ANR in {P}' | head -3"))
def kadry_():
    # Clean pictures of the signed build at full size, with the public playlist.
    import slab as s_; globals()['slab']=s_
    def pic(n):
        for i in range(3):
            b=adb('exec-out','screencap -p',out=True)
            if len(b)>1000: break
        open(f'out/p-{n}.png','wb').write(b); say('PIC',n,'|',slab.names_()[:600])
    say('install',adb('install','-g','a/s34.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); dec26.fresh('https://nutrokstore.xyz/skmate/playlist.m3u8'); dec26.see('^(Ваши каналы|Все каналы)[|]',240); time.sleep(150); plavno.scale(True)
    # As on a TV: no bar of the system, the size a box has, no town of the server beside the clock.
    sh("settings put global policy_control 'immersive.full=*'"); plavno.flag('weather_enabled',False); zoom(112)
    for name in ('ТВ Центр','Рен ТВ','Россия 24','Пятый канал','Звезда'):
        begin(); time.sleep(8); m=None
        for k in range(20):
            if name in focused(): m=1; break
            key(20,wait=1)
        say('at',name,m,focused()[:80]); key(23,wait=25)
        for k in range(2): pic(f'live-{name.replace(" ","")}-{k}'); time.sleep(8)
    store('live_keys','OK=GUIDE'); full(); time.sleep(6); key(23,wait=14); pic('guide-0'); key(20,20,20,wait=2); time.sleep(8); pic('guide-1'); key(22,wait=6); pic('guide-2'); store('live_keys','')
    i=go_hall(); begin(); i and (to_rail(i),key(23,wait=25)); pic('hall-0'); key(20,wait=8); pic('hall-1'); key(22,22,wait=2); time.sleep(8); pic('hall-2')
    begin(); to_rail(5); key(23,wait=10); pic('set-0')
    for i in range(1,5): key(20,wait=3); pic(f'set-{i}')
    key(23,wait=5); pic('set-in')
def dex(how): sh(f'am force-stop {P}'); say(how,sh(f'cmd package compile --reset {P}' if how=='reset' else f'cmd package compile -m {how} -f {P}')); time.sleep(3)
if __name__=='__main__':
    if KIND=='import':
        for v in NAMES: part(lambda:import_(v))
        sys.exit()
    if KIND=='signed':
        still(False); part(lambda:signed_(*NAMES)); sys.exit()
    if KIND=='kadry':
        still(False); part(kadry_); sys.exit()
    if KIND=='update':
        still(False); part(lambda:update_(*NAMES)); sys.exit()
    if KIND in ('phone','backtel'):
        import slab
        os.system('cp w/big.m3u w/vse.m3u'); OLD=next((x for x in ('p31','p32','v32') if x in NAMES),NAMES[-1]); NAMES=NAMES[ROUND%len(NAMES):]+NAMES[:ROUND%len(NAMES)]; slab.setup(OLD); obnova.base()
        for v in NAMES:
            say(v,adb('install','-r','-d',f'a/{v}.apk'))
            obnova.back()
            if KIND=='backtel': [part(lambda:backtel_(v,q)) for q in ('LIGHT','FULL')]; continue
            for how,state in (('reset','телефон, после установки'),('speed-profile','телефон, профиль')):
                if os.environ.get('STATE') and (os.environ['STATE']=='1')!=(how=='reset'): continue
                dex(how); part(lambda:phone(v,state))
            crash(v)
        sys.exit()
    still(False); OLD=next((x for x in ('p31','p32','v32') if x in NAMES),NAMES[-1]); NAMES=NAMES[ROUND%len(NAMES):]+NAMES[:ROUND%len(NAMES)]; os.system('cd w && cp big.m3u big1.m3u && cp big.xml big1.xml && python3 ../.github/tv/big2.py'); wizard(OLD); snap('begin'); obnova.base()
    if KIND in ('settings','quiet','avatar','touch'):
        for v in NAMES: adb('install','-r','-d',f'a/{v}.apk'); part(lambda:{'settings':settings_,'quiet':quiet_,'avatar':avatar_,'touch':touchmode_}[KIND](v))
    elif KIND=='back':
        for v in NAMES: adb('install','-r','-d',f'a/{v}.apk'); obnova.back(); part(lambda:back_(v))
    elif KIND=='tri': tri_()
    elif KIND=='launch': launch_()
    elif KIND=='after':
        for v in NAMES: part(lambda:after_(v))
    elif KIND=='refresh':
        for v in NAMES: part(lambda:refresh(v))
    elif KIND=='memory':
        for v in NAMES: adb('install','-r','-d',f'a/{v}.apk'); dex('speed-profile'); part(lambda:memory_(v))
    else:
        for v in NAMES:
            say(v,adb('install','-r','-d',f'a/{v}.apk')); S=os.environ.get('STATE','')
            obnova.back()
            if S!='2': dex('reset'); begin(); time.sleep(20); part(lambda:steps(v,'после установки',KIND=='short'))
            if KIND=='steps' and S!='1': dex('speed-profile'); part(lambda:steps(v,'профиль'))
            crash(v)
