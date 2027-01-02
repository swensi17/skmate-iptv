# The look of the channels: is it kept, and how soon after a change the remote works. python3 vidy.py <old>,<new>; PART=keep|time|old; PLACE=near,far
import sys
APKS=sys.argv[1]; sys.argv[1:]=['tv',APKS]
from slab import *
import dec26
from dec26 import focused
from plavno import flag
NAMES=APKS.split(','); PART=os.environ.get('PART','keep'); LOOKS=['Плитки','Список','Колонки','Сетка']; BAD=[]
CODE={19:103,20:108,21:105,22:106,23:OK,4:158}
def send(seq): sh(''.join(f'sendevent {D} 1 {CODE[k]} 1; sendevent {D} 0 0 0; sleep 0.04; sendevent {D} 1 {CODE[k]} 0; sendevent {D} 0 0 0; sleep {g}; ' for k,g in seq))
def reach(w,far=False):
    # From far down the held key first; the channel in the window stays the one picked there.
    if far: hold(UP,11); time.sleep(1)
    for _ in range(9):
        if re.match('(Плитки|Список|Колонки|Сетка)([ /]|$)',focused()): break
        key(19,wait=.5)
    for i in range(18):
        if re.match(w,focused()): return True
        key(22 if i<9 else 21,wait=.6)
    say('FAIL not reached',w,focused()[:120]); return False
def kept():
    # What the files say, and which look the screen has.
    b=adb('exec-out',f'cat /data/data/{P}/files/datastore/owntv_settings.preferences_pb',out=True); x=sh(f'cat /data/data/{P}/shared_prefs/channel_view.xml')
    v=re.findall(rb'live_view\x12.\x2a.(LIST|GUIDE)',b); c=re.findall(rb'player_panel_columns\x12\x02\x08(.)',b); m=re.search(r'name="mode" value="(\d)"',x)
    return (v[-1].decode() if v else '-'),(c[-1][0] if c else '-'),(m[1] if m else '-')
def file_look():
    v,c,m=kept(); return 'Сетка' if v=='GUIDE' else 'Колонки' if c==1 else 'Плитки' if m=='2' else 'Список'
def shown():
    for _ in range(4):
        d=dump()
        if d is None: continue
        s=[w for w in LOOKS for n in d.iter('node') if n.get('selected')=='true' and re.match(w,label(n).strip('|')) and box(n)[1]<260]
        if s: return s[0]
        time.sleep(1)
    return '?'
def seed(look,lines=0,separate=None):
    view(2 if look=='Плитки' else lines); flag('player_panel_columns',look=='Колонки'); store('live_view','GUIDE' if look=='Сетка' else 'LIST'); separate is not None and store('live_layout','SEPARATE' if separate else 'STAGE')
def is_(v,a,b,what,want):
    f,s=file_look(),shown(); ok=f==want and s in(want,'?'); rec(v,'keep',f'{a} > {b}',what,json.dumps({'file':f,'screen':s,'ok':ok},ensure_ascii=False))
    if not ok: BAD.append((v,a,b,what)); snap(f'{v}-bad-{len(BAD)}')
    return ok
def away_and_back():
    # Out to the menu, the first page of it, and back to the channels.
    for _ in range(5):
        d=dump(); f=[n for n in d.iter('node') if n.get('focused')=='true'] if d is not None else []
        if f and box(f[-1])[2]<=100: break
        key(21,wait=1)
    w=focused(); key(19,wait=.6); key(23,wait=5); say('away at',names_()[:120],'| menu from',w[:60])
    for _ in range(5):
        d=dump(); f=[n for n in d.iter('node') if n.get('focused')=='true'] if d is not None else []
        if f and box(f[-1])[2]<=100: break
        key(21,wait=1)
    key(20,wait=.6); key(23,wait=6)
def keep(v):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for a in os.environ.get('FROM','Плитки,Список,Колонки,Сетка').split(','):
        for b in LOOKS:
            if a==b: continue
            part(lambda:one_pair(v,a,b))
def one_pair(v,a,b):
    seed(a); begin(); time.sleep(14)
    if not reach(b): return
    send([(23,.05)]); time.sleep(.5); sh(f'am force-stop {P}'); f=file_look(); rec(v,'keep',f'{a} > {b}','closed 0.5 s after the press',json.dumps({'file':f,'ok':f==b},ensure_ascii=False)); f==b or BAD.append((v,a,b,'closed at once'))
    seed(a); begin(); time.sleep(14)
    if not reach(b): return
    send([(23,.05)]); time.sleep(5); is_(v,a,b,'after the change',b); away_and_back(); is_(v,a,b,'left by the menu and back',b)
    key(4,wait=3); say('after Back',focused()[:90]); away_and_back(); is_(v,a,b,'Back, menu and back',b)
    begin(); time.sleep(14); is_(v,a,b,'started anew',b)
    sh('input keyevent 223'); time.sleep(6); sh('input keyevent 224'); time.sleep(5); is_(v,a,b,'after sleep',b)
