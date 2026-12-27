"""Проход по приложению на телефоне: шаги, касания по тексту (строки берутся из ресурсов), снимки."""
import subprocess,re,sys,time,glob,os,json
import xml.etree.ElementTree as ET
from PIL import Image
kind,lang,theme,part=sys.argv[1:5]; FONT=float(sys.argv[5]) if len(sys.argv)>5 else 1.0; OLD=len(sys.argv)>6 and bool(sys.argv[6])
SIZE={'small':('720x1280','320'),'normal':('1080x2340','420'),'tablet':('1600x2560','320'),'tab800':('800x1280','160'),'tab600':('600x960','160'),'plain':('1080x1920','420'),'wide':('1080x2400','480'),'car600':('600x1024','160'),'car720':('720x1280','213'),'carlow':('720x1920','240'),'carbig':('1200x2000','240')}[kind]
LAND=part in ('V','C','M') or (part=='W' and kind!='normal')
if LAND: SIZE=(lambda q:('x'.join(q[0].split('x')[::-1]),q[1]))(SIZE)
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
    for _ in range(2 if LAND else 4):
        sh('rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); s=sh('cat /sdcard/u.xml')
        if '<node' in s: return s
        time.sleep(1)
    return ''
def nodes(s=None):
    r=[]
    for t in re.findall(r'<node [^>]*>',s or dump()):
        g=lambda a:(re.search(r' '+a+r'="([^"]*)"',t) or [0,''])[1]
        b=list(map(int,re.findall(r'-?\d+',g('bounds')))); r.append((g('text').replace('&amp;','&').replace('&#39;',"'"),g('content-desc').replace('&amp;','&').replace('&#39;',"'"),b,g('class')))
    return r
def shot(name,edges=True):
    global n; n+=1; f=f'out/{n:02d}-{name}'
    open('t.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout)
    try: i=Image.open('t.png').convert('RGB'); i.thumbnail((1000,1000)); i.save(f+'.jpg',quality=80)
    except Exception as e: print('нет снимка',e)
    print('shot',f,flush=True)
    if edges and not name.startswith(('g-','film','full','double','pip','turned','land-page','archive','episode')): bounds(name)
def bounds(name):
    """Обход видимого: срезанный текст, строка на краю списка, текст поверх текста."""
    try: root=ET.fromstring(dump())
    except Exception: notes.append(f'границы {name}: нет дерева'); return
    d=int(SIZE[1])/160; bad=[]; texts=[]
    def walk(e,box):
        b=list(map(int,re.findall(r'-?\d+',e.get('bounds') or '0 0 0 0'))); t=e.get('text') or ''; c=e.get('class') or ''
        mine=e.get('package')==P; w,h=b[2]-b[0],b[3]-b[1]; tap=e.get('clickable')=='true'
        if mine and w>0 and h>0:
            if t and h<7*d: bad.append(f'срезан текст «{t[:30]}» {b}')
            if t and 'EditText' not in c: texts.append((t,b))
            if box and (tap or (t and len(t)<=90)):
                k,q=box
                if k=='V' and h<q[3]-q[1]:
                    if b[3]>=q[3]: bad.append(f'строка у нижнего края «{(t or label(e))[:30]}» {b} окно {q}')
                    if b[1]<=q[1] and tap and h<38*d: bad.append(f'строка у верхнего края «{(t or label(e))[:30]}» {b} окно {q}')
                if k=='H' and w<q[2]-q[0] and (b[2]>=q[2] or b[0]<=q[0]): bad.append(f'срезано сбоку «{(t or label(e))[:30]}» {b} окно {q}')
        if e.get('scrollable')=='true': box=('H' if 'Horizontal' in c else 'V',b)
        for x in e: walk(x,box)
    def label(e): return next((x.get('text') or x.get('content-desc') for x in e.iter() if x.get('text') or x.get('content-desc')),'')
    walk(root,None)
    for i,(t,a) in enumerate(texts):
        for u,b in texts[i+1:]:
            x=min(a[2],b[2])-max(a[0],b[0]); y=min(a[3],b[3])-max(a[1],b[1])
            if x>4*d and y>5*d: bad.append(f'«{t[:25]}» поверх «{u[:25]}»')
    for x in bad[:6]: notes.append(f'границы {name}: {x}'); print('BAD',name,x,flush=True)
def find(what,cls=None,last=False):
    w=S[what[1:]] if what.startswith('@') else what
    for tries in range(3):
        a=[x for x in nodes() if (w and w in (x[0],x[1])) or (cls and x[3].endswith(cls))]
        if not a and not what.startswith('@'): a=[x for x in nodes() if w and (w in x[0] or w in x[1])]
        if a: return a[-1 if last else 0]
        time.sleep(2)
def tap(what,wait=2,cls=None,last=False,must=True):
    x=find(what,cls,last)
    if not x and LAND and must:
        for _ in range(3):
            swipe(.5,.75,.5,.4,500); x=find(what,cls,last)
            if x: break
    if not x:
        if must: notes.append(f'нет на экране: {what} {S.get(what[1:],"")}'); print('NONE',what,flush=True); shot('none')
        return False
    b=x[2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(wait); return True
def key(*k):
    for x in k: sh(f'input keyevent {x}'); time.sleep(1)
def turn(r):
    r=0 if LAND else r
    sh('settings put system accelerometer_rotation 0'); sh(f'settings put system user_rotation {r}'); time.sleep(3)
def size():
    m=re.findall(r'cur=(\d+)x(\d+)',sh('dumpsys window displays')); return tuple(map(int,m[0]))
def swipe(x0,y0,x1,y1,ms=400):
    w,h=size(); sh(f'input swipe {int(x0*w)} {int(y0*h)} {int(x1*w)} {int(y1*h)} {ms}'); time.sleep(1)
def alive(w):
    p=sh(f'pidof {P}').strip()
    if not p and w!='closed': notes.append('приложение не работает: '+w); print('DEAD',w,flush=True)
def both(name): shot(name); turn(1); shot(name+'-land'); turn(0)
def launch(): sh(f'monkey -p {P} -c android.intent.category.LAUNCHER 1')
def step(f):
    try: f()
    except Exception as e: notes.append(f'{f.__name__}: {e!r}'); print('ERR',f.__name__,repr(e),flush=True)
if not LAND: sh(f'wm size {SIZE[0]}'); sh(f'wm density {SIZE[1]}')
turn(0); print('панель',size() if LAND else '',sh('wm size').strip(),sh('wm density').strip(),flush=True)
sh(f'settings put system font_scale {FONT}'); sh('settings put global window_animation_scale 0'); sh('settings put secure immersive_mode_confirmations confirmed')
sh('cmd uimode night '+('yes' if theme=='dark' else 'no'))
A=part=='a'
see=both if part=='c' else (lambda n: None)
def edit(k,text):
    e=[x for x in nodes() if x[3].endswith('EditText')]
    if len(e)<=k: notes.append(f'нет поля {k}'); return
    b=e[k][2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1); sh('input keyevent 123; for i in $(seq %d); do input keyevent 67; done'%len(e[k][0])) if e[k][0] and part=='G' else None; sh('input text '+text); time.sleep(1)
def keyboard():
    if 'mInputShown=true' in sh('dumpsys input_method'): key(4)
def rewind():
    y=122*D/size()[1]
    for _ in range(3): swipe(.3,y,.95,y,200) if lang!='ar' else swipe(.7,y,.05,y,200)
D=int(SIZE[1])/160
def at(x,y,wait=1): sh(f'input tap {int(x)} {int(y)}'); time.sleep(wait)
def chip(name):
    if lang!='ar' or 1: rewind()
    for _ in range(6):
        w,h=size(); a=[x[2] for x in nodes() if x[0]==name and x[2][0]<w-40 and x[2][2]-x[2][0]>10]
        if a: at((a[0][0]+min(a[0][2],w))/2,(a[0][1]+a[0][3])/2,3); return
        y=122*D/h; swipe(.8,y,.45,y,300) if lang!='ar' else swipe(.2,y,.55,y,300)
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
        tap('@settings_language',3); shot('languages'); want={'en':'English','ar':'العربية','de':'Deutsch','ml':'മലയാളം'}[lang]
        for _ in range(10):
            if any(x[0]==want for x in nodes()): break
            swipe(.5,.5,.5,.9,200) if _<5 else swipe(.5,.85,.5,.55,300)
        tap(want,4); S.clear(); S.update(BASE); S.update(strings({'en':'','ar':'-ar','de':'-de','ml':'-ml'}[lang]))
    see('welcome'); tap('@setup_add_playlist',4); see('ways')
    tap('@mobile_playlist_link'); go=next((x[2] for x in nodes() if x[0]==S['setup_start_import']),None); edit(0,'http://10.0.2.2:8000/pl.m3u'); shot('typed'); keyboard(); time.sleep(2)
    if go and not dump(): print('дерева нет, нажатие по месту',go,flush=True); at((go[0]+go[2])/2,(go[1]+go[3])/2,8)
    else: tap('@setup_start_import',8)
    for _ in range(3):
        if not has('@setup_start_import'): break
        tap('@setup_start_import',8,must=False)
    shot('imported',False); time.sleep(9); tap('@setup_continue',8,must=OLD); alive('import')
def nudge(name):
    """Пролистать на неровное расстояние и отпустить: список должен встать на край строки."""
    swipe(.5,.72,.5,.57,700); time.sleep(1.5); shot(name+'-moved'); swipe(.5,.72,.5,.41,900); time.sleep(1.5); shot(name+'-moved2')
def channels():
    both('channels'); nudge('channels'); turn(1); nudge('channels-land'); turn(0)
    for _ in range(3): swipe(.5,.4,.5,.9,200)
    tap('@content_category_browser_title',3); both('categories'); key(4); chip('Спорт'); shot('category'); tap('@common_nav_search',3); shot('search-empty'); edit(0,'4'); time.sleep(3); keyboard(); both('search'); key(4); time.sleep(2)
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
    tap('Матч ТВ 3',8); tap('@common_nav_guide_short',4); shot('guide'); nudge('guide'); tap('@content_epg_yesterday',3); 
    x=find('Х/ф «Осенний марафон»',last=True); 
    if x: b=x[2]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); shot('programme'); tap('@content_epg_watch_start',10); shot('archive'); w,h=size(); sh(f'input tap {w//2} {int(h*.18)}'); time.sleep(1); shot('archive-controls')
    alive('archive'); key(4); time.sleep(2); tap('@content_close',2,must=False)
    b=find('Россия 1 HD 2')
    if b: y=(b[2][1]+b[2][3])//2; X=(b[2][0]+b[2][2])//2; sh(f'input swipe {X} {y} {X} {y} 900'); time.sleep(2); shot('menu'); tap('@recording_record' if 'recording_record' in S else 'Записать',4,must=False); shot('record')
def films():
    tap('@common_nav_movies',4); both('movies'); nudge('movies'); [swipe(.5,.4,.5,.9,200) for _ in range(2)]; tap('Осенний марафон 1',4); both('movie'); tap('@content_play',10); shot('film'); turn(1); w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('film-land'); turn(0); key(4); time.sleep(2); shot('film-mini'); key(4)
def settings():
    tap('@common_nav_settings',3); both('settings')
    for i in range(2,5): swipe(.5,.65,.5,.2,300); time.sleep(1); shot(f'settings{i}')
    turn(1)
    for i in range(5,9): swipe(.6,.68,.6,.3,400); time.sleep(1); shot(f'settings{i}-land')
    turn(0)
    for _ in range(9): swipe(.5,.3,.5,.85,200)
    tap('@settings_theme',2); shot('theme'); key(4)
    tap('@settings_playlists',4); shot('playlists'); tap('@setup_add_playlist',3); tap('@setup_xtream',3); both('xtream-form'); edit(0,'http://10.0.2.2:8000'); keyboard(); edit(1,'u'); keyboard(); edit(2,'p'); shot('xtream'); keyboard(); scroll_to(S['setup_start_import']); tap('@setup_start_import',6); shot('xtream-done',False); time.sleep(12); tap('@setup_continue',4,must=OLD); shot('xtream-after')
    key(4); tap('@common_nav_series',5); both('series'); tap('Сериал с длинным названием 1',6); both('show'); (find('Серия 2') or swipe(.5,.6,.5,.25,400)); tap('Серия 2',10); shot('episode'); key(4); time.sleep(2); key(4); tap('@common_nav_movies',4); shot('posters'); chip('Кино 1'); shot('posters-cat'); tap('Кино с постером 1',5); shot('poster-movie'); key(4); alive('xtream')
def file():
    """#4881, #4886: плейлист из файла, окно добавления закрывается само."""
    subprocess.run(['adb','push','w/pl.m3u','/sdcard/Download/spisok.m3u']); sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/spisok.m3u')
    tap('@common_nav_settings',3); tap('@settings_playlists',4); tap('@setup_add_playlist',3); tap('@setup_local_file',5); shot('picker',False)
    if not find('spisok'):
        sh('input tap 60 120'); time.sleep(2); tap('Downloads',3,must=False) or tap('Загрузки',3,must=False); shot('picker2',False)
    t=time.time(); f=[x for x in nodes() if x[0].startswith('spisok')]; b=f[0][2] if f else [0]*4; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1); shot('file-1',False)
    for _ in range(20):
        if find1(S['settings_playlists']) and not find1(S['setup_local_file']): break
        time.sleep(1)
    else: notes.append('окно добавления файла не закрылось')
    print('файл: окно закрылось за',round(time.time()-t,1)); shot('file-done',False); time.sleep(8); shot('file-later'); alive('file'); key(4)
def errors():
    """Пустые страницы и ошибки: рисунок и слова по середине."""
    tap('@common_nav_series',5); both('no-series'); tap('@common_nav_movies',4); chip(S['content_category_favorites']) if 'content_category_favorites' in S else None; shot('no-films')
    tap('@search_channels',4); tap('@recording_title',4); both('no-recordings'); key(4); time.sleep(2)
    tap('@common_nav_search',3); edit(0,'qqqzzz'); time.sleep(4); keyboard(); both('no-search'); key(4); time.sleep(2)
    chip('Спорт'); tap('@common_nav_search',3); edit(0,'41'); key(4); key(4); time.sleep(2)
    for _ in range(7):
        if find1('Нет сигнала'): break
        swipe(.5,.65,.5,.25,300)
    tap('Нет сигнала',25); shot('dead'); turn(1); time.sleep(2); shot('dead-land'); turn(0); key(4); time.sleep(2); tap('@content_close',2,must=False)
    tap('@common_nav_settings',3); tap('@settings_playlists',4); tap('@setup_add_playlist',3); tap('@setup_from_clipboard',2); shot('no-clip',False); time.sleep(7)
    tap('@mobile_playlist_link'); edit(0,'http://10.0.2.2:8000/none.m3u'); keyboard(); tap('@setup_start_import',14); both('bad-link'); alive('errors')
def find1(w): return any(w in (x[0],x[1]) for x in nodes())
def pip():
    tap('@search_channels',4); chip('Каналы 1'); both('logos'); chip('Общие'); tap('Первый канал 1',10); key(3); time.sleep(4); shot('pip'); launch(); time.sleep(5); shot('pip-back'); alive('pip'); key(4)
def big():
    if FONT!=1: return
    sh('settings put system font_scale 1.5'); time.sleep(5); launch(); time.sleep(4); both('font150'); tap('@common_nav_settings',3); shot('font150-settings'); tap('@search_channels',2); tap('Матч ТВ 3',8); shot('font150-player'); turn(1); w,h=size(); sh(f'input tap {w//2} {h//2}'); time.sleep(1); shot('font150-land'); turn(0); key(4); key(4)
    sh('settings put system font_scale 1.0'); time.sleep(3)
def rows():
    r=[x[0] for x in nodes() if re.match(r'^\d+ +\S',x[0]) and x[2][1]>100*D]
    return (r[0][:16]+' .. '+r[-1][:16]) if r else 'НЕТ СТРОК'
def scrolls():
    """Держит ли список место: верх и низ после каждого пролистывания, с поиском перед ним и без."""
    for k in range(4):
        chip('Общие'); chip('Спорт')
        if k%2: tap('@common_nav_search',3); edit(0,'41'); key(4); key(4); time.sleep(2)
        print('ROUND',k,'поиск' if k%2 else 'без поиска','|',rows(),flush=True)
        for i in range(5):
            swipe(.5,.65,.5,.25,300); print('  ',k,i,rows(),flush=True)
        time.sleep(4); e=rows(); print('  ',k,'позже',e,flush=True)
        if 'Нет сигнала'[:9] not in e: notes.append(f'последний канал не виден, круг {k}: {e}'); shot(f'scroll{k}',False)

def sw(x0,y0,x1,y1,ms=250,name=None,wait=2):
    """Жест в точках экрана; с именем: снимок на полпути, палец ещё на экране."""
    c=f'input swipe {int(x0)} {int(y0)} {int(x1)} {int(y1)} {ms if not name else 3500}'
    if not name: sh(c); time.sleep(wait); return
    q=subprocess.Popen(['adb','shell',c]); time.sleep(2.6); shot('hold-'+name,False); q.wait(); time.sleep(wait)
def seen(): return [x for x in nodes() if x[0] or x[1]]
def words(): return ' | '.join((x[0] or x[1])[:22] for x in seen()[:9])
def ok(what,cond):
    print('ЖЕСТ','да ' if cond else 'НЕТ',what,'' if cond else words(),flush=True)
    if not cond: notes.append('жест не сработал: '+what); shot('bad',False)
def has(k): return find1(S[k[1:]] if k.startswith('@') else k)
def swipes():
    w,h=size(); m=-1 if lang=='ar' else 1; mid=w/2; go=lambda y,d,**k: sw(mid-d*m*w*.3,y,mid+d*m*w*.3,y,**k)   # d=1: к предыдущему
    bar=[x for x in nodes() if x[0]==S['common_nav_movies']][-1][2]; by=(bar[1]+bar[3])/2; bx=(bar[0]+bar[2])/2
    sw(bx,by,bx,by,name='bar'); tap('@search_channels',2)
    one=lambda k: w/8*(2*k+1) if m>0 else w-w/8*(2*k+1)
    title=lambda: [x[0] for x in nodes() if x[2][3]<110*D and x[0]][:1]
    sw(one(0),by,one(2),by,name='slide'); ok('скольжение по панели к сериалам',title()==[S['common_nav_series']])
    go(h*.5,1); ok('свайп от сериалов к фильмам или другой категории',True); print(title(),words())
    tap('@search_channels',3); chip('Спорт'); shot('chips-middle',False); y=122*D; sw(mid+m*w*.3,y,mid-m*w*.2,y,name='strip'); shot('strip-end',False)
    tap('@search_channels',3); chip('Общие'); a=rows(); go(h*.5,-1,name='category'); b=rows(); print(a,'->',b); ok('следующая категория',a!=b and 'НЕТ' not in b)
    go(h*.5,1); c=rows(); print('обратно',c); ok('категория назад',c==a)
    sw(mid,h*.7,mid,h*.45); go(h*.5,1,ms=2500) ; tap('@common_nav_settings',3); go(h*.5,1); ok('из настроек к сериалам',title()==[S['common_nav_series']])
    tap('@common_nav_movies',4); chip('Фильмы 1'); f=[x for x in nodes() if 'Осенний марафон' in x[0]]
    if f: b=f[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); ok('фильм открыт',has('@content_play')); go(h*.6,1,name='page'); ok('фильм закрыт свайпом',not has('@content_play'))
    else: notes.append('нет фильмов')
    tap('@common_nav_settings',3); tap('@settings_theme',3); q=[x for x in nodes() if x[2][1]>h*.3 and x[0]]; y=(q[0][2][1]+q[0][2][3])/2 if q else h*.7
    y=max(y,h*.55); sw(mid,y,mid,min(h-60*D,y+h*.3),name='sheet'); time.sleep(1); ok('шторка закрыта свайпом',has('@common_nav_movies') and has('@settings_playlists'))
    tap('@settings_playlists',3); go(h*.6,1); ok('плейлисты закрыты свайпом',has('@common_nav_movies'))
    tap('@search_channels',3); chip('Общие'); n=find('Матч ТВ 3'); b=n[2]; sw((b[0]+b[2])/2,(b[1]+b[3])/2,(b[0]+b[2])/2,(b[1]+b[3])/2,name='row'); key(4) if not has('@common_nav_movies') else None; time.sleep(1)
    if not has('@common_nav_movies'): key(4)
    tap('Матч ТВ 3',10); py=24*D+w*9/32; name=lambda: [x[0] for x in nodes() if x[2][1]>24*D+w*9/16-4 and x[0]][:1]; a=name()
    sw(w*.8,py*1.35,w*.3,py*1.35,name='zap'); time.sleep(5); b=name(); print(a,'->',b); ok('канал вбок',a!=b)
    go(h*.75,-1); ok('список и программа',has('Сегодня') or not find1('Программа') or any(re.match(r'\d\d:\d\d$',x[0]) and x[2][1]>h*.4 for x in nodes())); shot('programme-tab',False); go(h*.75,1); print('вчера',words()); shot('programme-day',False)
    sw(mid,py*1.3,mid,py*.4); time.sleep(3); shot('expanded',False); s2=size(); ok('вверх на весь экран',s2[0]>s2[1]); key(4); time.sleep(3)
    turn(0); w0,h0=size(); ok('снова страница',w0<h0)
    sw(mid,py,mid,py+w*9/16*.15,name='pull-little'); ok('чуть потянул: остался',not has('@common_nav_settings') ); shot('pull-back',False)
    sw(mid,py,mid,py+h*.3,name='pull'); time.sleep(1); ok('вниз в мини',has('@content_close')); shot('mini')
    z=find('@content_close')[2]; my=(z[1]+z[3])/2; sw(mid,my,mid,my-h*.15); time.sleep(2); ok('мини вверх: открыт',not has('@common_nav_settings')); shot('mini-up',False)
    sw(mid,py,mid,py+h*.3); time.sleep(2); sw(w*.35,my,w*.95,my,name='mini'); ok('мини вбок: закрыт',not has('@content_close') and has('@common_nav_movies')); shot('mini-gone')
    turn(1); time.sleep(2); shot('land'); tap('Матч ТВ 3',9,must=False); W,H=size(); shot('land-player',False); sw(W*.5,H*.3,W*.5,H*.75,name='land-zap'); time.sleep(4); sw(W*.7,H*.4,W*.35,H*.4,name='land-side'); time.sleep(4); corner(76,28*D); shot('land-list',False); sw(W*.5 if m>0 else W*.5,H*.5,W*.5+m*W*.35,H*.5,name='land-list'); shot('land-list-gone',False); turn(0); time.sleep(3); shot('end',False)

def gest():
    """Страница «Жесты»: строка говорит, что выбрано; выбор действует, переживает перезапуск, сбрасывается."""
    def page():
        tap('@common_nav_settings',3)
        for _ in range(8):
            if has('@mobile_gestures'): break
            swipe(.5,.6,.5,.35,900)
        tap('@mobile_gestures',3)
    def under(a,b):
        """Текст строки под названием a (последнего видимого раздела)."""
        t=[x for x in nodes() if x[0]]; return any(t[i][0]==S[a] and t[i+1][0]==S[b] for i in range(len(t)-1))
    def upto(k,back=False):
        for _ in range(8):
            if has(k): return
            swipe(.5,.35,.5,.6,900) if back else swipe(.5,.6,.5,.35,900)
    page(); shot('gestures'); ok('страница открыта',has('@mobile_gesture_tap'))
    upto('@mobile_swipe_right'); ok('вправо: следующий',under('mobile_swipe_right','player_next_channel_in_list')); shot('gestures2')
    tap('@mobile_swipe_right',2); shot('gestures-pick'); tap('@content_channel_overlay_title',3); ok('строка сменилась',under('mobile_swipe_right','content_channel_overlay_title'))
    upto('@mobile_gestures_reset'); shot('gestures3'); turn(1); shot('gestures-land'); turn(0)
    sh('am force-stop '+P); launch(); time.sleep(14); page(); upto('@mobile_swipe_right'); ok('выбор пережил перезапуск',under('mobile_swipe_right','content_channel_overlay_title')); key(4)
    tap('@search_channels',3); chip('Общие'); tap('Матч ТВ 3',10); w,h=size(); py=24*D+w*9/32; sw(w/2,py*1.3,w/2,py*.4); time.sleep(3); W,H=size(); print('экран',W,H)
    sw(W*.3,H*.35,W*.7,H*.35); time.sleep(2); ok('свайп вправо открыл список каналов',any(re.match(r'\d+ +(Россия 1 HD 2|Первый канал 1)$',x[0]) for x in nodes())); shot('list-by-swipe',False); key(4); time.sleep(1); key(4); time.sleep(2); turn(0); key(4); time.sleep(2); tap('@content_close',2,must=False)
    page(); upto('@mobile_gestures_reset'); tap('@mobile_gestures_reset',2); upto('@mobile_swipe_right',True); ok('вернулось как было',under('mobile_swipe_right','player_next_channel_in_list')); shot('gestures-reset')

GEST=[False]
def gestural():
    sh('cmd overlay enable-exclusive --category com.android.internal.systemui.navbar.gestural'); time.sleep(4); GEST[0]='gestural' in sh('cmd overlay list | grep "\\[x\\]"'); print('жестовая навигация',GEST[0],'sdk',sh('getprop ro.build.version.sdk').strip())
def back(edge=None):
    """Системное «Назад»: свайп от края, где он есть."""
    if not GEST[0]: key(4); time.sleep(1); return
    w,h=size(); r=(lang=='ar') if edge is None else edge
    sh(f'input swipe {w-2 if r else 2} {int(h*.45)} {int(w*.45)} {int(h*.45)} 150'); time.sleep(1.8)
def front(): return P in sh('dumpsys window | grep mCurrentFocus') or P in sh('dumpsys activity activities | grep -m1 -i ResumedActivity')
def rowsof():
    """Нажимаемое на экране: первая надпись и место."""
    r=[]
    def lab(e): return next((x.get('text') or x.get('content-desc') for x in e.iter() if x.get('text') or x.get('content-desc')),'')
    try: root=ET.fromstring(dump())
    except Exception: return r
    for e in root.iter('node'):
        if e.get('clickable')=='true' and e.get('package')==P and lab(e): r.append((lab(e),list(map(int,re.findall(r'-?\d+',e.get('bounds'))))))
    return r
bad=[]
def home():
    """Вернуть приложение на экран после закрытия."""
    if not front(): launch(); time.sleep(6)
def left(name,mark):
    """Шаг назад сделан: приложение на экране и снова видно mark."""
    f=front(); s=f and has(mark); print('НАЗАД','да ' if s else 'НЕТ',name,'' if s else ('ЗАКРЫЛО ПРИЛОЖЕНИЕ' if not f else words()),flush=True)
    if not s: notes.append('назад: '+name+(' закрыло приложение' if not f else ' не вернул')); shot('back-bad',False); home()
    return s
def crawl(where,mark,skip=(),reopen=None,pages=14):
    """Открыть каждую строку страницы и уйти назад."""
    done=set(); same=0
    for _ in range(pages):
        w,h=size(); vis=[x for x in rowsof() if x[1][1]>90*D and x[1][3]<h-(150*D if where=='настройки' else 30*D) and x[0] not in done and x[0] not in skip]
        if not vis:
            a=[x[0] for x in rowsof()]; swipe(.5,.62,.5,.38,900); same=same+1 if [x[0] for x in rowsof()]==a else 0
            if same: break
            continue
        l,b=vis[0]; done.add(l); at((b[0]+b[2])/2,(b[1]+b[3])/2,2.5)
        now=[x[0] for x in rowsof()]
        if front() and l in now and has(mark): at((b[0]+b[2])/2,(b[1]+b[3])/2,1.5); print('  переключатель',l[:30]); continue
        back()
        if not left(where+' › '+l[:40],mark) and reopen: reopen()
def backs():
    gestural(); w,h=size(); tab=lambda k: tap(k,3)
    def sett(): home(); [key(4) for _ in range(0)]; tab('@common_nav_settings') if has('@common_nav_settings') else None
    sett(); crawl('настройки','@common_nav_movies',(S['settings_device_mode'],S['more_profile_switch']),sett,60)
    def lists(): sett(); [swipe(.5,.35,.5,.8,200) for _ in range(9)]; tap('@settings_playlists',3)
    lists(); crawl('плейлисты','@settings_playlists',(S['common_back'],),lists,10)
    def add(): lists(); tap('@setup_add_playlist',3)
    add(); crawl('добавить','@setup_add_playlist',(S['common_back'],S['setup_from_clipboard']),add,8)
    back(); left('добавить → плейлисты','@settings_playlists'); back(); left('плейлисты → настройки','@common_nav_movies')
    [swipe(.5,.35,.5,.8,200) for _ in range(9)]; tap('@more_profile_switch',4); shot('gate',False); tap('@profiles_add',3); back(); left('новый профиль → профили','@profiles_add'); back(); left('профили → приложение','@common_nav_movies')
    tab('@common_nav_settings'); back(); left('настройки → каналы','@recording_title')
    tab('@search_channels')
    tap('@recording_title',3); back(); left('записи','@common_nav_movies')
    tap('@common_nav_search',3); edit(0,'41'); keyboard(); back(); left('поиск','@common_nav_movies')
    tap('@content_category_browser_title',3); back(); left('все категории','@common_nav_movies')
    n=find('Матч ТВ 3'); b=n[2]; X=(b[0]+b[2])/2; Y=(b[1]+b[3])/2; sh(f'input swipe {X} {Y} {X} {Y} 900'); time.sleep(2); shot('menu',False)
    menu=[x[0] for x in rowsof()]; print('меню канала',menu); back(); left('меню канала','@common_nav_movies')
    for l in menu:
        if l in (S['common_nav_guide'],S['common_nav_guide_short']): sh(f'input swipe {X} {Y} {X} {Y} 900'); time.sleep(2); tap(l,4); back(); left('программа из меню','@common_nav_movies')
    tap('Матч ТВ 3',8); w,h=size(); py=24*D+w*9/32
    for t in ('@common_nav_guide_short',):
        if has(t): tap(t,3); shot('player-guide',False); back(); left('программа из плеера → плеер внизу','@common_nav_movies')
    at(w/2,py,.6); more=[x for x in rowsof() if x[1][3]<24*D+w*9/16+4]; print('кнопки плеера',[x[0] for x in more])
    for l,b in more:
        if l in (S.get('common_back'),S.get('content_close')): continue
        at(w/2,py,.7) if l not in [x[0] for x in rowsof()] else None; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); W,H=size()
        if W>H: back(); time.sleep(2); turn(0)
        elif not any(x[2][1]>24*D+w*9/16 and 'Матч' in x[0] for x in nodes()): back()
        else: time.sleep(4); continue
        print('  кнопка',l,'|',words()); 
        if not front(): notes.append('назад: плеер › '+l+' закрыло приложение'); home(); break
    time.sleep(4); back(); left('плеер → мини','@common_nav_movies'); shot('mini',False); tap('@content_close',2,must=False)
    tab('@common_nav_movies'); chip('Фильмы 1'); f=[x for x in nodes() if 'Осенний марафон' in x[0]]
    if f: b=f[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); back(); left('фильм','@common_nav_movies')
    tab('@common_nav_settings'); tap('@settings_playlists',3); back(True); left('плейлисты, свайп справа','@common_nav_movies')
    tab('@common_nav_settings'); turn(1); tap('@settings_playlists',3); back(); left('плейлисты на боку','@common_nav_movies'); turn(0)
    tab('@common_nav_settings'); tap('@settings_playlists',3); key(3); time.sleep(3); launch(); time.sleep(4); back(); left('плейлисты после сворачивания','@common_nav_movies')
    tab('@search_channels'); chip('Спорт'); back(); print('с категории:',words()); shot('live-back',False); left('первый свайп на каналах','@common_nav_movies'); time.sleep(5); back(); left('ещё один позже','@common_nav_movies'); back(); time.sleep(4); leaves()

