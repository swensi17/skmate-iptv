# The phone's player by its keys: python3 telplayer.py phone <apk>. Sizes, both turns, large type: what stands over what, and whether a press does its work.
from slab import *
import itertools
V=NAMES[0]; FAIL=[]
def chk(ok,what,*a): say('PASS' if ok else 'FAIL',what,*a); ok or FAIL.append(what)
U='http://10.0.2.2:8000/'
open('w/vse.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Общие",Канал {i}\n{U}live/{i}.ts' for i in range(1,9)]+[f'#EXTINF:-1 group-title="Сериалы",Kuhnya S01E{e:02d}\n{U}series/1/{e}.mp4' for e in range(1,6)])+'\n')
KEYS='^(Пропустить|Смотреть|Следующая серия|Отмена)'
def nodes(): r=dump(); return [] if r is None else [(label(n).strip('|'),box(n),n.get('clickable')=='true') for n in r.iter('node')]
def look(name):
    # The keys: whole on the screen, over no other button.
    s=nodes(); snap(name); W=max((b[2] for _,b,_ in s),default=0); H=max((b[3] for _,b,_ in s),default=0)
    words=[(t,b) for t,b,c in s if t and re.search(KEYS,t) and b[3]>b[1]]; tap_=[b for t,b,c in s if c]
    def key_(b): return min((k for k in tap_ if k[0]<=b[0] and k[1]<=b[1] and k[2]>=b[2] and k[3]>=b[3]),key=lambda k:(k[2]-k[0])*(k[3]-k[1]),default=b)
    keys=[(t,key_(b)) for t,b in words]; mine=[b for _,b in keys]
    hit=lambda a,b:min(a[2],b[2])>max(a[0],b[0]) and min(a[3],b[3])>max(a[1],b[1])
    small=[(t,b) for t,b,c in s if c and b not in mine and (b[2]-b[0])*(b[3]-b[1])<W*H*.12]
    bad=[(t,b,u,c) for t,b in keys for u,c in small if hit(b,c)]
    say('keys',name,f'{W}x{H}',keys,'others',small); chk(len(keys)>=2 and not bad,f'{name}: keys are clear of the buttons',bad); chk(all(b[2]<=W and b[3]<=H and b[0]>=0 for b in mine),f'{name}: whole on the screen')
    return s
