import sys,os
exec(open('.github/p/lib.py',encoding='utf8').read())
API=int(sh('getprop ro.build.version.sdk')); LOGS=lambda p: logs(p)
def conn():
    try: return [l.split() for l in open('conn.txt')]
    except FileNotFoundError: return []
def mark(): return len(conn())
def since(m):
    c=conn()[m:]; return sum(x[1]=='OPEN' for x in c),sum(x[1]=='REFUSED' for x in c)
def sounds():
    """Сколько звуковых дорожек приложения сейчас звучит."""
    u=(re.findall(r'userId=(\d+)|appId=(\d+)',sh('dumpsys package '+P)) or [('','')])[0]; u=u[0] or u[1]
    a=[l for l in sh('dumpsys audio').splitlines() if 'AudioPlaybackConfiguration' in l and f'u/pid:{u}/' in l and 'state:started' in l]
    return len(a)
def dec():
    q=sh('dumpsys media.resource_manager'); return len(re.findall(r'(?:Id|Name): .*(?:video|avc|goldfish)',q))
def media(): return ' '.join(re.findall(r'state=(?:PLAYING|PAUSED|STOPPED|NONE|BUFFERING)?\(?\d',sess())[:2])
def picture(what,asp=16/9):
    """Кадр из четырёх полос: отношение сторон на экране и поля внутри."""
    try: w,h,v,c=bands()
    except Exception as e: print('кадр не снят',repr(e)[:80]); return None
    if not v or not c: print('КАДР нет полос',what,flush=True); return None
    W=c[1]-c[0]; H=v[-1][2]-v[0][1]; q=[x[2]-x[1] for x in v]; r=round(W/max(H,1),3)
    print('КАДР',what,f'экран {w}x{h} картинка {W}x{H} отношение {r} полосы {q}',flush=True); return r,q
def small():
    """Маленькая картинка идёт: сравниваем снимки целиком в полном размере."""
    from PIL import ImageChops
    f=lambda: (subprocess.run('adb exec-out screencap -p > g.png',shell=True),Image.open('g.png').convert('RGB'))[1]
    a=f(); time.sleep(1.5); b=f()
    if a.size!=b.size: return False
    d=ImageChops.difference(a,b).convert('L').crop((0,90,a.size[0],a.size[1])); return sum(d.histogram()[40:])>60
def stripe(what,m):
    """Мини-полоса: картинка занимает всё место, отведённое под неё (56dp по высоте)."""
    i=Image.open('g.png').convert('RGB'); w,h=i.size; W=round(56*16/9*D); best=0
    for y in range(int(h*.75),h,3):
        r=[x for x in range(int(w*.4)) if (lambda p:p[0]>190 and p[1]<80 and p[2]<80)(i.getpixel((x,y)))]; best=max(best,r[-1]-r[0]+1 if r else 0)
    note(what+': картинка во всё своё место',abs(best-W)<=4,f'{best} из {W}'); abs(best-W)<=4 or where(re.sub(r'\W+','-',what)); return m
def check(what,m,opens=0,bands_=True,t=20,quietok=False):
    z=until(small if 'мини' in what and 'обратно' not in what else moving,t); o,r=since(m); s=sounds(); note(f'{what}: картинка идёт',z is not None,f'{z} с')
    note(f'{what}: подключений {opens}, отказов 0',o==opens and r==0,f'открыто {o}, отказов {r}'); note(f'{what}: звук один',s==1,f'дорожек {s}, {media()}')
    if bands_:
        p=picture(what); note(f'{what}: пропорции верные',bool(p) and abs(p[0]-16/9)<.06 and len(p[1])==4 and max(p[1])-min(p[1])<=max(4,.06*max(p[1])),str(p))
    shot(re.sub(r'\W+','-',what)[:40],False); alive(what); return mark()
def ctl():
    """Показать управление поверх картинки."""
    b=pic(); at((b[0]+b[2])/2,(b[1]+b[3])/2-0.3*(b[3]-b[1]),.7)
def pic():
    try: w,h,v,c=bands()
    except Exception: v=c=None
    W,H=size()
    return (c[0],v[0][1],c[1],v[-1][2]) if v and c else (0,int(24*D),W,int(24*D+W*9/16))
