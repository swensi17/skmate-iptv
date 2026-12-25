"""Проход по приложению на телефоне: шаги, касания по тексту (строки берутся из ресурсов), снимки."""
import subprocess,re,sys,time,glob,os
from PIL import Image
kind,lang,theme,part=sys.argv[1:5]
SIZE={'small':('720x1280','320'),'normal':('1080x2340','420'),'tablet':('1600x2560','320')}[kind]
os.makedirs('out',exist_ok=True); n=0; P='uz.skmate.iptv'; notes=[]
def sh(c,t=60):
    try: return subprocess.run(['adb','shell',c],capture_output=True,timeout=t).stdout.decode('utf8','replace')
    except subprocess.TimeoutExpired: return ''
def strings(q):
    d={}
    for f in glob.glob(f'engine/core/src/main/res/values{q}/strings*.xml'):
        for k,v in re.findall(r'<string name="(\w+)"[^>]*>(.*?)</string>',open(f,encoding='utf8').read(),re.S): d[k]=v.replace("\\'","'").replace('\\"','"').replace('&amp;','&')
    return d
BASE=strings(''); S=dict(BASE); S.update(strings('-ru'))
def dump():
    for _ in range(4):
        sh('uiautomator dump /sdcard/u.xml'); s=sh('cat /sdcard/u.xml')
        if '<node' in s: return s
        time.sleep(1)
    return ''
def nodes(s=None):
    r=[]
    for t in re.findall(r'<node [^>]*>',s or dump()):
        g=lambda a:(re.search(r' '+a+r'="([^"]*)"',t) or [0,''])[1]
        b=list(map(int,re.findall(r'-?\d+',g('bounds')))); r.append((g('text').replace('&amp;','&').replace('&#39;',"'"),g('content-desc').replace('&amp;','&').replace('&#39;',"'"),b,g('class')))
    return r
