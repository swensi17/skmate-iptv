# The switch of looks on the heading's line. python3 shapka.py <apk>; PART=vidy|pult; THEMES, LANGS, FONT (system), W,H,DPI; LONG=1: the longest name of a category.
import sys
APK=sys.argv[1]; sys.argv[1:]=['tv',APK]
from slab import *
import dec26
from dec26 import focused
from plavno import flag
import vidy
from vidy import seed
L_={'ru':['Плитки','Список','Колонки','Сетка'],'ar':['مربعات','قائمة','أعمدة','شبكة']}; LOOKS=L_['ru']; FAIL=[]
LONG='Фильмы и сериалы зарубежного производства в высоком качестве с субтитрами 4K HDR'
def chk(ok,what,*a): say('PASS' if ok else 'FAIL',what,*a); ok or FAIL.append(what)
def pic(n):
    for i in range(3):
        b=adb('exec-out','screencap -p',out=True)
        if len(b)>1000: break
    open(f'out/p-{n}.png','wb').write(b); say('PIC',n)
def look_at(names=LOOKS):
    f=focused(); return next((w for w in names if re.match(w+r'([ /]|$)',f)),None)
def head(name,names,want):
    # What stands on the heading's line, left to right: nothing may cover its neighbour.
    d=dump()
    if d is None: say('moving',name); return
    W=max(box(n)[2] for n in d.iter('node')); H=max(box(n)[3] for n in d.iter('node')); m={w:next((box(n) for n in d.iter('node') if label(n).strip('|')==w and box(n)[1]<H*.12),None) for w in names}
    chk(all(m[w] for w in want),f'{name}: the looks are on the top line',m)
    if not all(m[w] for w in want): return
    s=(min(m[w][0] for w in want),min(m[w][1] for w in want),max(m[w][2] for w in want),max(m[w][3] for w in want))
    near=[(label(n).strip('|'),box(n)) for n in d.iter('node') if label(n)!='|' and label(n).strip('|') not in names and box(n)[2]>box(n)[0]]
    hit=[(t,b) for t,b in near if b[0]<s[2] and b[2]>s[0] and b[1]<s[3] and b[3]>s[1]]
    say('head',name,'switch',s,'line',sorted([(b[0],b[2],t[:40]) for t,b in near if b[1]<s[3]])); chk(not hit,f'{name}: nothing under the switch',hit); chk(s[0]>=0 and s[2]<=W and s[1]>=0,f'{name}: whole on the screen',s,W)
def long_():
    d=None; key(21,wait=2.5)
    for _ in range(4):
        d=dump(); n=None if d is None else find(d,'^'+LONG[:20],10)
        if n is not None: tap(n); time.sleep(4); return
        time.sleep(1)
    say('FAIL no long category'); FAIL.append('no long category'); pic('no-long')
def looks_():
    from tour import lang
    import telegid
    for lg in os.environ.get('LANGS','ru').split(','):
        names=L_[lg]; lang(lg)
        for t in os.environ.get('THEMES','DARK').split(','):
            telegid.theme(t)
            for i,w in enumerate(LOOKS[:3]):
                n=f'{lg}-{t}-{w}'; seed(w); begin(); time.sleep(15); key(20,wait=1); time.sleep(4); chk(look_at(names) is None,f'{n}: the cursor is on the channels',focused()[:60]); pic(n); head(n,names,names)
                if os.environ.get('LONG') and lg=='ru': long_(); key(20,wait=3); pic(n+'-long'); head(n+'-long',names,names)
                if i==2:
                    key(21 if lg=='ar' else 22,wait=3); pic(n+'-programme'); head(n+'-programme',names,names); key(22 if lg=='ar' else 21,wait=2)
                up(names); pic(n+'-cursor')
LAST=['']
def up(names=LOOKS):
    # The last channel passed on the way is the one the cursor comes back to.
    for i in range(9):
        f=focused(); w=look_at(names)
        if w: return i
        if re.match(r'\d',f): LAST[0]=f
        key(19,wait=.7)
    say('FAIL the switch is not reached',focused()[:120]); FAIL.append('not reached'); return -1
