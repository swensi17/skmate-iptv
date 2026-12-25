"""Проход по приложению на телефоне: шаги, касания по тексту (строки берутся из ресурсов), снимки."""
import subprocess,re,sys,time,glob,os
kind,lang,theme=sys.argv[1:4]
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
S=strings(''); S.update(strings({'en':'','ru':'-ru','ar':'-ar'}[lang]))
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
    open(f+'.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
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
sh('settings put global window_animation_scale 0'); 
def first():
    launch(); time.sleep(20); both('terms'); tap('@terms_accept',5); both('welcome'); tap('@setup_add_playlist',4); both('ways')
    tap('@mobile_playlist_link'); shot('form'); tap('',1,cls='EditText'); sh('input text http://10.0.2.2:8000/pl.m3u'); time.sleep(2); shot('typed'); key(4)
    tap('@setup_start_import',2); shot('import'); time.sleep(20); shot('imported'); tap('@setup_continue',15); alive('import')
def channels():
    both('channels'); tap('Спорт',3); shot('category'); tap('@content_category_all_channels',3,must=False)
    tap('@common_nav_search',3); shot('search-empty'); tap('',1,cls='EditText'); sh('input text 4'); time.sleep(4); key(4); both('search'); key(4); time.sleep(2)
def player():
    tap('Первый канал 1',14); shot('player'); swipe(.5,.18,.5,.18,50); shot('controls')
    w,h=size(); sh(f'input tap {w//2} {int(h*.12)}'); time.sleep(1)
    tap('@multiview_tile_fullscreen',4,must=False); shot('full')
    turn(1); time.sleep(3); shot('land'); 
    for a,nm in (((.2,.7,.2,.3),'bright'),((.8,.7,.8,.35),'volume'),((.4,.5,.7,.5),'seek'),((.5,.75,.5,.25),'zap')):
        w,h=size(); q=subprocess.Popen(['adb','shell',f'input swipe {int(a[0]*w)} {int(a[1]*h)} {int(a[2]*w)} {int(a[3]*h)} 2500']); time.sleep(2.2); shot('g-'+nm); q.wait(); time.sleep(3)
    w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('land-controls'); turn(0); time.sleep(2); shot('after'); alive('player')
    key(4); time.sleep(3); both('mini'); tap('@common_nav_movies' ,3,must=False); shot('mini-movies'); tap('@search_channels',3)
def guide():
    tap('Матч ТВ 3',10); tap('@common_nav_guide_short',4,must=False); shot('guide'); swipe(.5,.5,.5,.9); shot('guide-past'); shot('guide2'); key(4); time.sleep(2)
    x=find('@content_close');  tap('@content_close',2,must=False)
    b=find('Россия 1 HD 2'); 
    if b: y=(b[2][1]+b[2][3])//2; X=(b[2][0]+b[2][2])//2; sh(f'input swipe {X} {y} {X} {y} 900'); time.sleep(2); shot('menu'); tap('@common_nav_guide',4,must=False); shot('channel-guide'); key(4)
    time.sleep(1)
def films():
    tap('@common_nav_movies',4); both('movies'); tap('Осенний марафон 1',4); both('movie'); tap('@content_play',10,must=False); shot('film'); key(4); time.sleep(2); shot('film-back'); key(4); tap('@content_close',2,must=False)
    tap('@common_nav_series',4); shot('series'); tap('Следствие',5,must=False); both('show'); key(4)
def settings():
    tap('@common_nav_settings',3); both('settings'); swipe(.5,.8,.5,.2,300); time.sleep(1); shot('settings2'); swipe(.5,.8,.5,.2,300); time.sleep(1); shot('settings3'); swipe(.5,.8,.5,.2,300); time.sleep(1); shot('settings4')
    for _ in range(5): swipe(.5,.25,.5,.85,200)
    tap('@settings_playlists',4); both('playlists'); tap('@setup_name_default_playlist',2); shot('pl-menu'); tap('@common_edit',3); shot('pl-edit'); key(4); time.sleep(1); key(4); time.sleep(1)
    tap('@recording_title',3); shot('recordings'); key(4); time.sleep(1)
    if theme=='light':
        swipe(.5,.7,.5,.45); tap('@settings_theme',2); shot('theme'); tap('@settings_theme_light',3); both('light'); 
        for _ in range(3): swipe(.5,.25,.5,.85,200)
        tap('@search_channels',3); both('light-channels'); tap('Матч ТВ 3',10); shot('light-player'); key(4); time.sleep(2)
def pip():
    tap('@search_channels',3); tap('Первый канал 1',10,must=False); key(3); time.sleep(4); shot('pip'); launch(); time.sleep(5); shot('pip-back'); alive('pip'); key(4)
def big():
    sh('settings put system font_scale 1.5'); time.sleep(5); launch(); time.sleep(4); both('font150'); tap('@common_nav_settings',3); shot('font150-settings'); tap('@search_channels',2); tap('Первый канал 1',8,must=False); shot('font150-player'); key(4)
    sh('settings put system font_scale 1.0'); time.sleep(3)
for f in (first,channels,player,guide,films,settings,pip,big): step(f); alive(f.__name__)
crash=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace'); open('out/crash.txt','w').write(crash)
log=subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace'); open('out/log.txt','w').write('\n'.join([l for l in log.splitlines() if re.search('AndroidRuntime|ANR in|FATAL|OwnTV|skmate',l)][-600:]))
if P in crash: notes.append('падение: '+crash[:1500])
if 'ANR in '+P in log: notes.append('ANR')
open('out/notes.txt','w').write('\n'.join(notes)); print('\n'.join(notes)); sys.exit(1 if any('паден' in x or 'не работает' in x or x=='ANR' for x in notes) else 0)
