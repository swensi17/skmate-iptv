# The fingers on the phone's player and what each profile told them: python3 zhesty.py <stoya|bokom|profili> <apk>. Levels are read from the system, never off a picture.
import sys,json
WHAT=sys.argv[1]; sys.argv[1]='phone'
import telplayer as tp
from telplayer import *
import slab
FAIL=tp.FAIL
def vol(): m=re.search(r'volume is (\d+) in range \[(\d+)\.\.(\d+)\]',sh('cmd media_session volume --stream 3 --get')); return int(m[1]) if m else None
def setvol(n): sh(f'cmd media_session volume --stream 3 --set {n}'); time.sleep(1)
def bright():
    # The level the player's own window asks the system for; -1: the system's own.
    for b in sh('dumpsys window windows').split('Window #')[1:]:
        if P+'/' in b.split('\n')[0]:
            m=re.search(r'sbrt=([\d.]+)',b); return round(float(m[1]),3) if m else -1
    return None
def shown(): return ' '.join(sh("dumpsys display | grep -m4 -iE 'mScreenBrightness=|mCurrentScreenBrightness|screenBrightnessOverride'").split())[:160]
def bars(): return re.findall(r'type=(statusBars|navigationBars)[^\n]*?visible=(true|false)',sh('dumpsys window windows | grep -E "InsetsSource"'))[:4]
def front(): return P in sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|ResumedActivity'")
def frame(): r=dump(); b=box(next(iter(r.iter('node')))) if r is not None else [0,0,0,0]; return b[2],b[3]
def taps_(pts,gap=120):
    # One process for all the taps: two started apart come later than a double tap may.
    open('m.txt','w',newline='\n').write('type= raw events\ncount= 1\nspeed= 1.0\nstart data >>\n'+f'UserWait({gap})\n'.join(f'Tap({x},{y},40)\n' for x,y in pts)); adb('push','m.txt','/data/local/tmp/m.txt'); o=sh('monkey -f /data/local/tmp/m.txt 1 2>&1 | tail -4'); 'inished' in o or say('monkey',o); time.sleep(1.2)
def swipe(x,y0,y1,ms=700): sh(f'input swipe {int(x)} {int(y0)} {int(x)} {int(y1)} {ms}'); time.sleep(1)
def clock(s):
    f=next((b for t,b,c in s if re.search('весь экран|Мини',t)),None); t=sorted(((b[0],t) for t,b,c in s if re.match(r'\d+:\d\d$',t) and (not f or b[1]<f[3] and b[3]>f[1])))
    if not t: return None
    a,b=t[0][1].split(':'); return int(a)*60+int(b)
def paused():
    s=raise_(); p=at(s,'^Пауза|^Приостановить'); p and touch(p); time.sleep(1.5); return raise_()
def area():
    # The picture: the whole screen, or the upper part of an upright phone.
    W,H=frame(); s=nodes(); f=next((b for t,b,c in s if re.search('весь экран|Мини',t)),None); small=W<H and f and f[3]<H*.5; return W,(f[3] if small else H),bool(small)
def doubles(name,step,left=True):
    s=paused(); W,H,small=area(); y=int(H*(.72 if small else .35)); a=clock(raise_()); taps_([(int(W*.13),y)]*2); b=clock(raise_()); taps_([(int(W*.87),y-(int(H*.3) if small else 0))]*2); c=clock(raise_()); snap('dbl-'+name); say('clock',name,a,b,c,'step',step)
    good=None not in (a,b,c); chk(good and (abs(a-b-step)<=3 if left else abs(a-b)<=1),f'{name}: two taps on the left {"wind back "+str(step) if left else "do nothing"}',a,b); chk(good and abs(c-b-step)<=3,f'{name}: two taps on the right wind on {step}',b,c)
def play_on(): s=raise_(); p=at(s,'^Воспроизв|^Продолжить$'); p and touch(p); time.sleep(1.5)
def once(name):
    play_on(); W,H,small=area(); y=int(H*(.72 if small else .35)); x=int(W*.13); seen=lambda:at(nodes(),'^(Ещё|Поворот экрана)$') is not None
    raise_(); a=seen(); taps_([(x,y)]); b=seen(); taps_([(x,y)]); c=seen(); snap('tap-'+name); chk(a and not b and c,f'{name}: one tap hides the buttons, the next shows them',a,b,c)