def walk():
    begin(); time.sleep(15); key(20,wait=2); say('the first key',focused()[:60]); chk(look_at() is None,'the first key does not lead to the switch')
    for w in LOOKS[:3]:
        others=[x for x in LOOKS if x!=w]
        seed(w); begin(); time.sleep(15); key(20,wait=1.2); row=focused()[:60]; key(19,wait=1); key(19,wait=1); tools=focused()[:60]; chk(look_at() is None and tools!=row,f'{w}: up from the first row is the line of tools',row,'>',tools)
        key(19,wait=1); chk(look_at()==w,f'{w}: up from the tools is the look in use',focused()[:60]); pic(f'pult-{w}-switch')
        key(20,wait=1); chk(focused()[:60]==tools,f'{w}: down is back in the line',focused()[:60])
        seen=[]
        for i in range(5):
            key(22,wait=.9); seen.append(focused()[:40])
            if look_at(): break
        chk(look_at()==w and i==2,f'{w}: right of the menu is the look in use',seen)
        for i in range(4):
            if look_at()==LOOKS[0]: break
            key(21,wait=.7)
        key(21,wait=1); chk(look_at() is None and focused()[:40]==seen[1],f'{w}: left of the first look is the menu',focused()[:40])
        key(22,wait=1); chk(look_at()==w,f'{w}: and right again'); key(*[22]*5,wait=.5); chk(look_at()==LOOKS[3],f'{w}: nothing beyond the last look',focused()[:40])
        key(20,wait=1); chk(focused()[:40]==seen[1],f'{w}: down is where it came from',focused()[:40]); key(20,wait=1); chk(look_at() is None and bool(re.search(r'\d',focused())),f'{w}: and down again a channel',focused()[:60])
        up(); key(19,wait=1.5); say('up from the switch',focused()[:60]); pic(f'pult-{w}-above')
        begin(); time.sleep(14); hold(DOWN,3); time.sleep(.5); hold(UP,6); time.sleep(1); chk(look_at() is None,f'{w}: a held up stops at the line',focused()[:60])
        for x in others[:3]:
            seed(w); begin(); time.sleep(14); key(20,20,wait=.8); a=focused()[:40]; up()
            for i in range(8):
                if look_at()==x: break
                key(22 if i<4 else 21,wait=.6)
            if look_at()!=x: chk(False,f'{w} > {x}: reached'); continue
            key(23,wait=3); f=focused()
            if x=='Сетка': pic(f'pult-{w}-{x}'); continue
            chk(look_at() is None and re.split(' Передача',LAST[0])[0]==re.split(' Передача',f)[0],f'{w} > {x}: the cursor is on the channel it was on',LAST[0][:40],'>',f[:60]); key(20,wait=1); chk(focused()!=f and look_at() is None,f'{w} > {x}: down goes on',focused()[:60])
    crash('pult')
if __name__=='__main__':
    still(False); PART=os.environ.get('PART','vidy'); W,H,DPI=(int(os.environ.get(k,d)) for k,d in (('W','1920'),('H','1080'),('DPI','285'))); FONT=os.environ.get('FONT','1')
    if os.environ.get('LONG'): s=open('w/vse.m3u',encoding='utf8').read(); g=re.findall('group-title="([^"]+)"',s); say('groups',list(dict.fromkeys(g))[:6]); open('w/vse.m3u','w',encoding='utf8').write(s.replace(f'group-title="{g[0]}"',f'group-title="{LONG}"'))
    setup(APK); flag('weather_enabled',True); store('weather_location','Saint Petersburg'); sh(f'settings put system font_scale {FONT}; wm size {W}x{H}; wm density {DPI}'); time.sleep(8); part(walk if PART=='pult' else looks_)
    crash('end'); say('FAILED',len(FAIL),FAIL); sys.exit(1 if FAIL else 0)