def backs2():
    """Профили, меню плейлиста, плеер: каждый шаг назад."""
    gestural(); w,h=size()
    top=lambda: [swipe(.5,.35,.5,.8,200) for _ in range(5)]
    def gate(): home(); (tap('@common_nav_settings',3) if has('@common_nav_settings') else None); top(); tap('@more_profile_switch',4)
    G='@profiles_gate_title'; A='@common_nav_settings'
    gate(); shot('gate',False); tap('@profiles_add',4); shot('new-profile',False); back(); left('один профиль: новый → профили',G); back(); left('один профиль: профили → приложение',A)
    gate(); tap('@profiles_add',4); edit(0,'Two'); keyboard(); scroll_to(S['profiles_create']); tap('@profiles_create',4); shot('new-lists',False); tap('@setup_add_playlist',3,must=False); back(); shot('new-lists-back',False); left('новый профиль: добавить → плейлисты','@setup_skip_for_now'); back(); time.sleep(3); left('новый профиль: плейлисты → приложение',A)
    gate(); shot('gate2',False); tap('@profiles_add',4); back(); left('два профиля: новый → профили',G); back(); left('два профиля: профили → приложение',A)
    gate(); back(); left('два профиля: сразу назад',A)
    gate()
    if has('@common_back'): tap('@common_back',3); left('два профиля: стрелка',A); gate()
    tap(S.get('setup_default_profile','Профиль'),6); shot('switched',False)
    home(); tap('@common_nav_settings',3); top(); tap('@settings_playlists',3)
    L='@setup_add_playlist'; ls=[x for x in rowsof() if 'лейлист' in x[0]]; print('плейлисты',[x[0] for x in ls]); name=ls[-1][0] if ls else 'Мой плейлист'
    tap(name,3); shot('list-menu',False); back(); left('меню плейлиста',L)
    tap(name,3); tap('@common_edit',3); shot('list-edit',False); back(); left('изменить плейлист',L)
    tap(name,3); tap('@common_delete',3); shot('list-delete',False); back(); left('удалить плейлист?',L); back(); left('плейлисты',A)
    tap('@settings_device_mode',3); back(); left('тип устройства',A)
    tap('@common_nav_series',3); f=[x for x in rowsof() if 'Следствие' in x[0]]
    if f: b=f[0][1]; at((b[0]+b[2])/2,(b[1]+b[3])/2,4); shot('series',False); back(); left('сериал',A)
    else: print('сериала нет',words())
    tap('@search_channels',3); tap('Матч ТВ 3',9); w,h=size(); py=24*D+w*9/32; sw(w/2,py*1.3,w/2,py*.4); time.sleep(3); W,H=size(); print('экран',W,H)
    corner(76,28*D); shot('panel',False); back(); shot('panel-back',False); print('список → видео',front(),size())
    corner(28,28*D); shot('more',False); r=[x[0] for x in rowsof()]; print('ещё',r); back(); print('ещё → видео',front(),size())
    for l in r[:12]:
        corner(28,28*D); 
        if not tap(l,3,must=False): print('  нет',l); back(); continue
        print('  ещё ›',l[:30],'|',words()); back(); time.sleep(1); print('    назад: на экране',front(),size(),words()[:60])
        if not front(): notes.append('назад: плеер › '+l+' закрыло приложение'); home(); break
        if has(A) or size()[0]<size()[1]: break
    if size()[0]>size()[1] and GEST[0]:
        W,H=size(); c=f'input swipe 2 {int(H*.45)} {int(W*.4)} {int(H*.45)} 150'; sh(c+'; sleep 0.8; '+c); time.sleep(3); print('два свайпа подряд на весь экран: вышли',size()[0]<size()[1])
    for _ in range(3):
        if has(A) or not front(): break
        back(); print('дальше назад',front(),size(),words()[:60])
    left('плеер → приложение',A); tap('@content_close',2,must=False)
    sh('am force-stop '+P); launch(); time.sleep(12); shot('cold',False)
    if has(G): tap('@profiles_add',4); back(); left('холодный старт: новый → профили',G); back(); time.sleep(2); print('холодный старт: с профилей вышли',not front())