def levels(name):
    W,H=frame(); setvol(5); b0,v0=bright(),vol(); say('at first',b0,v0,shown())
    swipe(W*.15,H*.65,H*.35); b1,v1=bright(),vol(); d1=shown(); snap('bright-'+name); swipe(W*.15,H*.3,H*.8); b2,v2=bright(),vol(); say('brightness',b0,b1,b2,'volume stays',v0,v1,v2,'|',d1,'|',shown())
    chk(None not in (b1,b2) and b1>0 and b1>b2>=0 and v0==v1==v2,f'{name}: a swipe on the left is the brightness alone',b0,b1,b2,v0,v1,v2)
    swipe(W*.85,H*.65,H*.35); v3,b3=vol(),bright(); snap('vol-'+name); swipe(W*.85,H*.3,H*.8); v4,b4=vol(),bright(); say('volume',v2,v3,v4,'brightness stays',b2,b3,b4)
    chk(v3>v2 and v4<v3 and b2==b3==b4,f'{name}: a swipe on the right is the volume alone',v2,v3,v4,b2,b3,b4)
def edges(name):
    setvol(7); W,H=frame(); say('navigation mode',sh('settings get secure navigation_mode'),bars())
    for side,x in (('left',.15),('right',.85)):
        for edge,y0,y1 in (('top',2,H*.4),('top, a little in',H*.05,H*.4),('bottom',H-2,H*.6),('bottom, a little in',H*.95,H*.6)):
            b,v=bright(),vol(); swipe(W*x,y0,y1,300); g=bars(); b_,v_=bright(),vol(); f=front(); 'little' in edge or snap(f'edge-{name}-{side}-{edge}'); say('edge',side,edge,b,b_,v,v_,'bars',g,'in front',f); chk(b==b_ and v==v_,f'{name}: the {edge} edge on the {side} is the system\'s',b,b_,v,v_)
            if not f: sh(f'am start -n {launcher()}'); time.sleep(5)
            if 'ystemui' in sh('dumpsys window | grep mCurrentFocus') or 'NotificationShade' in sh('dumpsys window | grep mCurrentFocus'): sh('cmd statusbar collapse'); time.sleep(2)
            time.sleep(4)
# The page of the gestures, by the finger.
def down_to(pat,n=12,foot=.86):
    for i in range(n):
        d=dump(); x=None if d is None else find(d,pat,10)
        if x is not None and box(x)[3]<SH[0]*foot: return box(x)
        sh(f'input swipe 540 {int(SH[0]*.7)} 540 {int(SH[0]*.45)} 500'); time.sleep(1)
    say('no row',pat,names_()[:500]); snap('no-row'); return None
SH=[2400]
def page(w=1080,h=2400,d=420): size(w,h,d,1); slab_begin(); gate(); p=spot('^Настройки',10,3); p and touch(p); time.sleep(3)
def gestures_(): page(); b=down_to('^Жесты'); b and touch(mid(b)); time.sleep(3); snap('gestures')
def mid(b): return (b[0]+b[2])//2,(b[1]+b[3])//2
def tell(title,row,value):
    down_to('^'+title)
    for i in range(3):
        s=nodes(); h=next((b for t,b,c in s if t.startswith(title)),None); r=min((b for t,b,c in s if h and re.match(row+'([|]|$)',t) and b[1]>=h[3]-4),key=lambda b:b[1],default=None)
        if r: break
        sh('input swipe 540 1500 540 1100 500'); time.sleep(1)
    if not r: chk(False,f'the row {title}/{row} is there'); return
    touch(mid(r)); time.sleep(2); s=nodes(); o=[b for t,b,c in s if re.match(re.escape(value)+'([|]|$)',t)]; snap('choose'); o and touch(mid(o[-1])); time.sleep(2); chk(bool(o),f'{title} / {row} / {value} is chosen'); snap(f'told-{row}-{value}')
def pick_one(row,value):
    b=down_to('^'+row); b and touch(mid(b)); time.sleep(2); o=[b for t,b,c in nodes() if re.match(re.escape(value)+'([|]|$)',t)]
    if not o: sh('input swipe 540 1900 540 1400 400'); time.sleep(1); o=[b for t,b,c in nodes() if re.match(re.escape(value)+'([|]|$)',t)]
    o and touch(mid(o[-1])); time.sleep(2); snap(f'told-{row}'); chk(bool(o),f'{row} / {value} is chosen')