PLACE={}
def button(name,wait=4):
    """Кнопка поверх картинки: место узнаём один раз, пока она видна, потом жмём сразу."""
    W=size(); k=(name,W,round(pic()[2]/20)); w=S[name]
    if k not in PLACE:
        for _ in range(4):
            ctl(); x=[y for y in nodes() if y[1]==w]
            if x: b=x[0][2]; PLACE[k]=((b[0]+b[2])//2,(b[1]+b[3])//2); break
            time.sleep(1)
        else: note('кнопка '+name,False,words()); return False
        time.sleep(4.5)
    b=pic(); x,y=PLACE[k]; sh(f'input tap {(b[0]+b[2])//2} {b[1]+int(.2*(b[3]-b[1]))}; sleep 0.5; input tap {x} {y}'); time.sleep(wait); return True
def engine_of(): return [l[-110:] for l in LOGS('system player: opening|first frame after|open timing|would not load|loaded libVLC|mpv')[-3:]]
def openone(i=1,wait=8):
    home(); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@search_channels',3,must=False); chip('Одно'); m=mark(); tap(f'Одно {i}',wait); return m
def closeplayer(): key(4); time.sleep(2); tap('@content_close',3,must=False)
def moves(who):
    """Окошко, полный экран, мини, картинка в картинке, поворот: одно подключение на всё."""
    m=openone(1); m=check(who+' канал открыт',m,1); print('чем играет',engine_of(),flush=True)
    if button('multiview_tile_fullscreen'): m=check(who+' полный экран',m)
    key(4); time.sleep(3); m=check(who+' назад на страницу',m); shot('state',False)
    if not has('@content_close'): key(4); time.sleep(3)
    m=check(who+' мини',m,bands_=False); m=stripe(who+' мини',m); key(3); time.sleep(5); launch(); time.sleep(5); m=check(who+' мини после угла',m,bands_=False); m=stripe(who+' мини после угла',m); b=[y for y in nodes() if y[0]=='Одно 1'][-1][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,4); m=check(who+' из мини обратно',m)
    key(3); time.sleep(5); print('в углу',sh('dumpsys activity activities | grep -m1 -i "mode=pinned\\|windowingMode=pinned\\|pictureInPicture=true"').strip()[:120],flush=True); m=check(who+' картинка в картинке',m,bands_=False)
    launch(); time.sleep(5); m=check(who+' из угла обратно',m)
    for r in (1,0,3,0): sh(f'settings put system accelerometer_rotation 0; settings put system user_rotation {r}'); time.sleep(1)
    m=check(who+' четыре поворота подряд',m); 
    sh('settings put system user_rotation 1'); time.sleep(4); m=check(who+' на другом боку',m); sh('settings put system user_rotation 0'); time.sleep(4); m=check(who+' снова прямо',m)
    return m
def halves(who,m):
    """Разделённый экран: рядом системные настройки, граница двигается."""
    sh('am start -n com.android.settings/.Settings --activity-clear-task'); time.sleep(4); m0=mark(); launch(); time.sleep(5); m1=since(m)
    print('после чужого приложения и обратно',m1,flush=True); m=mark()
    q=sh('cmd statusbar help; wm shell splitscreen help 2>&1 | head -20'); print('split',q[:300].replace(chr(10),' '),flush=True)
    sid=re.findall(r'taskId=(\d+)[^\n]*com.android.settings|Task\{\S+ #(\d+)[^\n]*com.android.settings',sh('dumpsys activity activities')); ids=[a or b for a,b in sid]
    print('задача настроек',ids[:2],flush=True)
    if not ids: note(who+' разделённый экран запустился',False); return m
    sh(f'wm shell splitscreen moveToSideStage {ids[0]} 1'); time.sleep(6); f='multi-window' in sh('dumpsys activity activities | grep -i "mode=multi-window"'); note(who+' разделённый экран запустился',f); shot('split',False)
    if f:
        note(who+' на половине экрана играет',until(moving,20) is not None,str(since(m))); picture(who+' половина'); m=mark()
        w,h=size(); sh(f'input swipe {w//2} {h//2} {int(w*.66) if w>h else w//2} {h//2 if w>h else int(h*.66)} 800'); time.sleep(5); m=check(who+' граница сдвинута',m); sh(f'wm shell splitscreen removeFromSideStage {ids[0]}'); sh('am force-stop com.android.settings'); time.sleep(4); launch(); time.sleep(4)
        check(who+' снова весь экран',m)
    return mark()
def call(who,m):
    emu('gsm call 5551234'); time.sleep(7); shot('ring',False); print('звонит',media(),'дорожек',sounds(),flush=True); note(who+' звонит: канал молчит',sounds()==0 or 'PLAYING' not in media(),f'{media()} {sounds()}')
    emu('gsm accept 5551234'); time.sleep(6); shot('call',False); note(who+' разговор: канал молчит','PLAYING' not in media() and '(3' not in media(),media()); sh('input keyevent 223'); time.sleep(6); sh('input keyevent 224'); sh('wm dismiss-keyguard'); time.sleep(8); note(who+' экран погас и включился в разговоре: канал молчит',sounds()==0,f'дорожек {sounds()}, {media()}, '+sh('dumpsys audio | grep -m1 -iE "mode \\(|mMode"').strip()[:80]); shot('call-woke',False)
    sh('am start -n com.android.settings/.Settings'); time.sleep(3); emu('gsm cancel 5551234'); time.sleep(3); launch(); time.sleep(4)
    if not front(): launch(); time.sleep(5)
    z=until(moving,25); o=since(m); note(who+' после звонка играет',z is not None,f'{z} с, подключений {o}'); note(who+' после звонка: отказов нет',o[1]==0,str(o)); note(who+' после звонка: звук один',sounds()==1,str(sounds())); return mark()
def where(t):
    v=sh('dumpsys activity top'); L=[l.strip()[:170] for l in v.splitlines() if re.search(r'StageSurface|SurfaceView|AndroidComposeView|DecorView',l)]; print('ВИД',t,*L,sep='\n   ',flush=True)
    q=sh('dumpsys SurfaceFlinger'); open(f'out/sf-{t}.txt','w').write(q); open(f'out/top-{t}.txt','w').write(v)
    for l in q.splitlines():
        if 'SurfaceView' in l or 'RequestedLayerState' in l and P in l: print('   СЛОЙ',l.strip()[:260],flush=True)
def geom():
    sh('am force-stop '+P); pick_player('SYSTEM'); sh('logcat -c'); launch(); time.sleep(12); m=openone(1); key(4); time.sleep(5)
    check('мини',m,1,bands_=False); stripe('мини',m); where('do')
    for k in range(15):
        key(3); time.sleep(4); launch(); time.sleep(4); shot('x',False); subprocess.run('adb exec-out screencap -p > g.png',shell=True); stripe(f'после угла {k}',m); None
    [y for y in [find('Избранное')] if y]; tap('@common_nav_settings',4); tap('@search_channels',4); subprocess.run('adb exec-out screencap -p > g.png',shell=True); stripe('после перерисовки',m); where('risov')
def trans():
    for c in ('SYSTEM','VLC'):
        sh('am force-stop '+P); time.sleep(2)
        if c=='VLC': note('VLC скачан',arrive(300) is not None or bool(vlcfile()),vlcfile())
        pick_player(c); sh('logcat -c'); launch(); time.sleep(12); who='системный' if c=='SYSTEM' else 'VLC'
        m=moves(who); m=halves(who,m); m=call(who,m)
        m=mark(); key(3); time.sleep(4); sh('input keyevent 223'); time.sleep(8); sh('input keyevent 224'); sh('wm dismiss-keyguard'); time.sleep(3); launch(); time.sleep(6); print('погасил и включил',since(m),flush=True); note(who+' после сна играет',until(moving,25) is not None); note(who+' после сна звук один',sounds()==1,str(sounds())); closeplayer()
        if c=='VLC': note('играла VLC','libvlc.so' in sh(f'grep -h libvlc.so /proc/$(pidof {P})/maps | tail -1'))
        time.sleep(4); n=mark(); time.sleep(5); note(who+' закрыт: подключений не осталось',conn()[-1][1] in('CLOSE','REFUSED'),' '.join(conn()[-1])); note(who+' закрыт: тишина',sounds()==0,str(sounds()))
def vlc16():
    print('страница памяти',sh('getconf PAGE_SIZE').strip(),flush=True); t=arrive(480); note('VLC скачался',t is not None or bool(vlcfile()),vlcfile())
    sh('am force-stop '+P); pick_player('VLC'); sh('logcat -c'); launch(); time.sleep(12); m=openone(1); check('VLC на странице 16К',m,1); note('играет VLC','libvlc.so' in sh(f'grep -h libvlc.so /proc/$(pidof {P})/maps | tail -1'),str(engine_of())); print('окно о совместимости',[x for x in words().split(' | ')][:9],flush=True); closeplayer()
    f=[x for x in sh(f'find {ENG} -name libvlcjni.so').split()]; sh('am force-stop '+P)
    for x in f: sh(f'n=$(stat -c %s {x}); head -c $n /dev/urandom > /data/local/tmp/z; cat /data/local/tmp/z > {x}')
    github(False); sh('logcat -c'); launch(); time.sleep(12); m=openone(2); check('VLC испорчен, канал всё равно играет',m,1); note('играет системный',bool(LOGS('system player: opening')),str(LOGS('would not load')[-1:])); closeplayer(); github(True)
    films('16К')
def enginepick(k,n):
    row(k); tap('@'+k,3) if k!='settings_live_tv_player' else ([swipe(.5,.35,.5,.8,200) for _ in range(12)],[None for _ in range(14) if not [y for y in nodes() if y[0].startswith(S[k]+' ·') and y[2][3]<size()[1]*.8] and swipe(.5,.6,.5,.45,900)],tap(S[k]+' ·',3)); o=[x[0] for x in nodes() if x[0] and ('mpv' in x[0] or 'ExoPlayer' in x[0])]; print('варианты',k,o,flush=True)
    a=[x for x in o if x.startswith(S['settings_engine_only'].split(' ')[0]) and n in x]
    if a: tap(a[-1],3)
    else: note('вариант только '+n,False,str(o)); key(4)
def films(who=''):
    for e in ('mpv','ExoPlayer'):
        enginepick('settings_movies_series_player',e); home(); tap('@common_nav_movies',4); chip('Дорожки'); tap('Две дорожки',4); (tap('Смотреть с начала',10,must=False) if find1('Смотреть с начала') else tap('@content_play',10,must=False)); w=f'{who} фильм {e}'
        note(w+' играет',until(moving,25) is not None,str(engine_of())); picture(w); note(w+': звук один',sounds()==1,str(sounds())); shot('film',False)
        for a,b in (('player_tool_audio','eng'),('player_tool_subtitles','rus')):
            if button('common_nav_more',2):
                tap('@'+a,2); o=[x[0] for x in nodes() if x[0]]; print(a,o[:9],flush=True); shot(a,False); c=[y for y in nodes() if y[0] and y[3]!='' and y[2][1]>0][-1]; at((c[2][0]+c[2][2])/2,(c[2][1]+c[2][3])/2,4); note(w+': после выбора '+a+' играет',until(moving,15) is not None); shot(a+'-on',False); note(w+': звук один после '+a,sounds()==1,str(sounds()))
        if button('multiview_tile_fullscreen'): note(w+' полный экран',until(moving,15) is not None); picture(w+' полный'); key(4); time.sleep(3)
        key(3); time.sleep(5); note(w+' в углу',until(moving,15) is not None); launch(); time.sleep(5); note(w+' из угла',until(moving,15) is not None); note(w+' из угла: звук один',sounds()==1,str(sounds()))
        turn(1); note(w+' повёрнут',until(moving,15) is not None); picture(w+' повёрнут'); turn(0); alive(w); closeplayer(); closeplayer()
def vod():
    films() if API==35 else None
    for c in ('SYSTEM','VLC'):
        sh('am force-stop '+P); (arrive(300) if c=='VLC' and not vlcfile() else None); pick_player(c); sh('logcat -c'); launch(); time.sleep(12); tap('@search_channels',3,must=False); chip('Общие'); tap('Матч ТВ 3',9); tap('@common_nav_guide_short',4,must=False); tap('@content_epg_yesterday',3,must=False)
        x=find('Х/ф «Осенний марафон»',last=True)
        if not x: note(c+' архив найден',False,words()); continue
        b=x[2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); tap('@content_epg_watch_start',10); note(c+' архив играет',until(moving,25) is not None,str(engine_of())); note(c+' архив: звук один',sounds()==1,str(sounds())); turn(1); note(c+' архив повёрнут',until(moving,15) is not None); turn(0); key(3); time.sleep(5); launch(); time.sleep(5); note(c+' архив из угла',until(moving,20) is not None); shot('arch',False); closeplayer(); closeplayer()
    enginepick('settings_live_tv_player','mpv'); m=openone(3); check('эфир mpv',m,1); print(engine_of()); 
    if button('multiview_tile_fullscreen'): m=check('эфир mpv полный экран',mark()); key(4); time.sleep(3)
    m=mark(); key(3); time.sleep(5); launch(); time.sleep(5); check('эфир mpv из угла',m)
def memory(): return {k:int(v) for k,v in re.findall(r'(TOTAL PSS|Native Heap|Java Heap|Graphics|Private Other):\s+(\d+)',sh('dumpsys meminfo '+P))}
def mem():
    sh('mkdir -p /data/local/tmp/b; mount -t tmpfs -o size=2100m tmpfs /data/local/tmp/b; dd if=/dev/urandom of=/data/local/tmp/b/z bs=1048576 count=1950',400); print('память планшета',sh('grep -E "MemTotal|MemAvail" /proc/meminfo').replace(chr(10),' '),'low',sh('getprop ro.config.low_ram').strip(),flush=True)
    c=os.environ.get('PLAYER','SYSTEM')
    if c=='VLC': arrive(400)
    sh('am force-stop '+P); pick_player(c); launch(); time.sleep(12); openone(1,60); pid=sh('pidof '+P).strip(); print('ПАМЯТЬ начало',memory(),flush=True); z=time.time(); bad=0; k=0
    while time.time()-z<float(os.environ.get('SECS','3600')):
        time.sleep(300); k+=1; mv=moving(); bad+=not mv; print('ПАМЯТЬ',round((time.time()-z)/60),'мин',memory(),'играет',mv,'дорожек',sounds(),'fd',sh(f'ls /proc/{pid}/fd | wc -l').strip(),flush=True)
    note('час эфира без остановок',bad==0,str(bad)); note('процесс тот же',sh('pidof '+P).strip()==pid)
    m=mark(); a=memory()
    for i in range(50):
        button('player_next_channel_in_list',3)
        if i%10==9: print('ПАМЯТЬ после',i+1,'переключений',memory(),'играет',until(moving,15),'подключений',since(m),flush=True)
    b=memory(); time.sleep(60); d=memory(); print('ИТОГ память',a,b,d,flush=True); note('после 50 переключений память не выросла',d.get('TOTAL PSS',0)-a.get('TOTAL PSS',0)<40000,str((a,d))); note('процесс тот же после переключений',sh('pidof '+P).strip()==pid); note('отказов при переключении нет',since(m)[1]==0,str(since(m)))
sh('logcat -G 16M'); step(first)
for f in {'T':(trans,),'K':(vlc16,),'F':(vod,),'R':(mem,),'S':(geom,)}[part]: step(f); alive(f.__name__)
crash=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace'); open('out/crash.txt','w').write(crash)
log=subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace'); open('out/log.txt','w').write('\n'.join([l for l in log.splitlines() if re.search('AndroidRuntime|ANR in|FATAL|OwnTV|skmate|libvlc|VLC|page size|16 ?KB|AudioTrack',l)][-9000:]))
if P in crash: notes.append('падение: '+crash[:1500])
os.system('cp conn.txt out/ 2>/dev/null'); open('out/notes.txt','w').write('\n'.join(notes)); print('=====\n'+'\n'.join(notes)); sys.exit(1 if any(x.startswith('шаг:') or 'паден' in x or 'не работает' in x or 'Error(' in x for x in notes) else 0)