def film(name,act,sec=6):
    """Запись экрана, пока идёт act."""
    p=subprocess.Popen(['adb','shell',f'screenrecord --bit-rate 12000000 --time-limit {sec} /sdcard/{name}.mp4']); time.sleep(1.5); act(); p.wait(timeout=40); time.sleep(1)
    subprocess.run(['adb','pull',f'/sdcard/{name}.mp4',f'out/{name}.mp4'],capture_output=True)
def cards():
    """Настройки: карточка кончается целой строкой, без пустой подложки над панелью; переход между разделами."""
    w,h=size(); tabs=[x for x in nodes() if x[0] in (S['common_nav_settings'],S['search_channels'])]
    at=lambda k: [x for x in tabs if x[0]==S[k]][-1][2]; mid=lambda b: f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'
    film('switch',lambda: (sh(mid(at('common_nav_settings'))),time.sleep(1),sh(mid(at('search_channels'))),time.sleep(1),sh(mid(at('common_nav_settings')))),9)
    tap('@common_nav_settings',2); shot('cards')
    for i,d in enumerate((.13,.09,.2,.31,.17,.4,.6,.6)): swipe(.5,.7,.5,.7-d,500); time.sleep(.6); shot(f'cards{i+2}')
    film('scroll',lambda: (sh(f'input swipe {w//2} {int(h*.35)} {w//2} {int(h*.7)} 1200'),time.sleep(.6),sh(f'input swipe {w//2} {int(h*.6)} {w//2} {int(h*.4)} 900')),7)
    turn(1); shot('cards-land'); 
    for i in range(3): swipe(.6,.68,.6,.4,500); time.sleep(.6); shot(f'cards-land{i+2}')
    turn(0); shot('cards-turned')
    for _ in range(9): swipe(.5,.3,.5,.85,150)
    tap('@settings_playlists',3,must=False); shot('playlists'); tap('@setup_add_playlist',3); both('ways'); key(4); time.sleep(2); key(4); time.sleep(2)
    sh('settings put system font_scale 1.5'); time.sleep(4); shot('font150'); swipe(.5,.7,.5,.4,500); shot('font150-2')
def pageswipes():
    """Первый свайп к программе после каждого открытия канала."""
    w,h=size(); mid=w/2; bad=0; N=14
    chip('Общие')
    prog=lambda: any(x[0]=='Сегодня' for x in nodes())
    for i in range(N):
        if i%2==0: sh('am force-stop '+P); launch(); time.sleep(12); chip('Общие')
        tap(('Матч ТВ 3','Россия 1 HD 2')[i%2],(10,3,6,1.5)[i%4])
        if i%3==2: py=24*D+w*9/32; sw(w*.8,py*1.35,w*.3,py*1.35); time.sleep(3)
        if i%2: nodes()
        sh(f'log -p i -t OwnTV-SW "=== {i}"')
        sw(mid+w*.3,h*.75,mid-w*.3,h*.75); r=prog(); bad+=not r
        print('СВАЙП','да ' if r else 'НЕТ',i,flush=True)
        if not r: shot('miss',False); sw(mid+w*.3,h*.75,mid-w*.3,h*.75); print('   второй',prog(),flush=True)
        key(4); time.sleep(2); tap('@content_close',3,must=False)
    print('ИТОГ не сработал',bad,'из',N,flush=True)

def note(what,cond,extra=''):
    print('ШАГ','да ' if cond else 'НЕТ',what,extra,flush=True)
    if not cond: notes.append('шаг: '+what+' '+extra); shot('step-bad',False)
def grab():
    subprocess.run('adb exec-out screencap -p > g.png',shell=True)
    try: return Image.open('g.png').convert('RGB').resize((270,585) if size()[0]<size()[1] else (585,270))
    except Exception: return None
def moving(sec=2):
    """Картинка идёт: на проверочном видео всё время что-то движется."""
    for k in range(3):
        a=grab(); time.sleep(sec); b=grab()
        if a and b and a.size==b.size: break
        print('снимок экрана не получился',bool(a),bool(b),flush=True)
    else: return False
    from PIL import ImageChops
    if sum(1 for p in b.getdata() if max(p)-min(p)>150)<b.size[0]*b.size[1]*.03: return False   # кружок не картинка
    d=ImageChops.difference(a,b).convert('L').crop((0,30,a.size[0],a.size[1])); return sum(1 for v in d.getdata() if v>40)>60
def until(f,t):
    z=time.time()
    while time.time()-z<t:
        if f(): return round(time.time()-z)
        time.sleep(1)
    return None
def pick(name,root=False):
    """Файл в системном окне выбора: в «Загрузках» или в памяти телефона."""
    model=sh('getprop ro.product.model').strip(); vis=lambda: [x for x in nodes() if x[0]==name]
    slow=int(sh('getprop ro.build.version.sdk'))<29
    def press(x):
        b=x[2]; X,Y=int((b[0]+b[2])/2),int((b[1]+b[3])/2)
        if slow and kind=='plain':
            was=dump(); [emu(f'event mouse {X} {Y} 0 {k}') or time.sleep(.09) for k in (1,0)]; time.sleep(2.5)
            print('касание экраном',x[0] or x[1],'экран сменился',dump()!=was,flush=True); return
        # Android 7 считает такое касание мышью: файл открывает двойное
        if slow and x[0] in (name,'Download'):
            open('two.txt','w',newline='\n').write(f'type= raw events\ncount= 1\nspeed= 1.0\nstart data >>\nTap({X},{Y},40)\nUserWait(90)\nTap({X},{Y},40)\n'); subprocess.run(['adb','push','two.txt','/data/local/tmp/two.txt'],capture_output=True)
            q=sh('monkey -f /data/local/tmp/two.txt 1'); time.sleep(2); same=[y for y in nodes() if y[0]==x[0]]
            if same and [y for y in nodes() if y[1]=='Show roots']: print('двойное касание не открыло',q[-120:].replace(chr(10),' '),flush=True); sh('input keyevent 66')
        else: sh(f'input tap {X} {Y}')
        time.sleep(2.5)
    if int(sh('getprop ro.build.version.sdk'))<29 and not vis():
        m=[x for x in nodes() if x[1]=='More options']
        if m:
            press(m[0]); q=[x for x in nodes() if 'Show internal storage' in x[0]]
            press(q[0]) if q else key(4)
        d=[x for x in nodes() if x[1]=='Show roots']
        if d: press(d[0]); q=[x for x in nodes() if x[0] and x[0]==model]; print('корни',[x[0] for x in nodes() if x[0]][:10]); press(q[-1]) if q else None
        for hop in range(2):
            for _ in range(4):
                if vis(): press(vis()[0]); return True
                if hop==0 and [x for x in nodes() if x[0]=='Download'] and not root: break
                swipe(.5,.75,.5,.35,300)
            g=[x for x in nodes() if x[0]=='Download']
            if g: press(g[0])
        shot('picker-lost',False); return False
    for k in range(3):
        f=vis()
        if f: press(f[0]); return True
        d=[x for x in nodes() if x[1] in ('Show roots','Open navigation drawer')]
        if d: press(d[0])
        r=[x for x in nodes() if x[0] and (x[0]==model or model[:12] in x[0] or 'Internal storage' in x[0])]
        if not r:
            key(4); m=[x for x in nodes() if x[1]=='More options']
            if m: press(m[0]); q=[x for x in nodes() if 'internal storage' in x[0].lower() or 'internal storage' in x[0]]; print('меню',[x[0] for x in nodes() if x[0]][:8]); press(q[0]) if q else key(4)
            continue
        press(r[-1])
        for _ in range(6):
            f=vis()
            if f: press(f[0]); return True
            g=[x for x in nodes() if x[0] in ('Download','Downloads')]
            if g and not root: press(g[0]); root=True; continue
            swipe(.5,.75,.5,.35,300)
    shot('picker-lost',False); return False
def files():
    for a,b in (('pl.m3u','/sdcard/Download/spisok.m3u'),('vod.m3u','/sdcard/kino.m3u'),('big.m3u','/sdcard/Download/big.m3u8'),('huge.m3u','/sdcard/Download/huge.m3u'),('p.jpg','/sdcard/Download/foto.jpg'),('gz.m3u.gz','/sdcard/Download/szhat.m3u.gz'),('u16.m3u','/sdcard/Download/bloknot.m3u')): subprocess.run(['adb','push','w/'+a,b],capture_output=True); sh(f'am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{b}')
    print(sh('ls -la /sdcard/Download /sdcard/kino.m3u'),sh('getprop dalvik.vm.heapgrowthlimit').strip(),sh('getprop dalvik.vm.heapsize').strip())
    def ways(): home(); [key(4) for _ in range(4) if not has('@common_nav_settings')]; tap('@common_nav_settings',3); [swipe(.5,.35,.5,.8,200) for _ in range(6)]; tap('@settings_playlists',3); tap('@setup_add_playlist',3)
    for name,root,wait in (('spisok.m3u',False,60),('kino.m3u',True,60),('foto.jpg',False,25),('bloknot.m3u',False,60),('szhat.m3u.gz',False,60),('big.m3u8',False,150),('huge.m3u',False,400)):
        ways(); tap('@setup_local_file',5); z=time.time()
        if not pick(name,root): note('найти '+name,False); key(4); key(4); continue
        time.sleep(1) if name!='foto.jpg' else None; shot('f-read',False) if name!='foto.jpg' else None
        end=lambda: 'плейлисты' if has('@settings_playlists') and not has('@setup_local_file') and has('@setup_add_playlist') else 'не плейлист' if has('@mobile_file_not_playlist') else 'ошибка' if has('@settings_sources_import_failed') else ''
        r=until(end,wait); e=end(); shot('f-'+name[:5],False); print('ФАЙЛ',name,'итог:',e,'через',round(time.time()-z),'с |',words(),flush=True); note('файл '+name,(e=='плейлисты') if name!='foto.jpg' else e=='не плейлист',e); alive(name)
        if e!='плейлисты':
            [key(4) for _ in range(3) if not has('@common_nav_settings')]
        elif name=='kino.m3u':
            time.sleep(12); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@common_nav_movies',4); shot('f-movies',False); print('фильмы',words()); chip('Боевики'); time.sleep(3); shot('f-movies2',False); note('фильмы из файла видны',any('Кинолента' in x[0] for x in nodes()),words())
    home(); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@search_channels',4); shot('f-end',False); print('память',sh('dumpsys meminfo '+P+' | grep -E "TOTAL|Java Heap"'))