slab_begin=slab.begin; WHO=[None]
def gate():
    if 'Кто смотрит' in names_() and WHO[0]: p=spot('^'+WHO[0],10,3); p and touch(p); time.sleep(8)
tp.begin=lambda:(slab_begin(),gate())
def open_(side):
    again(1080,2400,420,1)
    if side=='stoya': w=turn('Вертикально'); return w
    return turn('Горизонтально')
def whole():
    for i in range(4):
        s=raise_(); p=at(s,'весь экран'); p and touch(p); time.sleep(4); raise_(); W,H,small=area(); say('whole',i,W,H,small)
        if not small: break
    snap('whole'); return not small
def hands(side):
    w=open_(side); chk(w==(side=='bokom'),f'{side}: held so')
    to(.5)
    if side=='stoya': doubles('small',10); once('small'); chk(whole() and not wide(),'upright on the whole screen')
    doubles(side,10); once(side); levels(side); edges(side); time.sleep(3); b=bright(); key(4,wait=3); wide() or key(4,wait=3); say('left',b,bright()); chk(bright()==-1,f'{side}: the brightness goes back to the system on leaving',b,bright())
    gestures_(); pick_one('Шаг перемотки','30 с'); tell('Двойное касание','Слева','Ничего'); tell('Свайп вверх и вниз','Слева','Ничего'); tell('Свайп вверх и вниз','Справа','Ничего'); say('file',sh(f'cat /data/data/{P}/shared_prefs/phone_gestures.xml'))
    play(); to(.5); side=='stoya' and whole(); doubles(side+'-off',30,False); play_on(); setvol(5); W,H=frame(); b,v=bright(),vol(); swipe(W*.15,H*.65,H*.3); swipe(W*.85,H*.65,H*.3); b_,v_=bright(),vol(); snap('off-'+side); chk(b==b_ and v==v_,f'{side}: a swipe turned off does nothing',b,b_,v,v_)
    gestures_(); b=down_to('^Вернуть как было',16,.99); chk(b is not None,f'{side}: the row that puts all back'); b and touch(mid(b)); time.sleep(2); play(); to(.5); side=='stoya' and whole(); doubles(side+'-back',30); play_on(); levels(side+'-back'); crash('hands')
# Two profiles: what is told to each, back and forth, after a restart, after a copy put into an empty app.
def prefs(): return {n:dict(re.findall(r'name="([^"]+)"[^>]*?(?:value="([^"]*)"|>([^<]*)<)',sh(f'cat /data/data/{P}/shared_prefs/{n}.xml')) and [(a,b or c) for a,b,c in re.findall(r'name="([^"]+)"[^>]*?(?:value="([^"]*)"|>([^<]*)<)',sh(f'cat /data/data/{P}/shared_prefs/{n}.xml'))]) for n in ('phone_gestures','phone_player')}
def people(): sh(f'am force-stop {P}'); time.sleep(2); c=ot.obnova.pull(); r=dict(c.execute('select name,id from profiles').fetchall()); c.close(); return r
def second():
    sh(f'am force-stop {P}'); time.sleep(3); c=ot.obnova.pull(); c.execute("update profiles set name='Anna'"); a=c.execute('select id from profiles').fetchone()[0]; cols=[x[1] for x in c.execute('pragma table_info(profiles)')]; c.execute(f"insert into profiles ({','.join(cols)}) select {','.join('7' if x=='id' else chr(39)+'Boris'+chr(39) if x=='name' else x for x in cols)} from profiles where id=?",(a,))
    for (t,) in c.execute("select name from sqlite_master where type='table'").fetchall():
        k=[x[1] for x in c.execute(f'pragma table_info("{t}")')]
        if 'profileId' in k and 'sourceId' in k and 'itemId' not in k: c.execute(f'insert or ignore into "{t}" ({",".join(k)}) select {",".join("7" if x=="profileId" else x for x in k)} from "{t}" where profileId=?',(a,)); say('linked in',t)
    c.commit(); c.execute('pragma wal_checkpoint(TRUNCATE)'); say('people',c.execute('select id,name from profiles').fetchall()); c.close(); d=ot.obnova.DD+'/databases'; sh(f'rm -f {d}/owntv.db-wal {d}/owntv.db-shm'); adb('push','db/owntv.db',f'{d}/owntv.db'); ot.obnova.own(d)