def shot(name):
    global n; n+=1; f=f'out/{n:02d}-{name}'
    open('t.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
    try: i=Image.open('t.png').convert('RGB'); i.thumbnail((1000,1000)); i.save(f+'.jpg',quality=80)
    except Exception as e: print('нет снимка',e)
    print('shot',f,flush=True)
def find(what,cls=None,last=False):
    w=S[what[1:]] if what.startswith('@') else what
    for tries in range(3):
        a=[x for x in nodes() if (w and w in (x[0],x[1])) or (cls and x[3].endswith(cls))]
        if not a and not what.startswith('@'): a=[x for x in nodes() if w and (w in x[0] or w in x[1])]
        if a: return a[-1 if last else 0]
        time.sleep(2)
def tap(what,wait=2,cls=None,last=False,must=True):
    x=find(what,cls,last)
    if not x:
        if must: notes.append(f'нет на экране: {what} {S.get(what[1:],"")}'); print('NONE',what,flush=True); shot('none')
        return False
    b=x[2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(wait); return True
def key(*k):
    for x in k: sh(f'input keyevent {x}'); time.sleep(1)
def turn(r): sh('settings put system accelerometer_rotation 0'); sh(f'settings put system user_rotation {r}'); time.sleep(3)
def size():
    m=re.findall(r'cur=(\d+)x(\d+)',sh('dumpsys window displays')); return tuple(map(int,m[0]))
def swipe(x0,y0,x1,y1,ms=400):
    w,h=size(); sh(f'input swipe {int(x0*w)} {int(y0*h)} {int(x1*w)} {int(y1*h)} {ms}'); time.sleep(1)
def alive(w):
    p=sh(f'pidof {P}').strip()
    if not p: notes.append('приложение не работает: '+w); print('DEAD',w,flush=True)
def both(name): shot(name); turn(1); shot(name+'-land'); turn(0)
def launch(): sh(f'monkey -p {P} -c android.intent.category.LAUNCHER 1')
def step(f):
    try: f()
    except Exception as e: notes.append(f'{f.__name__}: {e!r}'); print('ERR',f.__name__,repr(e),flush=True)
sh(f'wm size {SIZE[0]}'); sh(f'wm density {SIZE[1]}'); turn(0)
sh('settings put global window_animation_scale 0'); sh('settings put secure immersive_mode_confirmations confirmed')
sh('cmd uimode night '+('yes' if theme=='dark' else 'no'))
A=part=='a'
see=both if A else (lambda n: None)
def edit(k,text):
    e=[x for x in nodes() if x[3].endswith('EditText')]
    if len(e)<=k: notes.append(f'нет поля {k}'); return
    b=e[k][2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1); sh('input text '+text); time.sleep(1)
def keyboard():
    if 'mInputShown=true' in sh('dumpsys input_method'): key(4)
def rewind():
    for _ in range(3): swipe(.3,.19,.95,.19,200) if lang!='ar' else swipe(.7,.19,.05,.19,200)
D=int(SIZE[1])/160
def at(x,y,wait=1): sh(f'input tap {int(x)} {int(y)}'); time.sleep(wait)
def chip(name):
    if lang!='ar' or 1: rewind()
    for _ in range(6):
        w,h=size(); a=[x[2] for x in nodes() if x[0]==name and x[2][0]<w-40 and x[2][2]-x[2][0]>10]
        if a: at((a[0][0]+min(a[0][2],w))/2,(a[0][1]+a[0][3])/2,3); return
        swipe(.8,.19,.45,.19,300) if lang!='ar' else swipe(.2,.19,.55,.19,300)
    notes.append('нет категории '+name)
def corner(dx,dy,wait=2):
    """Кнопка поверх видео по месту: показать управление и сразу нажать (dx от правого края, dy сверху)."""
    w,h=size(); X=w-dx*D if lang!='ar' else dx*D; sh(f'input tap {w//2} {h//2 if w>h else int(130*D)}; sleep 0.6; input tap {int(X)} {int(dy)}'); time.sleep(wait)
def scroll_to(name):
    for _ in range(6):
        if [1 for x in nodes() if name in x[0]]: return
        swipe(.5,.6,.5,.35,2000)
def first():
    launch(); time.sleep(18); see('terms'); tap('@terms_accept',5)
    if lang!='ru':
        tap('@settings_language',3); shot('languages'); want={'en':'English','ar':'العربية'}[lang]
        for _ in range(8):
            if any(x[0]==want for x in nodes()): break
            swipe(.5,.5,.5,.9,200) if _<4 else swipe(.5,.85,.5,.55,300)
        tap(want,4); S.clear(); S.update(BASE); S.update(strings({'en':'','ar':'-ar'}[lang]))
    see('welcome'); tap('@setup_add_playlist',4); see('ways')
    tap('@mobile_playlist_link'); edit(0,'http://10.0.2.2:8000/pl.m3u'); shot('typed'); keyboard()
    tap('@setup_start_import',15); shot('imported'); tap('@setup_continue',12); alive('import')
def channels():
    both('channels'); chip('Спорт'); shot('category'); tap('@common_nav_search',3); shot('search-empty'); edit(0,'4'); time.sleep(3); keyboard(); both('search'); key(4); time.sleep(2)
    chip('Общие')
def level(): return 'громкость '+str(re.findall(r'streamVolume:(\d+)',sh('dumpsys audio | grep -A12 "STREAM_MUSIC:"'))[:1])
def player():
    tap('Первый канал 1',12); shot('player'); w,h=size(); sh(f'input tap {w//2} {int(h*.18)}'); time.sleep(1); shot('controls'); time.sleep(4); corner(28,24*D+size()[0]*9/16-26*D,4); shot('full')
    turn(1); print(level())
    for a,nm in (((.2,.75,.2,.3),'bright'),((.8,.35,.8,.75),'volume'),((.4,.5,.7,.5),'seek'),((.5,.75,.5,.25),'zap')):
        w,h=size(); q=subprocess.Popen(['adb','shell',f'input swipe {int(a[0]*w)} {int(a[1]*h)} {int(a[2]*w)} {int(a[3]*h)} 3000']); time.sleep(1.6); shot('g-'+nm); q.wait(); time.sleep(4)
    print(level()); w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('land-controls'); time.sleep(4); corner(28,28*D); shot('land-more'); key(4); time.sleep(4)
    corner(76,28*D); shot('land-list'); key(4); time.sleep(4)
    sh(f'input tap {int(w*.85)} {h//2}; input tap {int(w*.85)} {h//2}'); time.sleep(.3); shot('double'); key(4); time.sleep(2); shot('land-page'); turn(0); turn(1); shot('turned'); turn(0); alive('player'); key(4); time.sleep(3); both('mini'); tap('@common_nav_movies',3); shot('mini-movies'); tap('@search_channels',3)
def guide():
    tap('Матч ТВ 3',8); tap('@common_nav_guide_short',4); shot('guide'); tap('@content_epg_yesterday',3); 
    x=find('Х/ф «Осенний марафон»',last=True); 
    if x: b=x[2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); shot('programme'); tap('@content_epg_watch_start',10); shot('archive'); w,h=size(); sh(f'input tap {w//2} {int(h*.18)}'); time.sleep(1); shot('archive-controls')
    alive('archive'); key(4); time.sleep(2); tap('@content_close',2,must=False)
    b=find('Россия 1 HD 2')
    if b: y=(b[2][1]+b[2][3])//2; X=(b[2][0]+b[2][2])//2; sh(f'input swipe {X} {y} {X} {y} 900'); time.sleep(2); shot('menu'); tap('@recording_record' if 'recording_record' in S else 'Записать',4,must=False); shot('record')
def films():
    tap('@common_nav_movies',4); shot('movies'); tap('Осенний марафон 1',4); both('movie'); tap('@content_play',10); shot('film'); turn(1); w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('film-land'); turn(0); key(4); time.sleep(2); shot('film-mini'); key(4)
def settings():
    tap('@common_nav_settings',3); both('settings')
    for i in range(2,5): swipe(.5,.65,.5,.2,300); time.sleep(1); shot(f'settings{i}')
    for _ in range(5): swipe(.5,.3,.5,.85,200)
    tap('@settings_theme',2); shot('theme'); key(4)
    tap('@settings_playlists',4); shot('playlists'); tap('@setup_add_playlist',3); tap('@setup_xtream',3); edit(0,'http://10.0.2.2:8000'); keyboard(); edit(1,'u'); keyboard(); edit(2,'p'); shot('xtream'); keyboard(); scroll_to(S['setup_start_import']); tap('@setup_start_import',20); shot('xtream-done'); tap('@setup_continue',4)
    key(4); tap('@common_nav_series',5); both('series'); tap('Сериал с длинным названием 1',6); both('show'); tap('Серия 2',10); shot('episode'); key(4); time.sleep(2); key(4); tap('@common_nav_movies',4); shot('posters'); chip('Кино 1'); shot('posters-cat'); tap('Кино с постером 1',5); shot('poster-movie'); key(4); alive('xtream')
def pip():
    tap('@search_channels',4); chip('Каналы 1'); both('logos'); chip('Общие'); tap('Первый канал 1',10); key(3); time.sleep(4); shot('pip'); launch(); time.sleep(5); shot('pip-back'); alive('pip'); key(4)
def big():
    sh('settings put system font_scale 1.5'); time.sleep(5); launch(); time.sleep(4); both('font150'); tap('@common_nav_settings',3); shot('font150-settings'); tap('@search_channels',2); tap('Матч ТВ 3',8); shot('font150-player'); turn(1); w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('font150-land'); turn(0); key(4); key(4)
    sh('settings put system font_scale 1.0'); time.sleep(3)
for f in ((first,channels,player,guide) if A else (first,films,settings,pip,big)): step(f); alive(f.__name__)
crash=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace'); open('out/crash.txt','w').write(crash)
log=subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace'); open('out/log.txt','w').write('\n'.join([l for l in log.splitlines() if re.search('AndroidRuntime|ANR in|FATAL|OwnTV|skmate|SyncManager|ImportFinalizer|SQLite',l) and 'OwnTVHome' not in l][-3000:]))
if P in crash: notes.append('падение: '+crash[:1500])
if 'ANR in '+P in log: notes.append('ANR')
open('out/notes.txt','w').write('\n'.join(notes)); print('\n'.join(notes)); sys.exit(1 if any('паден' in x or 'не работает' in x or x=='ANR' for x in notes) else 0)
