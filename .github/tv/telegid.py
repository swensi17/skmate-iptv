# The looks of the channels: python3 telegid.py tv <apk> | phone <apk> | plavno <apk>,<apk>. Pictures of every look; the held arrow in turn on both.
import os,sys
REAL=sys.argv[1]; sys.argv[1]='phone' if REAL=='phone' else 'tv'
from slab import *
import datetime as dt
FAIL=[]
def chk(ok,what,*a): say('PASS' if ok else 'FAIL',what,*a); ok or FAIL.append(what)
LOOKS=['Плитки','Список','Колонки','Сетка']
def guide():
    # The first channels: one programme for a day, a hole of six hours, nothing at all, names too long for their place.
    t=dt.datetime.utcnow().replace(minute=0,second=0,microsecond=0); s=lambda h:(t+dt.timedelta(hours=h)).strftime('%Y%m%d%H%M%S +0000')
    p=lambda c,a,b,n:f'<programme start="{s(a)}" stop="{s(b)}" channel="c{c}"><title>{n}</title></programme>\n'
    own=p(0,-10,14,'Сериал целый день: все серии подряд')+p(1,-3,1,'Большое кино до перерыва')+p(1,7,9,'Ночной выпуск новостей')+p(2,-4,-1,'Утро')+p(3,-1,.5,'Очень длинное название передачи, которому нигде не хватит места')+p(3,.5,6,'Марафон без перерыва')
    b=open('w/big.xml',encoding='utf8').read(); b=re.sub(r'<programme [^>]*channel="c[0-3]">.*?</programme>\n','',b); i=b.index('<programme'); open('w/big.xml','w',encoding='utf8').write(b[:i]+own+b[i:])
def nodes(): r=dump(); return [] if r is None else [(label(n).strip('|'),box(n),n.get('selected')=='true') for n in r.iter('node')]
def marks():
    s=nodes(); W=max((b[2] for _,b,_ in s),default=0); H=max((b[3] for _,b,_ in s),default=0); return s,{w:next((b for t,b,_ in s if re.match(f'{w}([|]|$)',t) and b[1]<H*.52),None) for w in LOOKS},W,H
def mid_(b): return (b[0]+b[2])//2,(b[1]+b[3])//2
def pick(w,name):
    s,m,W,H=marks(); b=m.get(w)
    if not b: return False
    touch(mid_(b)); time.sleep(5); s,m,W,H=marks(); snap(name); say('marks',name,f'{W}x{H}',m); return True
def edges(name,want):
    s,m,W,H=marks(); have=[w for w in LOOKS if m[w]]; chk(all(w in have for w in want),f'{name}: the looks',have); chk(all(m[w][0]>=0 and m[w][2]<=W and m[w][2]-m[w][0]>10 for w in have),f'{name}: whole on the screen',m)
    b=[m[w] for w in have]; chk(all(x[2]<=y[0]+12 for x,y in zip(b,b[1:])),f'{name}: in a row, apart')
def theme(t): store('theme_mode',t)
def tv_():
    sh("settings put global policy_control 'immersive.full=*'; settings put secure immersive_mode_confirmations confirmed")
    for t in ('LIGHT','DARK'):
        theme(t); begin(); time.sleep(14); key(20,wait=1); snap(f'{t}-first'); edges(t,LOOKS)
        for w in LOOKS:
            chk(pick(w,f'{t}-{w}'),f'{t}: {w} is picked'); key(20,20,wait=.8); snap(f'{t}-{w}-down'); key(22,wait=1.5); snap(f'{t}-{w}-right')
            if w=='Сетка': key(*[22]*6,wait=.5); time.sleep(1); snap(f'{t}-{w}-hours')
            begin(); time.sleep(12); snap(f'{t}-{w}-again'); key(20,wait=1)
        pick('Список',f'{t}-back')
    crash('tv')
def remote_():
    # By the remote alone: up from the rows to the marks, along them, a press, and the cursor is not lost.
    begin(); time.sleep(14); key(20,wait=1); key(19,19,19,wait=.8); say('up',focused()); snap('remote-up')
    for i in range(9):
        f=focused(); say('focus',i,f)
        if re.search('Сетка',f): break
        key(22,wait=.7)
    chk('Сетка' in focused(),'the remote reaches the grid mark',focused()); key(23,wait=5); snap('remote-grid'); say('after',focused()); key(20,20,wait=.7); snap('remote-grid-down')
    chk(grid_(),'the remote is in the grid'); key(4,wait=4); snap('remote-back'); chk(rows_(),'Back gives the rows')
    for w in ('Плитки','Колонки','Список','Сетка'):
        key(*[19]*7,wait=.5)
        for i in range(16):
            if re.match(w,focused()): break
            key(22 if i<8 else 21,wait=.7)
        chk(bool(re.match(w,focused())),f'the remote reaches {w}',focused())
        say('to',w,focused()); key(23,wait=5); snap(f'remote-{w}'); key(20,20,wait=.8); snap(f'remote-{w}-down'); chk(grid_() if w=='Сетка' else rows_(),f'the remote goes on after {w}',focused())
    crash('remote')