def at(s,pat): return next((((b[0]+b[2])//2,(b[1]+b[3])//2) for t,b,c in s if t and re.search(pat,t)),None)
def size(w,h,d,f): DENS_[0]=d; sh(f'settings put system font_scale {f}; wm size {w}x{h}; wm density {d}'); time.sleep(6)
def wide(): r=dump(); b=box(next(iter(r.iter('node')))) if r is not None else [0]*4; return b[2]-b[0]>b[3]-b[1]
def raise_(): # the controls: paused they stay
    for _ in range(4):
        s=nodes()
        if at(s,'^(Ещё|Поворот экрана)$'): return s
        b=max((b for _,b,_ in s),key=lambda b:b[2],default=[0,0,1080,600]); sh(f'input tap {b[2]//2} {max(200,min(b[3]//4,420))}'); time.sleep(.6)
    return nodes()
def play():
    begin(); time.sleep(12); 'Позже' in names_() and press('^Позже',2)
    p=spot('^Поиск'); p and touch(p); time.sleep(3); d=dump(); e=next((n for n in d.iter('node') if 'EditText' in n.get('class','')),None) if d is not None else None
    if e is not None: tap(e)
    sh('input text Kuhnya'); time.sleep(6); snap('search')
    s=nodes(); m=[b for t,b,c in s if t.startswith('Kuhnya') and b[1]>400]; say('found',m); m and touch(((m[-1][0]+m[-1][2])//2,(m[-1][1]+m[-1][3])//2)); time.sleep(6); snap('show')
    p=spot(r'^\|?Смотреть с начала',10,2) or spot('^(Смотреть|Воспроизвести|Продолжить)',10,3); p and touch(p); time.sleep(7); snap('plays')
def again(w,h,d,f): sh('input keyevent 4'); size(w,h,d,f); play()  # another type makes the screen anew and puts the player away
def toggle(): s=raise_(); p=at(s,'^(Пауза|Воспроизвести|Воспроизведение|Приостановить)'); p and touch(p); time.sleep(1); return p
DENS_=[420]
def to(share,again_=True):
    # The time line by its place: left of the whole-screen button.
    s=raise_(); f=next((b for t,b,c in s if re.search('весь экран|Мини',t)),None); say('line',f)
    # Between the two times at its ends.
    t=sorted((b for t,b,c in s if re.match(r'\d+:\d\d$',t) and f and b[1]<f[3] and b[3]>f[1]),key=lambda b:b[0]); say('times',t)
    if len(t)<2: return
    i=12*DENS_[0]//160; a,b=t[0][2]+i,t[-1][0]-i  # the line stands off the times by 12 dp
    touch((int(a+(b-a)*share),(f[1]+f[3])//2)); time.sleep(2)
    now=next((u for u,_,c in nodes() if re.match(r'\d+:\d\d$',u)),''); say('at',now); m=re.match(r'(\d+):(\d\d)',now)
    if again_ and (not m or abs(int(m[1])*60+int(m[2])-900*share)>60): to(share,False)
def turn(word):
    s=raise_(); p=at(s,'^Поворот экрана$'); chk(p is not None,'the turn button is there',word); p and touch(p); time.sleep(2); snap('turn-'+word); q=spot('^'+word,10,3); q and touch(q); time.sleep(5); w=wide(); snap('turned-'+word); return w
if __name__=='__main__':
    still(False); setup(V); put('phone_player','<int name="hide_secs@1" value="20" />'); part(play)
    def skips():
        for w,h,d,f in ((720,1280,320,1),(720,1280,320,1.3),(1080,2400,420,1),(1080,2400,420,2),(1600,2560,320,1)):
            again(w,h,d,f); raise_(); look(f'skip-{w}x{h}-{f}-up'); time.sleep(24); look(f'skip-{w}x{h}-{f}-down')
    def turns():
        again(1080,2400,420,1); chk(turn('Горизонтально'),'sideways by choice'); raise_(); look('skip-wide-up'); time.sleep(24); look('skip-wide-down')
        again(1080,2400,420,2); raise_(); look('skip-wide-big-up')
        again(720,1280,320,1); raise_(); look('skip-wide-640-up'); again(1080,2400,420,1)
        say('file',sh(f'cat /data/data/{P}/shared_prefs/phone_player.xml')); play(); chk(wide(),'sideways is kept after a restart')
        key(4,wait=4); chk(not wide(),'one Back leaves the player and the phone stands again'); snap('after-back')
        play(); chk(not turn('Вертикально'),'upright by choice'); w=turn('Авто'); chk(not w,'auto stands as the phone does')
    def presses():
        again(1080,2400,420,1)
        s=raise_(); p=at(s,'^Пропустить$'); t0=s; p and touch(p); time.sleep(4); s=raise_(); chk(p is not None and not at(s,'^Пропустить$'),'skip leaves the part',[t for t,b,c in s if re.match(r'\d+:\d\d',t)])
        to(.4); s=look('recap'); p=at(s,'^Смотреть$'); p and touch(p); time.sleep(2); chk(p is not None and not at(nodes(),'^Пропустить$'),'watch keeps the part')
    def nexts():
        offer=lambda s:at(s,'^Следующая серия')
        for w,h,d,f in ((1080,2400,420,1),(720,1280,320,1),(1080,2400,420,2),(1600,2560,320,1)):
            again(w,h,d,f); to(.966); n=f'next-{w}x{h}-{f}'; chk(offer(look(n)) is not None,n+': the next episode is offered')
        again(1080,2400,420,1); turn('Горизонтально'); to(.966); chk(offer(look('next-wide')) is not None,'next-wide: the next episode is offered'); key(4,wait=3)
        again(1080,2400,420,1); turn('Авто'); to(.966); s=nodes(); p=at(s,'^Отмена$'); p and touch(p); time.sleep(2); snap('next-cancelled'); chk(p is not None and not offer(nodes()),'cancel puts it away')
        again(1080,2400,420,1); to(.966); s=nodes(); p=offer(s); p and touch(p); time.sleep(5); s=raise_(); snap('next-pressed'); l=[u for u,b,c in s if re.match(r'\d+:\d\d$',u)]; chk(p is not None and not offer(s) and bool(l) and int(l[0].split(':')[0])<1,'next starts the next episode',l)
    def boks():
        # On its side, from the first episode: the last one has no next.
        again(1080,2400,420,1); turn('Горизонтально'); to(.966); s=look('next-wide'); chk(at(s,'^Следующая серия') is not None,'next-wide: the next episode is offered')
        p=at(s,'^Следующая серия'); p and touch(p); time.sleep(5); s=raise_(); snap('next-wide-pressed'); l=[u for u,b,c in s if re.match(r'\d+:\d\d$',u)]; chk(p is not None and bool(l) and int(l[0].split(':')[0])<1,'next-wide: starts the next episode',l)
    for f in [x for x in (skips,turns,presses,nexts,boks) if x.__name__ in os.environ.get('PARTS','skips turns presses nexts')]: part(f); crash(f.__name__)
    def pages():
        size(1080,2400,420,1); begin(); time.sleep(10); press('^Настройки',4)
        for _ in range(5):
            m=spot('^Жесты',10,1)
            if m: break
            sh('input swipe 500 1800 500 700 400'); time.sleep(1)
        m and touch(m); time.sleep(3); snap('gestures'); sh('input swipe 500 1900 500 500 400'); time.sleep(1); snap('gestures-2')
    os.environ.get('PARTS') or part(pages); crash('end'); say('FAILED',FAIL); sys.exit(1 if FAIL else 0)