def emu(c): subprocess.run(['adb','emu']+c.split(),capture_output=True)
def opened(): return len(re.findall(r'OwnTV-LivePreviewEngine: play\(\)',subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace')))
def focus(t): print('ЗВУК',t,'|',' '.join(re.findall(r'(?:source:|client: |gain: |loss: |-- pack: )\S+',sh('dumpsys audio | grep -A8 -i "Audio Focus stack"')))[:400],'|',sh('dumpsys audio | grep -iE "ringer mode|mMode|- mode \\("')[:200].replace(chr(10),' '),'|',sh('dumpsys telephony.registry | grep -m2 mCallState').replace(chr(10),' '),flush=True)
def events():
    api=int(sh('getprop ro.build.version.sdk')); chip('Общие'); tap('Матч ТВ 3',12); note('канал играет',moving())
    n0=opened()
    for r in (1,0,3,0,1,0): sh('settings put system accelerometer_rotation 0'); sh(f'settings put system user_rotation {r}'); time.sleep(.7)
    time.sleep(3); note('поворот шесть раз подряд: играет',moving()); note('поворот не открывает канал заново',opened()==n0,f'{n0} → {opened()}'); shot('ev-turned',False)
    turn(1); note('на боку играет',moving()); shot('ev-land',False)
    for side in ('на боку','прямо'):
        if side=='прямо': turn(0)
        emu('gsm call 5551234'); time.sleep(6); shot('ev-ring',False); focus('звонит'); note('звонит '+side+': канал молчит и ждёт',not re.search(r'state=PLAYING|state=3',sess()),sess()[:60])
        emu('gsm accept 5551234'); time.sleep(5); shot('ev-call',False); focus('говорит'); note('разговор '+side+': канал молчит',not re.search(r'state=PLAYING|state=3',sess()));  emu('gsm cancel 5551234'); time.sleep(7)
        if not front(): print('звонок увёл с экрана'); launch(); time.sleep(6)
        t=until(moving,25); note('после звонка '+side+': играет дальше',t is not None,str(t)); shot('ev-after-call',False)
    key(3); time.sleep(4); shot('ev-home',False); print('в углу играет',moving(),sess()[:60]); launch(); time.sleep(6); note('свернул и вернул: играет',until(moving,20) is not None); shot('ev-back',False)
    key(26); time.sleep(5); print('экран погашен:',sess()[:60]); sh('input keyevent 224'); sh('wm dismiss-keyguard'); time.sleep(6)
    if not front(): launch(); time.sleep(5)
    note('погасил и включил экран: играет',until(moving,20) is not None)
    n0=opened(); print('сеть до',net()); sh('svc wifi disable'); time.sleep(4); print('сеть после',net()); t=until(moving,45); time.sleep(12); note('Wi-Fi → мобильная: играет',moving(),f'{t} с, открытий {opened()-n0}'); shot('ev-cell',False)
    sh('svc data disable'); time.sleep(20); shot('ev-off20',False); print('без сети 20 с:',words()); time.sleep(30); shot('ev-off50',False); print('без сети 50 с:',words(),'играет',moving()); time.sleep(60); shot('ev-off110',False)
    sh('svc data enable'); t=until(moving,90); note('сеть вернулась: канал сам пошёл',t is not None,f'{t} с'); shot('ev-on',False)
    sh('svc wifi enable'); time.sleep(20); note('мобильная → Wi-Fi: играет',until(moving,30) is not None,net()); alive('events')
    sh('svc wifi disable'); sh('svc data disable'); key(4); time.sleep(2); tap('@content_close',2,must=False); tap('Матч ТВ 3',30); shot('ev-open-off',False); print('открыл канал без сети:',words()); sh('svc data enable'); sh('svc wifi enable'); t=until(moving,90); note('открытый без сети канал пошёл, когда сеть есть',t is not None,f'{t} с'); shot('ev-open-on',False)
def sess(): return ' '.join(re.findall(r'state=PlaybackState \{[^}]{0,60}',sh('dumpsys media_session')))
def net(): return ' '.join(re.findall(r'(?:type: |ni\{\[type: )(\w+)',sh('dumpsys connectivity | grep -i "NetworkAgentInfo"'))[:3])
def update():
    """2.9.21 с плейлистами, избранным и историей, поверх неё новая сборка."""
    def fav(name): X=find(name); b=X[2]; sh(f'input swipe {b[0]+20} {(b[1]+b[3])//2} {b[0]+20} {(b[1]+b[3])//2} 900'); time.sleep(2); tap('@content_add_favourite',2)
    ver=lambda: re.findall(r'(?:versionName|lastUpdateTime)=(.+)',sh('dumpsys package '+P))[:2]
    chip('Общие'); fav('Матч ТВ 3'); fav('ТНТ4 HD 4'); chip('Спорт'); fav('Первый канал 21')
    tap('@common_nav_settings',3); tap('@settings_theme',3); shot('theme',False); key(4) if has('@common_nav_movies') is False else None; [swipe(.5,.35,.5,.8,200) for _ in range(6)]
    tap('@settings_playlists',3); tap('@setup_add_playlist',3); tap('@setup_xtream',3); edit(0,'http://10.0.2.2:8000'); keyboard(); edit(1,'u'); keyboard(); edit(2,'p'); keyboard(); scroll_to(S['setup_start_import']); tap('@setup_start_import',20); shot('u-lists',False)
    def lists():
        home(); [key(4) for _ in range(4) if not has('@common_nav_settings')]; tap('@common_nav_settings',3); [swipe(.5,.35,.5,.8,200) for _ in range(6)]; tap('@settings_playlists',4); r=sorted(x[0] for x in rowsof() if x[1][1]>90*D and x[0]!=S['setup_add_playlist']); key(4); time.sleep(1); return r
    def favs():
        tap('@search_channels',3); chip(S['content_category_favorites']); r=[re.sub(r'^\d+ +','',x[0]) for x in nodes() if re.match(r'^\d+ +\S',x[0]) and x[2][1]>100*D]; shot('u-favs',False); return r
    a=(lists(),favs()); print('до',ver(),a,flush=True); note('в избранном три канала',len(a[1])==3)
    q=subprocess.run(['adb','install','-r','new.apk'],capture_output=True); print(q.stdout[-60:],q.stderr[-200:]); launch(); time.sleep(16); shot('u-first',False); b=(lists(),favs()); print('после',ver(),b,flush=True); note('плейлисты на месте',a[0]==b[0]); note('избранное на месте',a[1]==b[1])
    gest(); g=GestSet(); subprocess.run(['adb','install','-r','new.apk'],capture_output=True); launch(); time.sleep(16); note('жест пережил обновление',g()); c=(lists(),favs()); note('после второго обновления всё на месте',c==b)
    tap('@search_channels',3); chip('Общие'); tap('Матч ТВ 3',10); note('канал играет после обновления',moving())
def GestSet():
    def row(): 
        home(); [key(4) for _ in range(4) if not has('@common_nav_settings')]; tap('@common_nav_settings',3)
        for _ in range(8):
            if has('@mobile_gestures'): break
            swipe(.5,.6,.5,.35,900)
        tap('@mobile_gestures',3)
        for _ in range(8):
            if has('@mobile_swipe_right'): break
            swipe(.5,.6,.5,.35,900)
    row(); tap('@mobile_swipe_right',2); tap('@content_channel_overlay_title',3); key(4)
    def check():
        row(); t=[x[0] for x in nodes() if x[0]]; key(4); return any(t[i]==S['mobile_swipe_right'] and t[i+1]==S['content_channel_overlay_title'] for i in range(len(t)-1))
    return check
def leaves():
    """С главного: один свайп оставляет, два подряд закрывают."""
    home(); w,h=size(); c=f'input swipe 2 {int(h*.45)} {int(w*.45)} {int(h*.45)} 150'; [back() for _ in range(3) if not has('@search_channels')]
    tap('@search_channels',5); sh(c); time.sleep(5); note('один назад на главном: приложение осталось',front())
    sh(c); time.sleep(5); note('ещё один через 5 с: осталось',front())
    sh(c+'; sleep 0.4; '+c); time.sleep(3); note('два подряд на главном: закрылось',not front()); home(); note('открылось снова',has('@common_nav_settings') or has('@profiles_gate_title'),words()[:60])
def pins():
    """Профиль с PIN: каждый шаг назад, и закрывается приложение только с главного."""
    gestural(); A='@common_nav_settings'; G='@profiles_gate_title'
    top=lambda: [swipe(.5,.35,.5,.8,200) for _ in range(5)]
    def gate(): home(); (tap(A,3) if has(A) else None); top(); tap('@more_profile_switch',4)
    gate(); tap('@profiles_add',4); edit(0,'Pin'); keyboard(); shot('p-new',False); scroll_to(S['profiles_create']) if not has('@profiles_create') else None
    e=[x for x in nodes() if x[3].endswith('EditText')]; print('полей',len(e)); edit(1,'1234') if len(e)>1 else None; keyboard(); scroll_to(S['profiles_create']) if not has('@profiles_create') else None; tap('@profiles_create',4); shot('p-lists',False); tap('@setup_skip_for_now',5,must=False); shot('p-in',False)
    gate(); shot('p-gate',False); tap('Pin',3); shot('p-sheet',False); ask=lambda: any(x[3].endswith('EditText') for x in nodes()); note('спросил PIN',ask())
    back(); note('назад из PIN: клавиатура или лист',front(),words()[:60]); 
    if ask(): back()
    left('PIN → профили',G)
    tap('Pin',3); edit(0,'9999'); keyboard(); tap('@common_ok',2); shot('p-wrong',False); note('неверный PIN сказан',has('@profiles_wrong_pin')); back(); (back() if ask() else None); left('неверный PIN → профили',G)
    back(); left('профили → приложение',A)
    gate(); tap('Pin',3); edit(0,'1234'); keyboard(); tap('@common_ok',5); shot('p-entered',False); note('вошёл с PIN',has(A) or has('@setup_add_playlist'))
    sh('am force-stop '+P); launch(); time.sleep(14); shot('p-cold',False)
    if has(G): tap('Pin',3); back(); (back() if ask() else None); left('холодный старт: PIN → профили',G); back(); time.sleep(2); print('холодный старт: с профилей вышли',not front())
    home()
    if has(G): tap(S.get('setup_default_profile','Профиль'),6)
    # только главный закрывает: с каждого раздела «назад» сначала ведёт на каналы
    for k in ('common_nav_movies','common_nav_series','common_nav_settings'):
        if has('@'+k): tap('@'+k,3); back(); left('раздел '+k,A); note('с раздела на каналы',has('@recording_title') or has('@content_category_browser_title'),words()[:60]); time.sleep(4)
    leaves()

def importing(url,wait):
    [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@common_nav_settings',3); [swipe(.5,.35,.5,.8,200) for _ in range(6)]; tap('@settings_playlists',3); tap('@setup_add_playlist',3); tap('@mobile_playlist_link'); edit(0,url); keyboard(); tap('@setup_start_import',5)
    t=until(lambda: has('@settings_playlists') and has('@setup_add_playlist') and not has('@mobile_playlist_link'),wait); print('импорт',url[-12:],t,flush=True); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@search_channels',3)
def gfx():
    o=sh('dumpsys gfxinfo '+P); g=lambda k: (re.search(k+r': (\d+)',o) or [0,'-1'])[1]
    return 'кадров %s, рывков %s, 50/90/95/99: %s/%s/%s/%s мс'%tuple(g(k) for k in ('Total frames rendered','Janky frames','50th percentile','90th percentile','95th percentile','99th percentile'))
def speed():
    """Скорость: 2.9.21 и новая сборка по очереди на одном эмуляторе, одни и те же данные."""
    importing('http://10.0.2.2:8000/big.m3u',240); time.sleep(40); w,h=size(); M=P+'/tv.own.owntv.MainActivity'; mid=w//2
    pull=lambda n: subprocess.run(['adb','pull','/data/local/tmp/'+n,'out/'+n],capture_output=True)
    fl=lambda a,b: sh(f'input swipe {mid} {int(h*a)} {mid} {int(h*b)} 90; sleep 0.45')
    def clean(): sh('dumpsys gfxinfo '+P+' reset')
    for turn_,(tag,apk) in enumerate((('2.9.21','f/r.apk'),('новая','new.apk'),('2.9.21','f/r.apk'),('новая','new.apk'))):
        z=subprocess.run(['adb','install','-r','-d',apk],capture_output=True); q=(z.stdout+z.stderr).decode('utf8','replace').strip()[-90:]; print('УСТАНОВКА',tag,q.replace(chr(10),' '),flush=True)
        if 'Success' not in q: continue
        launch(); time.sleep(12); sh('am force-stop '+P); sh('cmd package compile -m speed-profile -f '+P,240)
        c=[]
        for _ in range(9):
            sh('am force-stop '+P); time.sleep(2.5); m=re.search(r'TotalTime: (\d+)',sh('am start -W -n '+M)); c.append(int(m[1]) if m else -1); time.sleep(3)
        print('ЗАМЕР',tag,'холодный запуск, мс:',sorted(c),'середина',sorted(c)[4],flush=True); time.sleep(5)
        if turn_==0: shot('v-start',False)
        chip('Все каналы'); clean(); [fl(.75,.3) for _ in range(25)]; print('ЗАМЕР',tag,'список 30 тысяч вниз:',gfx(),flush=True)
        clean(); [fl(.35,.8) for _ in range(12)]; print('ЗАМЕР',tag,'список вверх:',gfx(),flush=True)
        if turn_<2: shot('v-list',False)
        tap('@common_nav_movies',4); clean(); [fl(.75,.35) for _ in range(6)]+[fl(.35,.8) for _ in range(6)]; print('ЗАМЕР',tag,'фильмы:',gfx(),flush=True)
        tap('@common_nav_settings',3); clean(); [fl(.75,.35) for _ in range(5)]+[fl(.35,.8) for _ in range(5)]; print('ЗАМЕР',tag,'настройки:',gfx(),flush=True)
        bar=[[x for x in nodes() if x[0]==S[k]][-1][2] for k in ('search_channels','common_nav_movies','common_nav_series','common_nav_settings')]; clean()
        for k in (0,1,2,3,0,1,2,3): b=bar[k]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}; sleep 0.7')
        print('ЗАМЕР',tag,'разделы:',gfx(),flush=True)
        tap('@search_channels',3); chip('Общие'); o=[]
        for i in range(8):
            f=find(('Матч ТВ 3','Россия 1 HD 2')[i%2])
            if not f: print('нет канала',words()); break
            b=f[2]; sh('logcat -c'); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(5 if i else 9)
            l=[x for x in sh('logcat -d -v epoch').splitlines() if 'first frame after' in x or 'START' in x]; m=[re.search(r'first frame after (\d+)ms',x) for x in l]; m=[int(x[1]) for x in m if x]; o.append(m[0] if m else -1)
        print('ЗАМЕР',tag,'первый кадр канала, мс:',o,flush=True); clean()
        [sw(mid-w*.3*d,h*.75,mid+w*.3*d,h*.75,200,wait=1) for d in (-1,1,-1,1,-1,1)]; print('ЗАМЕР',tag,'свайпы под плеером:',gfx(),flush=True)
        print('ЗАМЕР',tag,'память:',re.findall(r'TOTAL(?: PSS:)? +(\d+)',sh('dumpsys meminfo '+P))[:1],flush=True)
        key(4); time.sleep(2); tap('@content_close',3,must=False)
    # куда уходит время в новой сборке
    sh('rm -f /data/local/tmp/*.trace'); sh('am force-stop '+P); time.sleep(2); sh('am start -W --sampling 1000 -P /data/local/tmp/start.trace -n '+M); time.sleep(6); sh('am profile stop '+P); time.sleep(3); pull('start.trace')
    time.sleep(3); chip('Все каналы'); sh('am profile start --sampling 1000 '+P+' /data/local/tmp/list.trace'); [fl(.75,.3) for _ in range(12)]; sh('am profile stop '+P); time.sleep(3); pull('list.trace'); alive('speed')
LANGS=(('de','Deutsch'),('ar','العربية'),('zh-rCN','简体中文'),('fr','Français'),('ru','Русский'))
def langs():
    """Смена языка: строки каждого языка на месте, в том числе после перезапуска."""
    def top(): [swipe(.5,.35,.5,.8,200) for _ in range(7)]
    for c,name in LANGS:
        if not has('@common_nav_settings'): home()
        tap('@common_nav_settings',3); top(); tap('@settings_language',3); hit=None
        for k in range(24):
            hit=[x for x in nodes() if x[0].startswith(name)]
            if hit: break
            swipe(.5,.85,.5,.6,300) if k<9 else swipe(.5,.55,.5,.75,300)
        if not hit: note('язык '+c+' в списке',False,words()); key(4); continue
        b=hit[-1][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,5); d=dict(BASE); d.update(strings('-'+c)); S.clear(); S.update(d)
        if not has('@common_nav_settings'): key(4); time.sleep(2)
        own=lambda: has('@common_nav_settings') and has('@common_nav_movies'); a=own(); tap('@common_nav_settings',3,must=False); shot('l-'+c,False)
        sh('am force-stop '+P); launch(); time.sleep(12); b2=own(); shot('l-'+c+'-2',False); note('язык '+c,a and b2,'' if a and b2 else f'сразу {a}, после перезапуска {b2} '+words())
    alive('langs')
def watch():
    """Канал, программа, архив, фильм, поворот."""
    chip('Общие'); tap('Матч ТВ 3',10); note('канал играет',until(moving,20) is not None); turn(1); note('на боку играет',moving()); shot('w-land',False); turn(0)
    tap('@common_nav_guide_short',4); tap('@content_epg_yesterday',3); x=find('Х/ф «Осенний марафон»',last=True)
    if x: b=x[2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,2); tap('@content_epg_watch_start',10); note('архив играет',until(moving,25) is not None); shot('w-archive',False)
    else: note('архив: передача вчера',False,words())
    key(4); time.sleep(2); tap('@content_close',2,must=False); tap('@common_nav_movies',4); tap('Осенний марафон 1',4); tap('@content_play',10); note('фильм играет',until(moving,25) is not None); shot('w-film',False); turn(1); note('фильм на боку играет',moving()); turn(0); key(4); time.sleep(2); tap('@content_close',2,must=False); key(4); alive('watch')
def nonet():
    """Без сети с холодного запуска: списки на месте, канал честно говорит, сеть вернулась."""
    sh('svc wifi disable'); sh('svc data disable'); time.sleep(3); sh('am force-stop '+P); launch(); time.sleep(14); shot('n-start',False); note('без сети список на месте',has('Матч ТВ 3') or any('Матч ТВ 3' in x[0] for x in nodes()),words())
    tap('Матч ТВ 3',35); shot('n-channel',False); note('без сети сказано почему',has('@player_error_title_internet'),words()); sh('svc data enable'); sh('svc wifi enable'); t=until(moving,90); note('сеть вернулась: играет',t is not None,str(t)); shot('n-back',False); alive('nonet')
def whole(): step(watch); step(langs); step(nonet)
ENG='/data/data/'+P+'/no_backup/engine'
def logs(p): return [l[-200:] for l in subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace').splitlines() if re.search(p,l)]
def github(on):
    """Закрыть или открыть выход к файлу libVLC; проверочный сервер на 10.0.2.2:8000 доступен всегда."""
    for t in ('iptables','ip6tables'): sh(f'{t} -{"D" if on else "I"} OUTPUT -p tcp --dport 443 -j REJECT')
def vlcfile():
    f=sh(f'find {ENG} -name "libvlc*.so" 2>/dev/null').split(); x=sh('ls -l '+' '.join(f)) if f else ''; return x.strip().replace(chr(10),' ; ')
def arrive(limit): return until(lambda: bool(logs('libVLC has come')),limit)
def closed():
    sh('logcat -G 16M'); github(False); print('правила',sh('iptables -L OUTPUT -n | grep 443').strip(),flush=True)
def engine():
    """Чистая установка: канал до прихода libVLC, приход при включённом канале, следующий канал, выбран VLC."""
    chip('Общие'); note('файла libVLC ещё нет',not vlcfile(),vlcfile()); tap('Матч ТВ 3',10); t=until(moving,30)
    note('до прихода файла канал играет',t is not None,str(t)); print('чем играет',logs('system player: opening|first frame after')[-3:],flush=True); shot('x-before',False)
    note('играет системный плеер',bool(logs('system player: opening'))); n0=opened(); e0=len(logs('system player: opening')); github(True); z=time.time(); still=0; bad=0
    while not logs('libVLC has come') and time.time()-z<480:
        if moving(): still+=1
        else: bad+=1; print('картинка стоит на',round(time.time()-z),'с',flush=True)
        time.sleep(4)
    note('файл пришёл',bool(logs('libVLC has come')),f'через {round(time.time()-z)} с, {vlcfile()}')
    for _ in range(5):
        if moving(): still+=1
        else: bad+=1
    note('пока файл шёл и после, канал не прерывался',bad==0 and opened()==n0 and len(logs('system player: opening'))==e0,f'играет {still}, стоит {bad}, открытий {n0} → {opened()}, {e0} → '+str(len(logs('system player: opening')))); shot('x-came',False)
    key(4); time.sleep(3); tap('@content_close',2,must=False); m=len(logs('.')); tap('Россия 1 HD 2',10); t=until(moving,30); note('следующий канал играет',t is not None,str(t)); print('чем играет',logs('system player: opening|first frame after|open timing')[-4:],flush=True); shot('x-next',False)
    key(4); time.sleep(2); tap('@content_close',2,must=False); sh('am force-stop '+P); pick_player('VLC'); sh('logcat -c'); launch(); time.sleep(12); chip('Общие'); tap('Матч ТВ 3',10); t=until(moving,30)
    note('выбран VLC, канал играет',t is not None and not logs('system player: opening'),f'{t} '+str(logs('system player: opening|first frame after|open timing|would not load')[-3:])); shot('x-vlc',False)
    note('libVLC загружена в приложение','libvlc.so' in sh(f'grep -h libvlc.so /proc/$(pidof {P})/maps | tail -1')); alive('engine')
def pick_player(c):
    """В телефонных настройках «Плеера эфира» нет: выбор кладётся туда, где его читает приложение."""
    d='/data/data/'+P+'/shared_prefs'; open('lp.xml','w',newline='\n').write(f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <string name="choice">{c}</string>\n</map>\n')
    subprocess.run(['adb','push','lp.xml','/data/local/tmp/lp.xml'],capture_output=True); sh(f'cp /data/local/tmp/lp.xml {d}/live_player.xml; chown $(stat -c %u:%g {d}) {d}/live_player.xml; chmod 660 {d}/live_player.xml; restorecon {d}/live_player.xml'); print('выбор',sh(f'cat {d}/live_player.xml | grep choice; ls -lZ {d}/live_player.xml').strip(),flush=True)
def fresh():
    """Сразу после установки без сети: приложение живо, говорит почему, с сетью всё доходит само."""
    sh('am force-stop '+P); print('очистка',sh('pm clear '+P).strip(),flush=True); sh('logcat -c'); sh('svc wifi disable'); sh('svc data disable'); time.sleep(4); launch(); time.sleep(18)
    note('без сети открылось после установки',has('@terms_accept'),words()); tap('@terms_accept',5); time.sleep(16); tap('@setup_add_playlist',4); tap('@mobile_playlist_link'); edit(0,'http://10.0.2.2:8000/pl.m3u'); keyboard(); tap('@setup_start_import',10); shot('y-noweb',False)
    print('без сети при добавлении:',words(),flush=True); note('приложение живо без сети',bool(sh('pidof '+P).strip()) and front()); note('без сети файла libVLC нет',not vlcfile(),vlcfile())
    sh('svc data enable'); sh('svc wifi enable'); time.sleep(12); shot('y-web',False)
    for _ in range(3):
        if has('@setup_continue') or has('@common_nav_settings'): break
        tap('@common_retry',10,must=False) or tap('@setup_start_import',10,must=False)
    time.sleep(6); tap('@setup_continue',8,must=False); note('с сетью плейлист добавился',has('@common_nav_settings'),words()); chip('Общие'); tap('Матч ТВ 3',10); t=until(moving,40); note('с сетью канал играет',t is not None,str(t))
    t=arrive(480); note('с сетью файл libVLC пришёл сам',t is not None,f'{t} с, {vlcfile()}'); note('канал всё ещё играет',until(moving,10) is not None); shot('y-end',False); alive('fresh')
def row(k):
    """Что стоит в пункте настроек: надпись сразу после названия."""
    home(); [key(4) for _ in range(4) if not has('@common_nav_settings')]; tap('@common_nav_settings',3); [swipe(.5,.35,.5,.8,200) for _ in range(9)]
    for _ in range(12):
        N=[x[0] for x in nodes() if x[0]]; i=next((i for i,t in enumerate(N) if t==S[k]),None)
        if i is not None and i+1<len(N) and find(S[k])[2][3]<size()[1]*.8: return N[i+1]
        swipe(.5,.6,.5,.4,900); time.sleep(1)
def chosen():
    """В 2.9.21 выбраны плееры; после обновления выбор тот же, канал играет сразу, а с приходом libVLC открывается в VLC."""
    K='settings_movies_series_player'; L='settings_live_tv_player'; old=row(K); tap('@'+K,3); shot('o-list',False)
    o=[x[0] for x in rowsof() if x[0].startswith(S['settings_engine_only'].split(' ')[0])]; print('варианты',o,'было',old,flush=True); tap(o[-1],3); a=(row(K),row(L)); shot('o-before',False); print('до',a,flush=True); note('в 2.9.21 плеер выбран',bool(a[0]) and a[0]!=old,str(a))
    sh('am force-stop '+P); pick_player('VLC'); launch(); time.sleep(12); [key(4) for _ in range(2) if not has('@search_channels')]; tap('@search_channels',3); chip('Общие'); tap('Матч ТВ 3',10); note('2.9.21 с VLC играет',until(moving,30) is not None)
    q=subprocess.run(['adb','install','-r','new.apk'],capture_output=True); print(q.stdout[-60:],flush=True); sh('logcat -G 16M; logcat -c'); print('версия',re.findall(r'versionName=(.+)',sh('dumpsys package '+P))[:1],flush=True)
    launch(); time.sleep(8); tap('@search_channels',3,must=False); chip('Общие'); tap('Матч ТВ 3',10); t=until(moving,30); note('сразу после обновления канал играет',t is not None,str(logs('system player: opening|first frame after|not here|has come')[-4:])); shot('o-after',False)
    t=until(lambda: bool(logs('libVLC has come')),420); note('libVLC пришла',t is not None,str(t)); note('канал всё ещё играет',moving()); key(4); time.sleep(3); tap('@content_close',2,must=False)
    b=(row(K),row(L)); print('после',b,flush=True); note('выбранный плеер на месте',a==b,str(b)); note('выбор VLC на месте','>VLC<' in sh(f'cat /data/data/{P}/shared_prefs/live_player.xml'))
    sh('am force-stop '+P+'; logcat -c'); launch(); time.sleep(12); tap('@search_channels',3,must=False); chip('Общие'); tap('Матч ТВ 3',10); t=until(moving,30); note('канал открылся в VLC',t is not None and not logs('system player: opening') and 'libvlc.so' in sh(f'grep -h libvlc.so /proc/$(pidof {P})/maps | tail -1'),str(logs('system player: opening|first frame after|would not load')[-3:])); shot('o-vlc',False)
def ime(): return 'mInputShown=true' in sh('dumpsys input_method')
def fields(where):
    """Каждое поле: касание по середине и по правому краю открывает клавиатуру, и ещё раз после того, как её убрали."""
    [keyboard() for _ in range(2)]; time.sleep(1); n=len([x for x in nodes() if x[3].endswith('EditText')])
    if not n: note('поле есть: '+where,False,words()); return
    for k in range(n):
        for how,X in (('середина',.5),('правый край',.94),('левый край',.05)):
            e=[x for x in nodes() if x[3].endswith('EditText')]
            if len(e)<=k: swipe(.6,.45,.6,.85,500); e=[x for x in nodes() if x[3].endswith('EditText')]
            if len(e)<=k: print('поле ушло под край при прокрутке',where,k+1,flush=True); break
            b=e[k][2]; at(b[0]+(b[2]-b[0])*X,(b[1]+b[3])/2,1.5); s=ime()
            if not s: time.sleep(1.5); s=ime()
            note(f'{where}, поле {k+1} из {n}, {how}: клавиатура',s,str(b))
            if not s: continue
            if how=='середина': sh('input text 1'); time.sleep(.7); v=[x for x in nodes() if x[3].endswith('EditText')]; note(f'{where}, поле {k+1}: буквы доходят',any(x[0] and x[0]!=y for x,y in zip(v,[q[0] for q in e])),str([x[0] for x in v])[:80]); sh('input keyevent 67')
            shot(f'k-{where[:9]}-{k}',False) if how=='середина' else None
            keyboard(); time.sleep(1); note(f'{where}: «Назад» убрал только клавиатуру',front() and len([x for x in nodes() if x[3].endswith('EditText')])>0,words())
def tosett():
    home(); [key(4) for _ in range(5) if not has('@common_nav_settings')]; tap('@common_nav_settings',3); [swipe(.5,.35,.5,.8,200) for _ in range(7)]
def keys():
    """Все поля ввода телефонного вида."""
    for r in (0,1):
        w=' на боку' if r else ''
        turn(r); tosett(); tap('@common_nav_search',3); fields('поиск'+w); [key(4) for _ in range(2) if not has('@common_nav_settings')]
        for t in ('mobile_playlist_link','setup_xtream','setup_stalker_mac'):
            tosett(); tap('@settings_playlists',3); tap('@setup_add_playlist',3)
            if t not in S: print('нет строки',t); continue
            scroll_to(S[t]); tap('@'+t,3); fields(S[t]+w)
        tosett(); tap('@settings_playlists',3); l=find('M3U / M3U8')
        if l: b=l[2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); shot('k-menu',False); tap('@common_edit',3,must=False); fields('правка плейлиста'+w)
        tosett(); tap('@more_profile_switch',4); tap('@profiles_add',4); fields('новый профиль'+w); keyboard(); back(); back()
    turn(0)
def pix():
    g=grab(); return g
def same(a,b):
    from PIL import ImageChops
    if not a or not b or a.size!=b.size: return False
    d=ImageChops.difference(a,b).convert('L').crop((0,30,a.size[0],a.size[1])); return sum(1 for v in d.getdata() if v>16)<25
def dead():
    """Каждая строка и кнопка отвечает на касание: экран меняется, а «Назад» возвращает."""
    gestural()
    for r in (0,1):
        turn(r); 
        for part_ in ('настройки','каналы','фильмы','сериалы'):
            k={'настройки':'@common_nav_settings','каналы':'@search_channels','фильмы':'@common_nav_movies','сериалы':'@common_nav_series'}[part_]
            def open_(): home(); [key(4) for _ in range(5) if not has('@common_nav_settings')]; tap(k,3)
            open_(); [swipe(.6,.35,.6,.8,200) for _ in range(8)] if part_=='настройки' else None
            done=set(); same_=0; n=0; z=time.time()
            while time.time()-z<(900 if part_=='настройки' else 300) and n<70:
                w,h=size(); top=(60 if part_!='настройки' else 90)*D
                vis=[x for x in rowsof() if x[1][1]>=(24*D) and x[1][3]<=h-4 and x[0] not in done and x[1][3]-x[1][1]>20 and x[1][2]-x[1][0]>20 and x[0] not in (S['common_nav_settings'],S['search_channels'],S['common_nav_movies'],S['common_nav_series'],S['more_profile_switch'])]
                if not vis:
                    if part_!='настройки': break
                    a=grab(); swipe(.6,.62,.6,.38,900); time.sleep(.6); same_=same_+1 if same(a,grab()) else 0
                    if same_: break
                    continue
                l,b=vis[0]; done.add(l); n+=1; a=grab(); at((b[0]+b[2])/2,(b[1]+b[3])/2,1.6); c=grab(); s=same(a,c)
                if s: time.sleep(1.5); s=same(a,grab())
                print('КАСАНИЕ','НЕТ' if s else 'да ',part_,'бок' if r else '',l[:40],b,flush=True)
                if s: notes.append(f'касание без ответа: {part_} {"бок " if r else ""}{l[:40]}'); shot('dead-touch',False); continue
                if has(k) and not any(x[3].endswith('EditText') for x in nodes()) and l in [x[0] for x in rowsof()]: continue
                back(); time.sleep(.5)
                if any(x[3].endswith('EditText') for x in nodes()) or not has(k): back()
                if not (front() and has(k)): notes.append(f'назад не вернул: {part_} {l[:40]} | {words()}'); print('НАЗАД НЕТ',part_,l[:40],words(),flush=True); shot('back-dead',False); open_()
    turn(0)
def tvmode(m):
    d='/data/data/'+P+'/shared_prefs'; open('dm.xml','w',newline='\n').write(f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?>\n<map>\n    <string name="mode">{m}</string>\n</map>\n')
    sh('am force-stop '+P); subprocess.run(['adb','push','dm.xml','/data/local/tmp/dm.xml'],capture_output=True); sh(f'cp /data/local/tmp/dm.xml {d}/device_mode.xml; chown $(stat -c %u:%g {d}) {d}/device_mode.xml; chmod 660 {d}/device_mode.xml; restorecon {d}/device_mode.xml'); turn(1); launch(); time.sleep(14)
def tvtouch():
    """Вид для телевизора на сенсорном экране: поля открываются пальцем, из каждой страницы настроек есть «Назад»."""
    tvmode('TV'); turn(1); time.sleep(3); t=[x for x in rowsof() if x[0]=='Больше не напоминать']
    if t: b=t[0][1]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3)
    shot('tv-home',False); print('ТВ',size(),[(x[0],x[1][:2]) for x in rowsof()][:40],flush=True); desc=[(x[1],x[2]) for x in nodes() if x[1]]; print('подписи',desc[:30],flush=True)
    def press(name,wait=3):
        f=[x for x in rowsof() if x[0]==name] or [(x[0] or x[1],x[2]) for x in nodes() if name in (x[0],x[1])]
        if not f: print('ТВ нет',name,flush=True); return False
        b=f[0][1]; at((b[0]+b[2])/2,(b[1]+b[3])/2,wait); return True
    def field(where):
        E=[x for x in nodes() if x[3].endswith('EditText') and x[2][2]-x[2][0]>60 and x[2][0]>=0]
        for k,y in enumerate(E[:4]):
            for how,X in (('слева',.1),('справа',.8)):
                e=[x for x in nodes() if x[3].endswith('EditText') and x[2][2]-x[2][0]>60]
                if len(e)<=k: break
                b=e[k][2]; at(b[0]+(b[2]-b[0])*X,(b[1]+b[3])/2,2.5); i=ime(); note(f'вид тв, {where}, поле {k+1}, {how}: клавиатура',i,str(b)); shot('tv-ime',False) if k==0 else None
                if i: sh('input text ab'); time.sleep(1); v=[x[0] for x in nodes() if x[3].endswith('EditText')]; note(f'вид тв, {where}, поле {k+1}: буквы доходят',any('ab' in t for t in v),str(v)[:80]); [sh('input keyevent 67') for _ in range(2)]
                keyboard(); time.sleep(1)
        return len(E)
    press(S['common_nav_search']); shot('tv-search',False); print('поиск',words()); note('вид тв: поле поиска есть',field('поиск')>0)
    for gest_ in (False,True):
        if gest_: gestural(); turn(1)
        for _ in range(4):
            if any(x[0]==S['settings_playlists'] or x[0]==S['common_nav_settings'] for x in rowsof()): break
            back()
        home()
        for _ in range(3):
            if any(x[1]=='SkMate IPTV' for x in nodes()): break
            back()
            home()
        w,h=size(); at(w*.0257,h*.745,4); shot('tv-settings',False); top_=[x[0] for x in rowsof()]; print('ТВ настройки',top_,flush=True)
        done=set()
        for n in range(26 if not gest_ else 8):
            vis=[x for x in rowsof() if x[0] not in done and x[1][3]-x[1][1]>30 and x[1][0]>size()[0]*.05]
            if not vis: break
            l,b=vis[0]; done.add(l); was=[x[0] for x in rowsof()]; g=grab(); at((b[0]+b[2])/2,(b[1]+b[3])/2,2.5); now=[x[0] for x in rowsof()]; s_=same(g,grab()); print('ТВ КАСАНИЕ',l[:34],'без ответа' if s_ else ('открыло' if now!=was else 'переключило'),'полей',len([x for x in nodes() if x[3].endswith('EditText')]),flush=True); shot('tv-'+re.sub(r'\W','',l)[:12],False)
            if s_ : notes.append('вид тв, касание без ответа: '+l[:34])
            if now==was: continue
            field(l[:20]); back(); after=[x[0] for x in rowsof()]
            if not front(): note('вид тв, «Назад» из: '+l[:30],False,'закрыло приложение'); launch(); time.sleep(6); press(S['common_nav_settings']); continue
            if not set(was)&set(after): back(); after=[x[0] for x in rowsof()]
            note('вид тв, «Назад» из: '+l[:30],len(set(was)&set(after))>=min(3,len(set(was))),str(after)[:120])
        back(); time.sleep(1); note('вид тв, «Назад» закрыл настройки',front() and not all(t in [x[0] for x in rowsof()] for t in top_[2:5]),words()[:80]); shot('tv-left',False)
def filmsspeed():
    """Прокрутка фильмов: 2.9.21 и 2.9.23 по очереди, большой список с постерами и маленький, как в прошлый раз."""
    importing('http://10.0.2.2:8000/films.m3u',240); time.sleep(20); w,h=size(); mid=w//2; R={}
    fl=lambda a,b: sh(f'input swipe {mid} {int(h*a)} {mid} {int(h*b)} 90; sleep 0.45')
    def hist():
        o=sh('dumpsys gfxinfo '+P); m=re.search(r'HISTOGRAM: (.+)',o); v=[(int(a),int(b)) for a,b in re.findall(r'(\d+)ms=(\d+)',m[1])] if m else []; n=sum(b for a,b in v) or 1
        def p(q):
            c=0
            for a,b in v:
                c+=b
                if c>=n*q: return a
        return n,round(sum(a*b for a,b in v)/n,1),p(.5),p(.9)
    A=('2.9.21','f21.apk'); B=('2.9.23','f23.apk'); C=('новая','new.apk') if os.path.exists('new.apk') else None
    for turn_,(tag,apk) in enumerate((A,B,B,A,A,B,B,A) if not C else (B,C,C,B,B,C,C,B)):
        z=subprocess.run(['adb','install','-r','-d',apk],capture_output=True); q=(z.stdout+z.stderr).decode('utf8','replace').strip()[-90:]
        if 'Success' not in q: print('УСТАНОВКА',tag,q); notes.append('шаг: установка '+tag); continue
        launch(); time.sleep(12); sh('am force-stop '+P); sh('cmd package compile -m speed-profile -f '+P,240); launch(); time.sleep(12); tap('@common_nav_movies',4)
        for k in range(2): [fl(.75,.35) for _ in range(6)]+[fl(.35,.8) for _ in range(6)]   # разогрев: постеры в памяти
        if turn_<2: shot('r-films',False)
        for k in range(4):
            sh('dumpsys gfxinfo '+P+' reset'); [fl(.75,.35) for _ in range(6)]+[fl(.35,.8) for _ in range(6)]; r=hist(); R.setdefault((tag,'фильмы'),[]).append(r); print('ФИЛЬМЫ',tag,turn_,k,'кадров, среднее, p50, p90:',r,flush=True)
        tap('@common_nav_series',4); sh('dumpsys gfxinfo '+P+' reset'); [fl(.75,.35) for _ in range(6)]+[fl(.35,.8) for _ in range(6)]; print('сериалы',tag,hist(),flush=True)
    for k,v in R.items():
        for i,n in ((1,'среднее'),(2,'p50'),(3,'p90')): s=sorted(x[i] for x in v); print('ИТОГ',k,n,'середина',s[len(s)//2],'от',s[0],'до',s[-1],'замеров',len(s),flush=True)
    alive('films')
def epgstore():
    """Список телегидов и убранные из него: то, что хранит приложение."""
    raw=subprocess.run(['adb','shell','cat /data/data/'+P+'/files/datastore/owntv_epg_sources.preferences_pb'],capture_output=True).stdout.decode('utf8','replace')
    i=raw.find('dismissed'); l=re.search(r'\[\{.*?\}\]',raw,re.S); l=l[0].replace('\\/','/') if l else ''
    try: L=[x['url'] for x in json.loads(l)]
    except Exception: L=re.findall(r'https?://[^"]+',l)
    return L,raw.replace('\\/','/')
def listed(u): return any(u in x for x in epgstore()[0])
def guidepage(): tosett(); tap('@mobile_guide',4)
def switch(name,n=0):
    """Нажать на строку с выключателем телегида."""
    x=[y for y in nodes() if y[0]==name]
    if not x: note('строка телегида есть: '+name,False,words()); return
    b=x[min(n,len(x)-1)][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3)
def onair():
    """Программы в списке каналов обоих плейлистов."""
    home(); [key(4) for _ in range(5) if not has('@common_nav_settings')]; tap('@search_channels',3,must=False); chip('Общие'); time.sleep(4); a=[x[0] for x in nodes()]; p=['Новости','Очень длинное название передачи','Матч дня','Осенний марафон']
    one=any(any(q in t for q in p) for t in a); shot('g-one',False); chip('Вторые'); time.sleep(4); two=any('Вторая программа' in x[0] for x in nodes()); shot('g-two',False); print('программы на экране: первый',one,'второй',two,flush=True); return one,two
def guides_():
    """Телегид из плейлиста: выключение и включение, второй плейлист и готовый телегид не затронуты, перезапуск и обновление."""
    N1='Perviy'; N2='Vtoroy'
    tosett(); tap('@settings_playlists',3); b=find('M3U / M3U8')[2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); tap('@common_edit',3); edit(1,N1); keyboard(); shot('g-edit',False); note('в правке плейлиста есть «Телегид из плейлиста»',(scroll_to(S['mobile_guide_playlist']),has('@mobile_guide_playlist'))[1],words()); shot('g-edit-row',False); scroll_to(S['common_save']); tap('@common_save',4)
    tosett(); tap('@settings_playlists',3); tap('@setup_add_playlist',3); tap('@mobile_playlist_link',3); edit(0,'http://10.0.2.2:8000/pl2.m3u'); keyboard(); edit(1,N2); keyboard(); scroll_to(S['setup_start_import']); tap('@setup_start_import',25); tap('@setup_continue',4,must=False); time.sleep(15)
    print('список',epgstore()[0],flush=True); r=onair(); note('до выключения программы у обоих',r==(True,True),str(r))
    guidepage(); shot('g-page'); print('страница',[x[0] for x in seen()],flush=True); note('оба плейлиста на странице',find1(N1) and find1(N2)); scroll_to('TV Team'); switch('TV Team'); time.sleep(3); note('готовый телегид добавлен',listed('tvteam'),str(epgstore()[0])); shot('g-page2',False)
    guidepage(); switch(N1); t=until(lambda: not listed('/epg.xml'),60); note('выключен: телегид первого ушёл из списка',t is not None,str(epgstore()[0])); note('телегид второго и добавленный остались',listed('epg2.xml') and listed('tvteam')); shot('g-off',False)
    r=onair(); note('выключен: у первого программы нет, у второго есть',r==(False,True),str(r))
    sh('am force-stop '+P); launch(); time.sleep(25); note('после перезапуска выбор держится',not listed('/epg.xml') and listed('epg2.xml'),str(epgstore()[0])); r=onair(); note('после перезапуска программы те же',r==(False,True),str(r))
    tosett(); tap('@settings_playlists',3); tap(N1,3); tap('@settings_refresh_now',30); note('после обновления плейлиста выбор держится',not listed('/epg.xml') and listed('epg2.xml'),str(epgstore()[0])); r=onair(); note('после обновления программы те же',r==(False,True),str(r))
    tosett(); tap('@settings_playlists',3); tap(N1,3); tap('@common_edit',3); scroll_to(S['mobile_guide_playlist']); shot('g-edit-off',False); switch(S['mobile_guide_playlist']); t=until(lambda: listed('/epg.xml'),40); note('включён из правки плейлиста',t is not None,str(epgstore()[0])); time.sleep(15); [key(4) for _ in range(3) if not has('@common_nav_settings')]
    r=onair(); note('включён: программы вернулись',r==(True,True),str(r)); guidepage(); switch(N2); until(lambda: not listed('epg2.xml'),60); r=onair(); note('выключен второй: первый не затронут',r==(True,False),str(r)); turn(1); guidepage(); shot('g-land'); turn(0); alive('guides')
def livechoice():
    """Пункт «Плеер эфира»: состояние VLC, выбор держится после перезапуска, канал идёт в выбранном."""
    K='settings_live_player_choice'; print('сначала',row(K),vlcfile(),flush=True); shot('p-first',False); github(True); t=arrive(480); note('VLC скачался',t is not None,str(t)); print('после прихода',row(K),flush=True); shot('p-ready',False)
    tap('@'+K,3); shot('p-sheet',False); print('варианты',[x[0] for x in rowsof()][-6:],flush=True); tap('VLC',3); v=row(K); note('выбран VLC',v is not None and v.startswith('VLC'),str(v)); sh('am force-stop '+P+'; logcat -c'); launch(); time.sleep(12); v=row(K); note('после перезапуска VLC',v is not None and v.startswith('VLC'),str(v))
    home(); tap('@search_channels',3,must=False); chip('Общие'); tap('Матч ТВ 3',10); t=until(moving,30); note('канал играет в VLC',t is not None and not logs('system player: opening'),str(logs('system player: opening|first frame after|would not load')[-3:])); shot('p-play',False); alive('livechoice')
def themes():
    """Каждая тема телефона: каналы, плеер, фильмы, настройки, лист выбора, правка плейлиста; строка темы и акцента названа."""
    for name in ('Midnight','Violet','Forest','Coffee','@settings_theme_light','@settings_theme_oled','@settings_theme_dark'):
        n=S[name[1:]] if name[0]=='@' else name; tosett(); scroll_to(S['settings_theme']); tap('@settings_theme',3)
        for _ in range(3):
            if [1 for x in nodes() if x[0]==n]: break
            swipe(.5,.85,.5,.6,500)
        shot('h-sheet',False) if name in ('Midnight','Forest') else None
        x=[y for y in nodes() if y[0]==n]
        if not x: note('тема есть: '+n,False,words()); key(4); continue
        b=x[-1][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,4); note('тема выбрана: '+n,row('settings_theme')==n); shot('h-set-'+n[:5],False)
        tap('@settings_accent',3); shot('h-accent-'+n[:5],False); key(4); tap('@settings_playlists',3) if has('@settings_playlists') else None; key(4)
        home(); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@search_channels',3); chip('Общие'); shot('h-list-'+n[:5],False); tap('Матч ТВ 3',9); shot('h-play-'+n[:5],False); key(4); time.sleep(2); tap('@content_close',2,must=False)
        tap('@common_nav_movies',3); shot('h-films-'+n[:5],False)
    alive('themes')
def bottoms():
    """Отступ от последнего пункта до края списка, прокрученного до конца, в dp."""
    def gap(name,most=20):
        if not name.endswith('лист'):
            for _ in range(12): swipe(.5,.7,.5,.3,150)
        else:
            for _ in range(6): swipe(.5,.85,.5,.6,150)
        time.sleep(2); root=ET.fromstring(dump()); box=lambda e: list(map(int,re.findall(r'-?\d+',e.get('bounds')))); best=None
        for e in root.iter('node'):
            c=e.get('class') or ''
            if e.get('package')!=P or e.get('scrollable')!='true' or 'Horizontal' in c: continue
            b=box(e); k=[box(x)[3] for x in e.iter('node') if x is not e and (x.get('text') or x.get('clickable')=='true')]
            if k and (best is None or b[3]-b[1]>best[0]): best=(b[3]-b[1],round((b[3]-max(k))/D,1),b)
        shot('b-'+name[:14],False); print('ОТСТУП',name,best,'экран',size(),flush=True)
        if best: note('отступ снизу: '+name,best[1]<=most,f'{best[1]} dp')
    for r in (0,1):
        turn(r); w=' на боку' if r else ''; tosett(); gap('настройки'+w)
        tosett(); scroll_to(S['mobile_gestures']); tap('@mobile_gestures',3); gap('жесты'+w); back()
        guidepage(); gap('телегид'+w); back()
        tosett(); tap('@settings_playlists',3); gap('плейлисты'+w); tap('M3U / M3U8',3); gap('меню плейлиста, лист'+w); tap('@common_edit',3,must=False); gap('правка плейлиста'+w,20)
        tosett(); tap('@settings_theme',3,must=False); gap('выбор темы, лист'+w); key(4)
        home(); [key(4) for _ in range(3) if not has('@common_nav_settings')]; tap('@search_channels',3,must=False); tap('@common_nav_search',3); edit(0,'4'); time.sleep(4); keyboard(); time.sleep(2); gap('поиск'+w); back(); back()
    turn(0); home(); tap('@search_channels',3,must=False); b=find('Россия 1 HD 2')
    if b: y=(b[2][1]+b[2][3])//2; q=(b[2][0]+b[2][2])//2; sh(f'input swipe {q} {y} {q} {y} 900'); time.sleep(2); gap('меню канала, лист'); key(4)
    alive('bottoms')
BANDS=((230,30,30),(30,200,30),(30,30,230),(230,230,30))
def bands():
    """Проверочный кадр из четырёх равных полос: где начинается и кончается каждая, в точках экрана."""
    open('y.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); i=Image.open('y.png').convert('RGB'); w,h=i.size
    def runs(px,n):
        r=[]
        for k in range(n):
            c=px(k); q=min(range(4),key=lambda j:sum((a-b)**2 for a,b in zip(c,BANDS[j]))); q=q if sum((a-b)**2 for a,b in zip(c,BANDS[q]))<12000 else -1
            if not r or r[-1][0]!=q: r.append([q,k,k+1])
            else: r[-1][2]=k+1
        return [x for x in r if x[0]>=0 and x[2]-x[1]>6]
    v=runs(lambda y:i.getpixel((w//2+90,y)),h); y=v[0][1]+4 if v else h//4; c=runs(lambda x:i.getpixel((x,y)),w); return w,h,v,(c[0][1],c[-1][2]) if c else None
Y=[0,0]
ZOOMS=('fit_screen','fill_crop','stretch','original','force_16_9','force_4_3','force_239')
def frame(name,mode,vw=1920,vh=1080,asp=16/9):
    """Кадр стоит по середине, нужного размера, без сжатия."""
    time.sleep(1); w,h,v,c=bands(); Y[0]+=1; a=w/h
    if not v or w<h: Y[1]+=1; note('кадр '+name,False,f'{w}x{h} {v} {c}'); return
    H={'fit_screen':min(h,w/asp),'fill_crop':min(h,w/asp)*1.2,'stretch':h,'original':vh,'force_16_9':min(h,w*9/16),'force_4_3':min(h,w*3/4),'force_239':min(h,w/2.39)}[mode]
    top=v[0][1]; bot=h-v[-1][2]; mid=next((x[2] for x in v if x[0]==1),0); e=max(0,(h-H)/2); q=[x[2]-x[1] for x in v]; ok1=abs(top-bot)<=1 and abs(mid-h/2)<=2 and abs(top-e)<=2
    Y[1]+=not ok1; print('КАДР','да ' if ok1 else 'НЕТ',name,mode,f'экран {w}x{h}, сверху {top}, снизу {bot}, ждали {e:.0f}, середина {mid} из {h/2:.0f}, полосы {q}, по бокам {c[0]} и {w-c[1]}',flush=True)
    if not ok1: notes.append(f'шаг: кадр {name} {mode}: сверху {top}, снизу {bot}'); shot('y-bad',False)
MORE=[None]
def more():
    w,h=size(); at(w//2,h//2,.3)
    if not MORE[0] or MORE[0][0]!=w:
        x=[y for y in nodes() if y[1]==S['common_nav_more'] and y[2][0]>w*.6]
        if not x: at(w//2,h//2,.3); x=[y for y in nodes() if y[1]==S['common_nav_more'] and y[2][0]>w*.6]
        if not x: return False
        b=x[0][2]; MORE[0]=(w,(b[0]+b[2])//2,(b[1]+b[3])//2); time.sleep(5); at(w//2,h//2,.4)
    at(MORE[0][1],MORE[0][2],2); return True
def zoom(m):
    more(); 
    for _ in range(4):
        if has('@player_tool_aspect'): break
        swipe(.5,.8,.5,.5,500)
    tap('@player_tool_aspect',2)
    for _ in range(5):
        x=[y for y in nodes() if y[0]==S['player_zoom_'+m] and y[2][3]<=size()[1]-8]
        if x: break
        swipe(.5,.85,.5,.55,500)
    if not x: note('режим есть: '+m,False,words()); key(4); return False
    b=x[-1][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); w,h=size(); time.sleep(3); return True
def strip():
    """Полоса под видео: все режимы, пути на весь экран, оба плеера, эфир и фильм."""
    if len(sys.argv)>7: gestural()
    print('панель',sh('cmd overlay list | grep "\\[x\\]"')[:300],flush=True); github(True) if 0 else None; arrive(300); print('libVLC',vlcfile()[-60:],flush=True)
    sh('am force-stop '+P); 
    for who in ('SYSTEM','VLC'):
        sh('am force-stop '+P); pick_player(who); turn(0); launch(); time.sleep(12); [key(4) for _ in range(2) if not has('@search_channels')]; tap('@search_channels',3,must=False); chip('Рама')
        for ch,vw,vh,asp in (('Рама 1080',1920,1080,16/9),('Рама 1080i',1920,1080,16/9),('Рама 576',720,576,16/9),('Рама 720',1280,720,16/9)):
            t='эфир '+who+' '+ch; tap(ch,9); print(t,logs('system player: opening|open timing|first frame after|decoder: ')[-2:],flush=True); turn(1); time.sleep(5); shot('y-'+who+ch[5:],False); frame(t+' поворот','fit_screen',vw,vh,asp)
            if ch=='Рама 1080':
                sh('cmd statusbar expand-notifications'); time.sleep(2); sh('cmd statusbar collapse'); time.sleep(5); frame(t+' после шторки','fit_screen')
                key(26); key(26); sh('wm dismiss-keyguard'); time.sleep(5); frame(t+' после блокировки','fit_screen')
            for m in ZOOMS[1:]+ZOOMS[:1] if ch in ('Рама 1080','Рама 576') else ():
                if zoom(m): frame(t,m,vw,vh,asp); shot('y-'+who+ch[5:]+m,False) if ch=='Рама 1080' else None
            turn(0); time.sleep(2)
            if ch=='Рама 1080':
                corner(28,24*D+size()[0]*9/16-26*D,5); 
                if size()[0]>size()[1]: frame(t+' кнопкой','fit_screen'); key(4); time.sleep(3)
                else: print('кнопка не нажалась',flush=True)
                key(4); time.sleep(3); shot('y-mini',False); turn(1); time.sleep(4); print('мини на боку',size(),flush=True); turn(0)
            [key(4) for _ in range(1) if not has('@search_channels')]; tap('@content_close',2,must=False)
    ramafilm()
def ramafilm():
    [key(4) for _ in range(4) if not has('@common_nav_movies')]
    tap('@common_nav_movies',4); chip('Рама'); tap('Рама фильм',4); tap('@content_play',10); turn(1); time.sleep(4); frame('фильм поворот','fit_screen')
    for m in ZOOMS[1:]+ZOOMS[:1]:
        if zoom(m): frame('фильм',m)
    shot('y-film',False); turn(0); print('ИТОГ кадров',Y[0],'не сошлось',Y[1],flush=True); alive('strip')
def fields1080():
    """1080i на системном плеере: картинка не пропадает; затем фильм во всех режимах."""
    if len(sys.argv)>7: gestural()
    sh('am force-stop '+P); pick_player('SYSTEM'); launch(); time.sleep(12); chip('Рама')
    for ch in ('Рама 1080i','Рама 1080')*3:
        tap(ch,9); turn(1); time.sleep(3); q=''
        for _ in range(20): q+='+' if bands()[2] else '-'
        print('ПОДРЯД',ch,q,flush=True); note('картинка не пропадает: '+ch,'-' not in q,q); turn(0); time.sleep(2); [key(4) for _ in range(1) if not has('@search_channels')]; tap('@content_close',2,must=False)
    ramafilm()
def car():
    """Магнитола: батареи нет, экран лёжа, касания есть. Вопрос при первом касании, кнопки для пальца, обратно к пульту."""
    turn(1); w,h=size(); d=D
    def fresh_(mode=None):
        sh('am force-stop '+P); sh('rm -f /data/data/'+P+'/shared_prefs/device_mode.xml'); sh('dumpsys battery set present 0'); turn(1); launch(); time.sleep(16)
        t=[x for x in rowsof() if x[0]=='Больше не напоминать']
        if t and mode: b=t[0][1]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3)
    def txt(): return [x[0] for x in nodes() if x[0]]
    def on(name): return [x[2] for x in nodes() if name in (x[0],x[1])]
    def hit(name,wait=3,k=0):
        b=on(name)
        if not b: note('есть на экране: '+name,False,' | '.join(txt())[:160]); return False
        b=b[k]; at((b[0]+b[2])/2,(b[1]+b[3])/2,wait); return True
    Q='Управляете пальцем?'; R3=('Меню','Назад','Настройки')
    def sett_(): t_=txt(); return 'Мой профиль' in t_ or 'Сменить профиль' in t_ or 'Общие настройки' in t_
    def strip_(): return all(on(x) for x in R3)
    def rail(): return bool(on('SkMate IPTV'))
    fresh_()
    if 'Больше не напоминать' in txt(): key(20,23); time.sleep(3)
    print('экран',size(),'батарея',[l.strip() for l in sh('dumpsys battery').splitlines() if 'present' in l]); shot('c-start',False)
    note('магнитола: вид для пульта',bool(on('Ваши каналы')),' | '.join(txt())[:120]); note('без касания вопроса нет',not on(Q)); note('без касания кнопок нет',not strip_())
    key(20,20,21); time.sleep(1); shot('c-remote',False); note('с пульта вопроса и кнопок нет',not on(Q) and not strip_()); key(4); time.sleep(2)
    at(w*.3,h*.55,3); shot('c-question',False); note('первое касание спрашивает',bool(on(Q)),' | '.join(txt())[:160]); note('касание не открыло канал',bool(on(Q)))
    for x in ('Удобно пальцем','Оставить для пульта'): b=(on(x) or [[0,0,0,0]])[0]; print('кнопка',x,b,flush=True)
    hit('Оставить для пульта',4); note('вопрос закрыт',not on(Q)); shot('c-strip',False); note('после касания есть кнопки',strip_(),' | '.join(txt())[:160])
    for x in R3:
        b=(on(x) or [[0,0,0,0]])[0]; print('подпись',x,b,flush=True)
    note('кнопки не у края',min(((on(x) or [[0]])[0][0] for x in R3))>=6*d)
    hit('Меню'); shot('c-menu',False); note('«Меню» открывает меню',rail()); hit('Меню'); note('«Меню» ещё раз закрывает',not rail()); 
    swipe(.3,.5,.6,.5,300); time.sleep(2); shot('c-groups',False); g=txt(); note('свайп вправо открывает группы','Спорт' in ' '.join(g),' | '.join(g)[:200])
    hit('Назад'); g=txt(); shot('c-groups-back',False); note('«Назад» закрывает группы','Спорт' not in ' '.join(g),' | '.join(g)[:160])
    swipe(.3,.5,.6,.5,300); time.sleep(2); swipe(.6,.5,.3,.5,300); time.sleep(2); note('свайп влево закрывает группы','Спорт' not in ' '.join(txt()))
    swipe(.3,.5,.6,.5,300); time.sleep(2); sp=[x for x in nodes() if 'Спорт' in x[0]]
    if sp: b=sp[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,4); shot('c-sport',False); print('группа',txt()[:20],flush=True)
    hit('Назад'); hit('Настройки',4); shot('c-settings',False); T0=txt(); note('«Настройки» открывает настройки','Мой профиль' in T0,' | '.join(T0)[:200])
    done={'Поиск по всем настройкам'}
    for q in range(30):
        vis=[x for x in rowsof() if x[0] not in done and x[0] not in R3 and x[1][0]>w*.45 and x[1][3]-x[1][1]>8*d]
        if not vis:
            swipe(.85,.8,.85,.45,900); vis=[x for x in rowsof() if x[0] not in done and x[0] not in R3 and x[1][0]>w*.45 and x[1][3]-x[1][1]>8*d]
            if not vis: break
        l,b=vis[0]; done.add(l); was=txt(); at((b[0]+b[2])/2,(b[1]+b[3])/2,2.5); now=txt()
        if not front(): notes.append('ушло из приложения: '+l); launch(); time.sleep(6); hit('Настройки'); continue
        ch=len(set(now)^set(was)); ok=strip_(); print('СТРАНИЦА',l[:30],'изменилось',ch,'кнопки' if ok else 'без кнопок',flush=True)
        if ch<3: continue
        shot('c-p',False) if q<6 else None
        if ok: hit('Назад',2)
        else: key(4); time.sleep(1.5); print('   закрыто системной кнопкой',flush=True)
        back_=txt(); note('назад из: '+l[:28],len(set(back_)&set(was))>=min(4,len(set(was))-1),' | '.join(back_)[:140])
        if 'Мой профиль' not in back_ and not strip_(): key(4); time.sleep(1)
        if not [x for x in back_ if x in T0[4:]]: hit('Настройки',3); (hit('Настройки',3) if not sett_() else None)
    [hit('Настройки',3) for _ in range(2) if sett_()]
    shot('c-closed',False); note('«Настройки» ещё раз закрывает',not sett_() and bool(on('Ваши каналы')),' | '.join(txt())[:160])
    r=[x for x in nodes() if x[0].startswith(('Первый','Россия')) and x[2][0]<w*.5]
    if r:
        b=r[0][2]; X,Y_=(b[0]+b[2])/2,(b[1]+b[3])/2
        for q in range(3):
            pr=subprocess.Popen(['adb','shell',f'input swipe {int(X)} {int(Y_)} {int(X)} {int(Y_)} 2500']); time.sleep(1.6); shot(f'c-hold{q}',False); pr.wait(); time.sleep(2); shot(f'c-long{q}',False); t_=' '.join(txt()); print('долгое, попытка',q+1,'Добавить в избранное' in t_,flush=True)
            if 'Добавить в избранное' in t_: break
        shot('c-long',False); m=txt(); note('долгое касание открывает меню канала',len(m)>3 and not strip_() or 'Добавить в избранное' in ' '.join(m) or 'збранн' in ' '.join(m),' | '.join(m)[:200]); key(4); time.sleep(2)
        def pill(k,wait=4): at(w*.5,h*.45,1); at(w/2+(k-1)*76*d,84*d,wait)
        def wide(): return moving(1) and not [x for x in txt() if x=='Ваши каналы']
        at(X,Y_,8); at(X,Y_,8) if on('Ваши каналы') else None
        at(w*.5,h*.45,1); shot('c-full',False); note('канал во весь экран',not on('Ваши каналы')); at(w*.5,h*.45,6); shot('c-full-later',False)
        pill(1); shot('c-list',False); note('«Назад» поверх канала возвращает к списку',bool(on('Ваши каналы')),' | '.join(txt())[:100])
        at(X,Y_,8); at(X,Y_,8) if on('Ваши каналы') else None
        pill(2); shot('c-full-settings',False); note('«Настройки» поверх канала открывает настройки',sett_(),' | '.join(txt())[:100]); hit('Настройки',5); shot('c-full-settings-out',False); note('настройки закрылись, канал не потерян',not sett_(),' | '.join(txt())[:100]); note('канал идёт после настроек',moving(1))
        pill(0); shot('c-full-menu',False); print('меню поверх канала',txt()[:14],flush=True); pill(1); print('после',txt()[:12],flush=True)
        for _ in range(3):
            if on('Ваши каналы'): break
            pill(1)
        note('из канала вышли к списку',bool(on('Ваши каналы')),' | '.join(txt())[:100])
    home(); [hit('Назад') for _ in range(2) if not on('Ваши каналы')]
    for _ in range(3): swipe(.3,.8,.3,.35,500)
    a_=[x for x in txt() if re.match(r'.*\d+$',x)][:12]; time.sleep(4); b_=[x for x in txt() if re.match(r'.*\d+$',x)][:12]; shot('c-scrolled',False); note('прокрутка пальцем не возвращается','1' not in b_ and a_==b_,str(a_)[:120]+str(b_)[:80])
    e=[x for x in nodes() if x[3].endswith('EditText')]
    if e: b=e[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,3); note('поле поиска открывает клавиатуру',ime()); shot('c-ime',False); keyboard()
    key(20); time.sleep(1); shot('c-remote-again',False); note('после пульта кнопок нет',not strip_()); alive('car')
    fresh_(1); sh('logcat -c'); note('после перезапуска вопрос снова (выбор стёрт)',bool(on(Q)) or not strip_())
    if not on(Q): at(w*.3,h*.55,3)
    hit('Удобно пальцем',6); shot('c-touch',False); note('выбран вид для пальца',has('@search_channels'),' | '.join(txt())[:160]); alive('touch view')
    tap('@content_close',2,must=False); r=[x for x in nodes() if x[0].startswith(('Первый','Россия'))]
    if r: b=r[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,9); shot('c-touch-play',False); print('плеер',size(),txt()[:14],flush=True)
    corner(28,h-26*D if h/D<480 else h*.6,4); shot('c-touch-full',False); key(4); time.sleep(3); shot('c-touch-back',False); note('остались в приложении',front())
    [key(4) for _ in range(2) if not has('@common_nav_settings')]; tap('@common_nav_settings',4); shot('c-touch-settings',False); swipe(.5,.8,.5,.3); shot('c-touch-settings2',False)
    sh('am force-stop '+P); launch(); time.sleep(12); shot('c-touch-again',False); note('выбор запомнен',has('@common_nav_settings')); alive('car2')
def blocks(im=None):
    """Проверочный кадр в любом окне: у каждой области столбцы и четыре цвета сверху вниз, в точках."""
    import numpy as np
    if im is None:
        open('v.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); im=Image.open('v.png').convert('RGB')
    a=np.asarray(im).astype(int); m=np.stack([((a-np.array(c))**2).sum(2)<9000 for c in BANDS]); r=[]
    hot=m[3].copy(); H,W=hot.shape
    for _ in range(12):
        ys,xs=np.where(hot[::3,::3])
        if not len(ys): break
        y,x=int(ys[0])*3,int(xs[0])*3; x0=x1=x; yb=y
        while x0>0 and m[3][y,x0-1]: x0-=1
        while x1<W and m[3][y,x1]: x1+=1
        c=(x0+x1)//2; y0=y
        while y0>0 and m[3][y0-1,c]: y0-=1
        while yb<H and m[3][yb,c]: yb+=1
        hot[max(0,y0-2):yb+3,max(0,x0-2):x1+3]=False
        if x1-x0<100 or yb-y0<12: continue
        at_=x0+(x1-x0)*3//4; y0=yb-1
        while y0>0 and m[3][y0-1,at_]: y0-=1
        hs=[yb-y0]; y=y0
        for k in (2,1,0):
            n0=y
            while y>0 and not m[k][y-1,at_] and n0-y<4: y-=1
            t=y
            while t>0 and m[k][t-1,at_]: t-=1
            hs.insert(0,n0-t); y=t
        if min(hs)>8: r.append((x0,x1,y,yb,hs))
    return sorted(r)
def tvframe():
    """Кадр VLC в виде для телевизора: рядом с системным плеером на том же канале, во всех местах и форматах."""
    arrive(300); print('libVLC',vlcfile()[-60:],flush=True); G={}
    def words_(): return [x[0] for x in nodes() if x[0]]
    def click(name,wait=3):
        b=[x[2] for x in nodes() if x[0]==name or x[1]==name]
        if not b: print('НЕТ НА ЭКРАНЕ',name,words_()[:14],flush=True); return False
        b=b[-1]; at((b[0]+b[2])/2,(b[1]+b[3])/2,wait); return True
    def quiet(): sh('input keyevent 142'); time.sleep(6)
    def rec(who,where):
        time.sleep(1); b=blocks(); G[(who,where)]=b; print('МЕСТО',who,'|',where,'|',b,flush=True); open('out/v-'+re.sub(r'[^0-9A-Za-zА-Яа-я]+','_',who+'-'+where)+'.png','wb').write(open('v.png','rb').read())
        return b
    def full():
        b=blocks(); return bool(b) and max(x[1]-x[0] for x in b)>size()[0]*.7
    def group():
        for _ in range(3):
            if any(x.startswith('Рама 1080') for x in words_()): return True
            key(22); time.sleep(1); key(21); time.sleep(2); shot('v-groups',False)
            for _ in range(14):
                if any(x=='Рама' for x in words_()): break
                key(20)
            click('Рама',5)
        return any(x.startswith('Рама 1080') for x in words_())
    def row_(ch): return next((x[2] for x in nodes() if x[0]==ch and x[2][0]<size()[0]*.55),None)
    def zoomtv(m):
        key(23); time.sleep(1.5)
        for _ in range(3):
            if click(S['player_tool_aspect'],2): break
            key(20); time.sleep(1.5)
        else: return False
        ok_=click(S['player_zoom_'+m],2)
        if not ok_:
            swipe(.5,.7,.5,.45,500); ok_=click(S['player_zoom_'+m],2)
        for _ in range(2):
            if S['player_tool_aspect'] in words_(): key(4)
        quiet(); return ok_
    for who in ('SYSTEM','VLC'):
        sh('am force-stop '+P); pick_player(who); tvmode('TV'); sh('logcat -c')
        if 'Больше не напоминать' in words_(): click('Больше не напоминать')
        shot('v-home',False); g=group(); note('группа с проверочными каналами '+who,g,' | '.join(words_()[:20]))
        if not g: continue
        for ch in (() if part=='M' else ('Рама 1080','Рама 1080i','Рама 576','Рама 720')):
            b=row_(ch)
            if not b: note('строка '+ch,False,' | '.join(words_()[:16])); continue
            X,Y_=(b[0]+b[2])/2,(b[1]+b[3])/2; at(X,Y_,10)
            if not full(): rec(who,ch+' превью'); at(X,Y_,9)
            note(who+' '+ch+': во весь экран',full()); quiet(); rec(who,ch+' весь экран'); print('декодер',logs('decoder: |system player: opening')[-2:],flush=True)
            if ch in ('Рама 1080','Рама 576'):
                for m in ZOOMS[1:]+ZOOMS[:1]:
                    if zoomtv(m): rec(who,ch+' '+m)
                    else: note(who+' '+ch+' формат '+m,False,' | '.join(words_()[:12]))
            if ch=='Рама 720':
                key(23); time.sleep(1.5); z=click(S['player_tool_mini'],5) or (key(20) or click(S['player_tool_mini'],5))
                if z: quiet(); rec(who,'мини-окно')
                shot('v-mini-'+who,False); launch(); time.sleep(2)
                if z:
                    key(85); key(126); time.sleep(1)
            for _ in range(3):
                if row_('Рама 1080'): break
                key(4); time.sleep(3)
            quiet(); rec(who,ch+' назад в списке')
        # один канал: с одного плеера на другой и обратно
        b=row_('Рама 576') if part!='M' else None
        if b:
            X,Y_=(b[0]+b[2])/2,(b[1]+b[3])/2; at(X,Y_,8)
            if full(): key(4); time.sleep(4)
            for want,label in ((('VLC','VLC') if who=='SYSTEM' else ('SYSTEM',S['settings_live_player_system'])),((('SYSTEM',S['settings_live_player_system'])) if who=='SYSTEM' else ('VLC','VLC'))):
                sh('logcat -c'); sh(f'input swipe {int(X)} {int(Y_)} {int(X)} {int(Y_)} 1000'); time.sleep(3)
                for _ in range(4):
                    if S['settings_live_player_choice'] in words_(): break
                    swipe(.5,.7,.5,.45,600)
                shot('v-menu',False) if want=='VLC' else None
                click(S['settings_live_player_choice'],3); hit_=[x for x in words_() if x.startswith(label)]; click(hit_[-1] if hit_ else label,10); quiet()
                rec(want,'смена на канале в списке'); at(X,Y_,8); quiet(); rec(want,'смена на канале весь экран'); print('смена',want,logs('system player: opening|decoder: ')[-2:],flush=True)
                for _ in range(3):
                    if row_('Рама 576'): break
                    key(4); time.sleep(3)
    # мультиэкран
        if who=='SYSTEM':
            hop=[x for x in nodes() if x[1]==S['common_nav_settings'] or x[0]==S['common_nav_settings']]
            for _ in range(2):
                if 'Мой профиль' in words_(): break
                at(size()[0]*.75,size()[1]*.9,2); click(S['common_nav_settings'],4)
            for _ in range(4):
                if any(x.startswith('Мультиэкран') for x in words_()): break
                swipe(.85,.8,.85,.4,600)
            m_=[x for x in words_() if x.startswith('Мультиэкран')]; click(m_[0],3) if m_ else None; print('мультиэкран, страница',words_()[-14:],flush=True); shot('v-multi-set',False)
            m_=[x for x in words_() if x.startswith('Мультиэкран')]; click('Мультиэкран' if 'Мультиэкран' in m_ else m_[-1],3) if m_ else None; shot('v-multi-set2',False)
            for _ in range(4):
                t_=words_(); print('закрываю',[x for x in t_ if not x.startswith('Рама')][-9:],flush=True)
                if not {'Мой профиль','Сменить профиль','Общие настройки','Мультиэкран','Записи','Мультиэкран и запись'}&set(t_) and row_('Рама 1080'): break
                key(4); time.sleep(2)
            print('после включения',words_()[:12],flush=True)
        b=row_('Рама 1080')
        if b:
            X,Y_=(b[0]+b[2])/2,(b[1]+b[3])/2; at(X,Y_,8)
            if not full(): at(X,Y_,8)
            note(who+': канал для мультиэкрана открыт',full()); shot('v-before-multi',False)
            def openmv():
                for _ in range(4):
                    key(23); time.sleep(1)
                    if click(S['multiview_button'],6): return True
                    key(20); time.sleep(.5)
                    if click(S['multiview_button'],6): return True
                    time.sleep(6)
                return False
            if openmv():
                rec(who,'мультиэкран один'); click(S['multiview_add_channel'],4); shot('v-multi-add',False); byf='Категории' in words_(); note(who+': окно мультиэкрана выбирается пальцем',byf,' | '.join(words_()[:12]))
                if not byf: key(22,23); time.sleep(4); shot('v-multi-add2',False)
                for _ in range(16):
                    if 'Рама' in words_() or 'Рама 720' in words_(): break
                    key(20)
                if 'Рама 720' not in words_(): click('Рама',5); shot('v-multi-group',False)
                click('Рама 720',12)
                quiet(); rec(who,'мультиэкран два'); shot('v-multi',False)
                W_,H_=size(); sh(f'input swipe {W_//4} {H_//2} {W_//4} {H_//2} 1200'); time.sleep(2); shot('v-multi-menu',False); note(who+': долгое касание открывает меню окна',S['multiview_change_channel'] in words_() if 'multiview_change_channel' in S else len(words_())>4,' | '.join(words_()[:12])); key(4); time.sleep(2)
                for _ in range(3): key(4); time.sleep(2)
            else: note(who+': мультиэкран есть',False,' | '.join(words_()[:16]))
        alive('tv '+who)
    bad=0
    for (who,where),b in G.items():
        if who!='VLC': continue
        a=G.get(('SYSTEM',where)); 
        if not a or not b or len(a)!=len(b): print('СВЕРКА нет пары',where,a,b,flush=True); continue
        d=max(max(abs(p-q) for p,q in zip(x[:4]+tuple(x[4]),y[:4]+tuple(y[4]))) for x,y in zip(a,b)); bad+=d>2; print('СВЕРКА','да ' if d<=2 else 'НЕТ',where,'разница',d,flush=True)
        if d>2: notes.append(f'шаг: {where}: VLC и системный расходятся на {d}')
    print('ИТОГ сверено, разошлось',bad,flush=True)
def groupsoff():
    """Группы: долгое нажатие, страница с переключателями, поиск, перезапуск и обновление плейлиста."""
    def hold(name):
        b=[x[2] for x in nodes() if x[0]==name]
        if not b: note('есть группа '+name,False,words()); return
        b=b[0]; X=(b[0]+b[2])//2; Y=(b[1]+b[3])//2; sh(f'input swipe {X} {Y} {X} {Y} 900'); time.sleep(3)
    HIDE=S['mobile_group_hide']; PAGE=S['content_live_groups']
    hold('Спорт'); shot('q-menu'); note('долгое нажатие: есть «Скрыть группу»',find1(HIDE),words()); tap('@mobile_group_hide',4); shot('q-hidden'); note('группа ушла из полосы',not find1('Спорт'),words())
    hold(S['content_category_all_channels']); note('служебная группа не скрывается',not find1(HIDE) and find1(PAGE),words()); shot('q-service'); key(4); time.sleep(2)
    chip('Общие'); hold('Общие'); tap('@mobile_group_hide',5); shot('q-open-hidden'); note('скрыта открытая группа: показаны все каналы',not find1('Общие') and any('Каналы' in x[0] or 'каналы' in x[0] for x in nodes()),words())
    tap('@content_category_browser_title',3); shot('q-sheet'); hold('Познавательные и детские каналы'); shot('q-sheet-menu'); key(4); time.sleep(2)
    tap('@content_live_groups',4); shot('q-page'); note('на странице есть скрытые',find1('Спорт') and find1('Общие'),words()); tap('Спорт',3); shot('q-page-on')
    sh('am force-stop '+P); launch(); time.sleep(14); shot('q-restart'); note('после перезапуска: одна возвращена, другая скрыта',find1('Спорт') and not find1('Общие'),words())
    tap('@common_nav_settings',4); tap('@settings_playlists',4); shot('q-lists'); b=[x[2] for x in nodes() if 'M3U' in x[0]]; at((b[0][0]+b[0][2])/2,(b[0][1]+b[0][3])/2,3) if b else note('есть плейлист',False,words())
    shot('q-playlist-menu'); tap('@settings_refresh_now',25); b=[x[2] for x in nodes() if 'M3U' in x[0]]; at((b[0][0]+b[0][2])/2,(b[0][1]+b[0][3])/2,3) if b else None
    tap('@content_live_groups',4); shot('q-from-playlist'); tap('@common_nav_movies',4); shot('q-page-films'); tap('@search_channels',4); key(4); time.sleep(2); key(4); time.sleep(2); tap('@search_channels',4); note('после обновления плейлиста скрытое на месте',not find1('Общие') and find1('Спорт'),words()); shot('q-refreshed')
    tap('@common_nav_movies',4); shot('q-films'); f=next((x[0] for x in nodes() if x[0].startswith('Фильмы ')),None); 
    if f: hold(f); note('фильмы: есть «Скрыть группу»',find1(HIDE),words()); tap('@mobile_group_hide',4); note('фильмы: группа ушла',not find1(f),words()); shot('q-films-hidden')
    tap('@common_nav_settings',4); tap('@settings_playlists',4); tap('@setup_add_playlist',3); tap('@mobile_playlist_link',3); edit(0,'http://10.0.2.2:8000/many.m3u'); keyboard(); tap('@setup_start_import',14); tap('@setup_continue',5,must=False)
    for _ in range(4):
        if has('@search_channels'): break
        key(4); time.sleep(2)
    tap('@search_channels',4); tap('@content_category_browser_title',4); shot('q-many-sheet'); tap('@content_live_groups',4); shot('q-many'); nudge('q-many')
    [swipe(.5,.4,.5,.9,200) for _ in range(4)]; e=[x for x in nodes() if x[3].endswith('EditText')]
    if e: edit(0,'299'); shot('q-find',False); keyboard(); time.sleep(2); shot('q-find2'); tap('@mobile_groups_hide_all',3); shot('q-find-off')
    turn(1); shot('q-many-land'); turn(0); alive('groupsoff')
def tablets():
    """Окошко рядом со списком: касания, поворот, размер окна, разделы. Поток не открывается заново."""
    A,B,C_='Матч ТВ 3','Россия 1 HD 2','ТНТ4 HD 4'
    def low(name):
        """Строка списка: перед названием стоит номер канала, у заголовка окошка номера нет."""
        a=[x[2] for x in nodes() if re.fullmatch(r'\d+\s+'+re.escape(name),x[0].strip())]
        return min(a,key=lambda b:(b[0],b[1])) if a else None
    def hit(name,wait=3):
        b=low(name)
        if not b: note('есть строка '+name,False,words()); return
        at((b[0]+b[2])/2,(b[1]+b[3])/2,wait)
    def same(what,n0): note(what+': играет',until(moving,20) is not None); note(what+': поток не открыт заново',n0>0 and opened()==n0,f'{n0} → {opened()}')
    def listed(): return bool(low(B) or low(C_))
    def expand(): 
        b=next((x[2] for x in nodes() if x[1]==S['multiview_tile_fullscreen'] and x[2][2]-x[2][0]<90*D),None); return b
    for r,nm in ((1,'land'),(0,'port')): turn(r); shot('t-empty-'+nm)
    for r,nm in ((1,'land'),(0,'port')):
        turn(r); hit(A,10); note(nm+': касание включает канал, список на месте',listed(),words()); note(nm+': играет',until(moving,25) is not None); shot('t-play-'+nm); print('ПАМЯТЬ',nm,sh('dumpsys meminfo '+P+' | grep -E "TOTAL|Graphics|Native Heap"').split('\n')[:4],flush=True); sh('dumpsys gfxinfo '+P+' reset'); [swipe(.2,.8,.2,.62,200) for _ in range(6)]; print('КАДРЫ',nm,re.findall(r'(?:Total frames rendered|Janky frames|50th percentile|90th percentile|99th percentile): .*',sh('dumpsys gfxinfo '+P)),flush=True); [swipe(.2,.62,.2,.84,150) for _ in range(16)]; time.sleep(3); n0=opened()
        hit(A,5); note(nm+': второе касание открывает весь экран',not listed(),words()); shot('t-full-'+nm,False); same(nm+' весь экран',n0)
        key(4); time.sleep(3); note(nm+': назад к списку',listed() and low(A) is not None,words()); same(nm+' назад',n0); shot('t-back-'+nm)
        b=expand(); note(nm+': есть кнопка на весь экран',b is not None)
        if b: X=(b[0]+b[2])//2; Y=b[1]-60*D; was=listed(); at(X,Y,5); note(nm+': касание окошка открывает весь экран',was and not listed(),words()); key(4); time.sleep(3); same(nm+' окошко',n0)
        hit(B,8); note(nm+': другой канал, список на месте',listed()); 
    n0=opened()
    for r in (1,0,1,0): turn(r)
    same('поворот четыре раза',n0)
    turn(1); swipe(.2,.8,.2,.35,900); time.sleep(2); a=rows(); turn(0); b=rows(); turn(1); c=rows(); note('поворот не сбивает список',a.split(' .. ')[0]==c.split(' .. ')[0],f'{a} / {b} / {c}')
    [swipe(.2,.62,.2,.84,150) for _ in range(12)]; turn(0); [swipe(.2,.62,.2,.84,150) for _ in range(16)]; n0=opened(); w,h=map(int,SIZE[0].split('x'))
    for q in ((640,800),(480,900),(400,800),(700,680),(840,670),(w,h)):
        sh(f'wm size {q[0]}x{q[1]}'); time.sleep(6); same(f'окно {q[0]}x{q[1]}',n0); shot(f't-win-{q[0]}x{q[1]}')
    sh('wm size {0}'.format(SIZE[0])); time.sleep(4)
    if not listed(): key(4); time.sleep(3)
    for r,nm in ((1,'land'),(0,'port')):
        turn(r); hit(A,10) if expand() is None else None; n0=opened(); tap('@common_nav_movies',4); shot('t-films-'+nm); note(nm+' фильмы, канал в полоске: поток не открыт заново',n0>0 and opened()==n0); tap('@search_channels',4); note(nm+': канал снова рядом со списком',expand() is not None,words()); same(nm+' обратно',n0)
        tap('@common_nav_search',4); edit(0,'HD'); time.sleep(3); shot('t-search-keys-'+nm); keyboard(); time.sleep(2); shot('t-search-'+nm); key(4); time.sleep(2)
        if not has('@common_nav_settings'): key(4); time.sleep(2)
        b=low(A)
        if b: sh(f'input swipe {b[0]+20} {(b[1]+b[3])//2} {b[0]+20} {(b[1]+b[3])//2} 900'); time.sleep(3); shot('t-menu-'+nm); key(4); time.sleep(2)
        tap('@common_nav_settings',4); shot('t-set-'+nm); swipe(.5,.7,.5,.25,400); shot('t-set2-'+nm); [swipe(.5,.35,.5,.75,200) for _ in range(5)]; time.sleep(1)
        tap('@settings_theme',3); shot('t-theme-'+nm); key(4); time.sleep(2)
        tap('@settings_playlists',4); shot('t-lists-'+nm); tap('@setup_add_playlist',4); shot('t-ways-'+nm); tap('@setup_xtream',4); shot('t-form-'+nm); keyboard()
        for _ in range(5):
            if has('@common_nav_settings') and not has('@setup_xtream'): break
            key(4); time.sleep(2)
        tap('@common_nav_movies',4); tap('Осенний марафон 1',5); shot('t-movie-'+nm); tap('@content_play' if has('@content_play') else '@common_start_over',10); shot('t-film-'+nm,False); key(4); time.sleep(3); shot('t-film-mini-'+nm); tap('@content_close',2,must=False); key(4); time.sleep(2); tap('@search_channels',4)
    turn(1); hit(A,8); tap('@common_nav_settings',4)
    for _ in range(6):
        if find1(S['mobile_dock']): break
        swipe(.5,.7,.5,.4,500)
    tap('@mobile_dock',3); shot('t-switch'); tap('@search_channels',4); shot('t-off'); hit(B,8); shot('t-off-play'); key(4); alive('tablets')
def vitrina():
    def png(name): open(f'out/{name}.png','wb').write(subprocess.run(['adb','exec-out','screencap','-p'],capture_output=True).stdout); print('снимок',name,flush=True)
    def noon(): sh('date '+time.strftime('%m%d',time.gmtime())+'1200'+time.strftime('%y',time.gmtime())+'.05')
    def demo(c): sh('am broadcast -a com.android.systemui.demo -e command '+c)
    def bar(): demo('enter'); demo('clock -e hhmm 1200'); demo('battery -e level 100 -e plugged false'); demo('network -e wifi show -e level 4 -e fully true'); demo('network -e mobile hide'); demo('notifications -e visible false'); demo('status -e bluetooth hide -e alarm hide -e location hide -e zen hide -e volume hide -e speakerphone hide -e mute hide -e cast hide -e hotspot hide')
    def words__(): return [x[0] or x[1] for x in nodes() if x[0] or x[1]]
    def away():
        for w_ in ('Больше не напоминать','Не сейчас','Позже','Понятно'):
            if find1(w_): tap(w_,2,must=False)
    w,h=size(); away(); print('начало',words__()[:40],flush=True); sh('pm disable-user --user 0 com.google.android.apps.nexuslauncher') if LAND else None; time.sleep(12) if LAND else None; launch() if LAND else None; time.sleep(4); bar(); time.sleep(6); png('spisok'); (rewind(),time.sleep(2),png('spisok-2')) if not LAND else None; shot('w-list',False)
    if LAND:
        name={'carbig':'planshet','car720':'magnitola'}[kind]
        tap('Кинозал',14); noon(); bar(); time.sleep(3); png(name); shot('w-land',False); print(words__()[:40],flush=True); demo('exit'); time.sleep(2); bar(); time.sleep(4); png(name+'-2')
        noon(); at(w*.7,h*.3,.7); png(name+'-3'); time.sleep(6); png(name+'-4'); return
    tap('Кинозал',14); away(); png('kanal'); shot('w-chan',False); print(words__()[:40],flush=True)
    noon(); corner(28,24*D+w*9/16-26*D,6); W,H=size(); sh(f'input tap {W//2} {H//2}'); time.sleep(.8); png('pleer'); time.sleep(6); sh(f'input tap {W//2} {H//2}'); time.sleep(1.2); png('pleer-2'); shot('w-full',False); time.sleep(5); key(4); time.sleep(4)
    print('после экрана',size(),words__()[:20],flush=True)
    tap('@common_nav_guide_short',4,must=False); png('programma'); shot('w-guide',False); print(words__()[:40],flush=True)
    key(4); time.sleep(2); home(); time.sleep(2)
    tap('@common_nav_search',3,must=False); png('poisk-pusto'); edit(0,'HD'); time.sleep(3); png('poisk-klav'); keyboard(); time.sleep(2); png('poisk'); shot('w-search',False); print(words__()[:40],flush=True)
    key(4); time.sleep(1); home(); time.sleep(2); tap('@common_nav_settings',4,must=False); png('nastroiki'); shot('w-set',False)
def named():
    """#5676: название плейлиста из файла и из буфера, подпись плейлиста у канала."""
    NAME=S['setup_source_name_optional']; many=S['setup_name_default_playlist']
    def add(): tap('@common_nav_settings',3); tap('@settings_playlists',4); shot('r-lists'); tap('@setup_add_playlist',3)
    def home_():
        for _ in range(5):
            if has('@search_channels') and not has('@setup_xtream') and not has('@setup_start_import'): break
            key(4); time.sleep(2)
        tap('@search_channels',5)
    subprocess.run(['adb','push','w/pl2.m3u','/sdcard/Download/Dacha.m3u']); sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Dacha.m3u')
    shot('r-one'); note('один плейлист: подписи нет',not find1(many),words())
    add(); tap('@setup_local_file',5); shot('r-picker',False)
    if not find('Dacha'): sh('input tap 60 120'); time.sleep(2); tap('Downloads',3,must=False) or tap('Загрузки',3,must=False); shot('r-picker2',False)
    f=[x for x in nodes() if x[0].startswith('Dacha')]; note('файл виден',bool(f),words())
    if f: b=f[0][2]; at((b[0]+b[2])/2,(b[1]+b[3])/2,6)
    e=[x for x in nodes() if x[3].endswith('EditText')]; note('файл: спрошено название, одно поле с именем файла',find1(NAME) and len(e)==1 and e[0][0]=='Dacha',str([x[0] for x in e])); shot('r-file')
    turn(1); shot('r-file-land'); turn(0); tap('@setup_start_import',14); home_(); shot('r-two')
    note('у каналов подпись плейлиста',find1(many),words()); chip('Вторые'); time.sleep(4); shot('r-second'); note('второй плейлист подписан',find1('Dacha'),words())
    turn(1); shot('r-second-land'); turn(0)
    tap('Второй 1',9); shot('r-play'); key(4); time.sleep(3); tap('@content_close',2,must=False)
    tap('@common_nav_search',3); edit(0,'HD'); time.sleep(3); keyboard(); time.sleep(2); shot('r-search'); note('поиск: подпись плейлиста',find1(many),words()); home_()
    add(); tap('@mobile_playlist_link',3); edit(0,'http://10.0.2.2:8000/many.m3u'); sh('input keycombination 113 29'); time.sleep(1); sh('input keyevent 278'); time.sleep(1); keyboard(); key(4); time.sleep(3)
    tap('@setup_from_clipboard',4); shot('r-clip'); e=[x for x in nodes() if x[3].endswith('EditText')]; note('буфер: ссылка и название спрошены',find1(NAME) and any('many.m3u' in x[0] for x in e),str([x[0] for x in e])); alive('named')
X={'r':named,'Q':groupsoff,'N':tablets,'M':tvframe,'W':vitrina,'V':tvframe,'C':car,'F':fields1080,'Y':strip,'B':bottoms,'H':themes,'G':guides_,'P':livechoice,'K':keys,'D':dead,'T':tvtouch,'R':filmsspeed,'o':chosen,'w':nonet,'v':speed,'z':whole,'f':files,'e':events,'u':update,'j':pins}
for f in ((closed,first,engine,fresh) if part=='l' else (closed,first,livechoice) if part=='P' else (first,X[part]) if part in X else (first,pageswipes) if part=='q' else (first,cards) if part=='n' else (first,backs2) if part=='m' else (first,backs) if part=='k' else (first,gest) if part=='g' else (first,swipes) if part=='s' else (first,scrolls) if part=='d' else (first,errors) if part=='c' else (first,channels,player,guide) if A else (first,films,settings,file,pip,big)): step(f); alive(f.__name__)
open('out/vibr.txt','w').write(sh('dumpsys vibrator_manager') or sh('dumpsys vibrator'))
crash=subprocess.run(['adb','logcat','-d','-b','crash'],capture_output=True).stdout.decode('utf8','replace'); open('out/crash.txt','w').write(crash)
log=subprocess.run(['adb','logcat','-d'],capture_output=True).stdout.decode('utf8','replace'); open('out/log.txt','w').write('\n'.join([l for l in log.splitlines() if re.search('AndroidRuntime|ANR in|FATAL|OwnTV|skmate|SyncManager|ImportFinalizer|SQLite',l) and 'OwnTVHome' not in l][-9000:]))
if P in crash: notes.append('падение: '+crash[:1500])
if 'ANR in '+P in log: notes.append('ANR')
open('out/notes.txt','w').write('\n'.join(notes)); print('\n'.join(notes)); sys.exit(1 if any('паден' in x or 'не работает' in x or x=='ANR' or x.startswith('шаг:') or 'Error(' in x for x in notes) else 0)