def told(v,prior,what):
    d=dump(); m=[(label(n).strip('|'),n.get('selected'),n.get('checked'),box(n)) for n in (d.iter('node') if d is not None else []) if re.match('(Плитки|Список|Колонки|Сетка)([|]|$)',label(n).strip('|'))]
    f=file_look(); rec(v,'back',prior,what,json.dumps({'file':f,'cursor':focused()[:50]},ensure_ascii=False)); say('marks',m); snap(f'{v}-{prior}-{what}'); return f
def back(v):
    # The hours picked, Back to the channels, the app closed and opened: the hours have to be there again. Then the look shown is pressed.
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for prior in os.environ.get('PRIOR','Список,Плитки,Колонки').split(','):
        seed(prior); begin(); time.sleep(14); key(20,wait=1)
        if not reach('Сетка'): continue
        key(23,wait=8); told(v,prior,'1-hours'); key(20,20,wait=.8); key(4,wait=5); told(v,prior,'2-after-back'); begin(); time.sleep(15); f=told(v,prior,'3-opened-again'); f=='Сетка' or BAD.append((v,prior,'the hours are forgotten',f))
        key(20,wait=.8); key(4,wait=5)
        if not reach(prior): continue
        key(23,wait=4); told(v,prior,'4-shown-one-pressed'); begin(); time.sleep(15); f=told(v,prior,'5-opened-again'); f==prior or BAD.append((v,prior,'the one pressed is forgotten',f))
def old(v):
    # The settings of an earlier version, every mix of them: what opens, and whether another look then holds.
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for gv in ('LIST','GUIDE'):
        for col in (0,1):
            for m in (0,1,2):
                for sep in (0,1): part(lambda:mix(v,gv,col,m,sep))
def mix(v,gv,col,m,sep):
    view(m); flag('player_panel_columns',col==1); store('live_view',gv); store('live_layout','SEPARATE' if sep else 'STAGE'); begin(); time.sleep(14); s=shown(); want='Сетка' if gv=='GUIDE' else 'Колонки' if col and not sep else 'Плитки' if m==2 else 'Список'
    b='Список' if want!='Список' else 'Плитки'; n=f'{gv} columns={col} mode={m} separate={sep}'; rec(v,'old',n,json.dumps({'screen':s,'want':want},ensure_ascii=False)); s in(want,'?') or BAD.append((v,n,s))
    if reach(b): send([(23,.05)]); time.sleep(4); begin(); time.sleep(12); is_(v,n,b,'picked, started anew',b)
def spot_(far,grid):
    # The cursor on a channel that plays in the window: the third one, or one far down.
    begin(); time.sleep(14); key(20,20,wait=.6)
    if far: hold(DOWN,9); time.sleep(1)
    # In the rows a press would open the whole screen: there the cursor alone is enough.
    if grid: key(23,wait=4)
    return focused()[:60]
def timed(v,turn):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for far in [x=='far' for x in os.environ.get('PLACE','near,far').split(',')]:
        for a,b in (('Сетка','Список'),('Сетка','Плитки'),('Сетка','Колонки'),('Список','Сетка'),('Список','Плитки'),('Плитки','Колонки'),('Колонки','Список'))[0 if far or os.environ.get('ALL') else 3:4 if far else 7]:
            if os.environ.get('TO') and (a,b)!=('Сетка',os.environ['TO']): continue
            part(lambda:pair(v,turn,far,a,b))
def pair(v,turn,far,a,b):
    # ▼ twice after D seconds; the place they lead to after ten is the right one. The least D with that place is the wait.
    got={}
    for d in [float(x) for x in os.environ.get('DELAYS','10,.1,.3,.6,1,2,4').split(',')]:
        seed(a); at=spot_(far,a=='Сетка')
        if not reach(b,far): snap(f'{v}-lost-{a}-{b}'); return
        send([(23,d),(20,.25),(20,.05)]); time.sleep(5); got[d]=re.split(r' Передача|, Передача|  ',focused()[:60])[0]; d==10 and turn==0 and snap(f'{v}-{"far" if far else "near"}-{a}-{b}')
    if turn==0 and not far:
        # OK right after the change: the channel has to start in the window.
        seed(a); begin(); time.sleep(14); key(20,20,wait=.6)
        if reach(b): send([(23,.3),(23,.05)]); time.sleep(6); t=names_(); rec(v,'ok',f'{a} > {b}',json.dumps({'plays':'Выберите канал' not in t,'cursor':focused()[:60]},ensure_ascii=False)); snap(f'{v}-ok-{a}-{b}')
    ok=[d for d in got if d<10 and all(got[x]==got[10] for x in got if d<=x<10)]; rec(v,'wait',f'{a} > {b}','far' if far else 'near',json.dumps({'works after, s':min(ok) if ok else '>4','stood on':at,'led to':got},ensure_ascii=False))
if __name__=='__main__':
    still(False); setup(NAMES[0]); snap('begin')
    for r in range(int(os.environ.get('TURNS','1'))):
        for v in NAMES:
            part(lambda:{'keep':lambda:keep(v),'old':lambda:old(v),'back':lambda:back(v),'time':lambda:timed(v,r)}[PART]()); crash(v)
    say('FAILED',len(BAD),BAD)