def rail_(): return bool(re.search('sk|Меню|Главная',focused())) or not focused().strip()
def rows_(): return bool(re.search('[А-Яа-яA-Za-z].*\\d',focused()))
def grid_():
    # The grid draws its rows itself: where the cursor is, one tile is the bright one. Told by the picture at the top changing with the steps.
    a=names_()[:120]; key(20,wait=1.5); b=names_()[:120]; say('grid',a,'|',b); return a!=b
def size(w,h,d,f): sh(f'settings put system font_scale {f}; wm size {w}x{h}; wm density {d}'); time.sleep(6)
def phone_():
    for n,(w,h,d,f,want) in enumerate(((720,1280,320,1,['Плитки','Список','Сетка']),(720,1280,320,1.3,['Плитки','Список']),(1080,2400,420,1,['Плитки','Список','Сетка']),(1080,2400,420,2,['Плитки','Список']),(2400,1080,420,1,LOOKS),(1600,2560,320,1,['Плитки','Список','Сетка']),(2560,1600,320,1,['Плитки','Список','Сетка']))):
        for t in ('LIGHT','DARK') if n in (2,5) else ('LIGHT',):
            tag=f'{w}x{h}-{f}-{t}'; theme(t); size(w,h,d,f); begin(); time.sleep(12); 'Позже' in names_() and press('^Позже',2)
            c=spot('^Прямой эфир|^Каналы|^Эфир',10,2); c and touch(c); time.sleep(4); snap(tag); edges(tag,want)
            for x in LOOKS:
                if pick(x,f'{tag}-{x}'):
                    sh(f'input swipe {w//2} {h*3//4} {w//2} {h//3} 300'); time.sleep(2); snap(f'{tag}-{x}-down')
                    if x=='Сетка': sh(f'input swipe {w*3//4} {h*2//3} {w//4} {h*2//3} 300'); time.sleep(2); snap(f'{tag}-{x}-hours')
            pick('Список',f'{tag}-end')
            if n>=5:
                # Beside its docked channel: with one playing the programme takes its half, the grid keeps the width.
                c=spot('Матч ТВ',10,2); c and touch(c); time.sleep(8); snap(f'{tag}-play'); pick('Сетка',f'{tag}-play-grid'); pick('Плитки',f'{tag}-play-tiles'); pick('Список',f'{tag}-play-end')
    crash('phone')
def smooth():
    PRE={'guide':lambda:(view(0),flag('player_panel_columns',False),store('live_view','GUIDE')),'tiles':lambda:(view(2),flag('player_panel_columns',False),store('live_view','LIST')),'columns':lambda:(view(0),flag('player_panel_columns',True),store('live_view','LIST')),'list':lambda:(view(0),flag('player_panel_columns',False),store('live_view','LIST'))}
    for r in range(TURNS):
        for v in NAMES[r%2:]+NAMES[:r%2]:
            say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
            for k,f in PRE.items():
                f(); begin(); time.sleep(16); key(20,20,wait=.7); r==0 and snap(f'{v}-{k}'); hold(DOWN,2); hold(UP,2)
                for _ in range(2): step(v,f'{k} held',lambda:hold(DOWN,5)); step(v,f'{k} held up',lambda:hold(UP,5))
                step(v,f'{k} steps',lambda:taps([DOWN]*8,.35))
                if k=='guide': step(v,'guide hours',lambda:taps([RIGHT]*8,.35))
            crash(v)
from plavno import flag
def kept():
    # A look chosen in the old version is there after the update; nothing chosen gives the list.
    old,new=NAMES; c='player_panel_columns'
    for want,f in (('Список',None),('Плитки',lambda:(view(2),flag(c,False),store('live_view','LIST'))),('Колонки',lambda:(view(0),flag(c,True),store('live_view','LIST'))),('Сетка',lambda:(view(0),flag(c,False),store('live_view','GUIDE'))),('Список',lambda:(view(1),flag(c,False),store('live_view','LIST')))):
        say(old,adb('install','-r','-d',f'a/{old}.apk')); f and f(); begin(); time.sleep(14); snap(f'kept-{want}-old'); say(new,adb('install','-r',f'a/{new}.apk')); begin(); time.sleep(14); key(20,wait=1)
        s=nodes(); W=max((b[2] for _,b,_ in s),default=0); ts=[t_ for t_,b,x in s]; on_=[w for w in LOOKS if w in ts and ts.count(w)>1]; snap(f'kept-{want}{"" if f else "-first"}-new'); chk(want in on_ or want=='Колонки' and not on_,f'kept: {want}',on_)
    crash('kept')
if __name__=='__main__':
    still(False); guide(); setup(NAMES[0])
    if REAL=='plavno': smooth()
    elif REAL=='kept': part(kept)
    elif REAL=='tv': part(tv_); part(remote_)
    else: part(phone_)
    say('FAILED',FAIL); sys.exit(1 if FAIL else 0)