def switch(name):
    page(); WHO[0]=name; b=down_to('^Сменить профиль'); b and touch(mid(b)); time.sleep(3); snap('who'); p=spot('^'+name,10,3); p and touch(p); time.sleep(8); say('now',name,p is not None)
def behaves(name,when):
    # Anna: on its side, the left swipe does nothing. Boris: upright, the left swipe is the volume.
    play(); w=wide(); snap(f'{when}-{name}'); chk(w==(name=='Anna'),f'{when}: {name} has the turn of their own',w)
    if name=='Boris': chk(whole(),f'{when}: {name} on the whole screen')
    setvol(5); W,H=frame(); b,v=bright(),vol(); swipe(W*.15,H*.65,H*.35); b_,v_=bright(),vol(); chk(b==b_ and (v_==v if name=='Anna' else v_>v),f'{when}: {name} has the swipe of their own',b,b_,v,v_); size(1080,2400,420,1)
def profili():
    second(); WHO[0]='Anna'
    switch('Anna'); gestures_(); tell('Свайп вверх и вниз','Слева','Ничего'); pick_one('Скорость жестов','Медленная') if False else None; play(); turn('Горизонтально')
    switch('Boris'); gestures_(); snap('boris-first'); tell('Свайп вверх и вниз','Слева','Громкость'); play(); turn('Вертикально'); was=prefs(); say('FILES',json.dumps(was,ensure_ascii=False))
    behaves('Boris','told'); switch('Anna'); behaves('Anna','back to Anna'); switch('Boris'); behaves('Boris','back to Boris'); slab_begin(); behaves('Boris','after a restart'); switch('Anna'); slab_begin(); behaves('Anna','after a restart')
    ids=people(); was=prefs(); say('BEFORE',ids,json.dumps(was,ensure_ascii=False))
    page(); b=down_to('^Резервная копия'); b and touch(mid(b)); time.sleep(3); press('^Создать копию',4); t=names_(); snap('kopiya-profili'); chk('Anna' in t and 'Boris' in t,'the copy asks whose data'); press('^Продолжить',4); press('^Экспортировать без шифрования',4)
    for i in range(30):
        if 'Сохранено в' in names_(): break
        time.sleep(3)
    snap('kopiya-gotovo'); m=sh('ls -l /sdcard/Download'); chk('.own' in m,'the copy is made',m)
    say('clear',sh(f'pm clear {P}')); slab_begin(); time.sleep(8); put('device_mode','<string name="mode">PHONE</string>'); slab_begin(); time.sleep(10); press('Принять',4); snap('pervyy'); press('^Восстановление резервной копии',5); got=False
    for i in range(8):
        d=dump(); n=None if d is None else find(d,'SkMate-IPTV-backup',5)
        if n is not None: tap(n); got=True; break
        n=None if d is None else find(d,'^Downloads?[|]|^Загрузки[|]|Show roots|Показать корн',10); n is not None and tap(n); time.sleep(3)
    chk(got,'the copy is taken into the empty app'); time.sleep(75); snap('kopiya-vernulas'); new=people(); now_=prefs(); say('AFTER',new,json.dumps(now_,ensure_ascii=False))
    of=lambda p,i:{f'{n}/{k.split("@")[0]}':v for n in p for k,v in p[n].items() if k.endswith(f'@{i}')}
    for n in ('Anna','Boris'): chk(n in new and of(was,ids[n])==of(now_,new.get(n)) and bool(of(was,ids[n])),f'{n}: the same after the copy',ids.get(n),new.get(n),of(was,ids[n]),of(now_,new.get(n)))
    switch('Anna'); behaves('Anna','after the copy'); switch('Boris'); behaves('Boris','after the copy'); crash('profiles')
if __name__=='__main__':
    still(False); setup(V); put('phone_player',''.join(f'<int name="hide_secs{i}" value="20" />' for i in ('','@1','@7')))
    if WHAT=='profili': sys.argv[1]='none'; import otkat as ot; still(False); part(profili)
    else: part(lambda:hands(WHAT))
    say('FAILED',FAIL); sys.exit(1 if FAIL else 0)
