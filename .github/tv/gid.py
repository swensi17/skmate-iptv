# The TV guide held in every direction: python3 gid.py <hold|prof> <apks>. 20 000 rows, 3 000 of them with programmes, a channel plays beneath.
# ROUND turns the order of the apks; every apk goes LAPS laps. Lines "R {json}" as in priyomka.py, svodka.py makes the table.
import sys
import priyomka as Y
from osnova import *
import obnova
KIND,NAMES,ROUND=Y.KIND,sys.argv[2].split(','),Y.ROUND; LAPS=int(os.environ.get('LAPS','3')); S='гид'
def flag(k):
    k=k.encode(); v=b'\x08\x01'; e=b'\x0a'+var(len(k))+k+b'\x12'+var(len(v))+v; e=b'\x0a'+var(len(e))+e
    f=f'/data/data/{P}/files/datastore/owntv_settings.preferences_pb'; sh(f'am force-stop {P}'); time.sleep(1); o=sh(f'stat -c %U:%G {f}')
    b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
from feat import var
def opened(v): store('live_keys','OK=GUIDE'); flag('guide_show_empty'); full(); time.sleep(4); key(23,wait=8); say(v,'focus',str(dec26.focused())[:160])
def held(v,what,k,secs):
    # The main thread's own processor time beside the clock's: the picture beneath takes its share of the two cores.
    a=threads(); Y.fresh0(); hold(k,secs); r=Y.rows_(); b=threads(); u=[(x['SyncQueued']-x['HandleInputStart'])/1e6 for x in r if x['HandleInputStart']>0]; d=[(x['FrameCompleted']-x['IntendedVsync'])/1e6 for x in r]; n=gfx()['drawn']
    if not u: say('no frames',what); return
    u.sort(); Y.put(v,S,'удержание: гид '+what,**{'кадров':n,'главный поток дольше 32 мс, %':round(100*sum(x>32 for x in u)/len(u),1),'главный поток, худший, мс':round(u[-1]),'главный поток, середина, мс':round(u[len(u)//2],1),'процессор главного потока, мс на кадр':round((b['main']-a['main'])/max(1,n),1),'кадр целиком дольше 32 мс, %':round(100*sum(x>32 for x in d)/len(d),1),'кадр целиком, худший, мс':round(max(d))})
def laps(v):
    opened(v); ROUND==0 and snap(f'{v}-0-open')
    for i in range(LAPS):
        n=lambda s:ROUND==0 and i==0 and snap(f'{v}-{s}')
        held(v,'вниз',DOWN,4); n('1-down'); held(v,'вверх',UP,4); held(v,'вправо',RIGHT,4); n('2-right'); held(v,'вниз внутри строки',DOWN,3); n('3-down-in-row'); held(v,'влево',LEFT,4); n('4-left')
        if i==0: Y.answer(v,S,'гид: шаг вниз',lambda:Y.one_(DOWN),1); Y.answer(v,S,'гид: шаг вправо',lambda:Y.one_(RIGHT),1)
        key(4,wait=3); key(23,wait=6)
    Y.idle(v,S,'гид'); crash(v)
def prof(v):
    import skorprof; M=skorprof.names(v); opened(v); hold(DOWN,3)
    skorprof.prof(v,M,v+' guide down',lambda:hold(DOWN,6)); skorprof.prof(v,M,v+' guide right',lambda:hold(RIGHT,6)); skorprof.prof(v,M,v+' guide left',lambda:hold(LEFT,4)); snap(f'{v}-prof'); key(4,wait=2)
def look(v):
    # The same places in every language and letter size: open, a few rows down, inside a row.
    for w,l,f in (('ru','ru',1.0),('ru130','ru',1.3),('ar','ar',1.0),('ar130','ar',1.3)):
        sh(f'settings put system font_scale {f}'); dec26.lang(l); opened(v); snap(f'{v}-{w}-open'); key(20,20,20,wait=.6); time.sleep(2); snap(f'{v}-{w}-down'); key(21 if l=='ar' else 22,wait=1); key(22,wait=.6); time.sleep(5); snap(f'{v}-{w}-in')
        sh('input keyevent --longpress 23'); time.sleep(2); snap(f'{v}-{w}-menu'); key(4,wait=2); say(v,w,'focus back',str(dec26.focused())[:160]); key(4,wait=2)
    crash(v)
if __name__=='__main__':
    still(False); OLD=NAMES[0]; NAMES=NAMES[ROUND%len(NAMES):]+NAMES[:ROUND%len(NAMES)]; Y.wizard(OLD); obnova.base()
    for v in NAMES:
        say(v,adb('install','-r','-d',f'a/{v}.apk')); obnova.back(); Y.dex('speed-profile'); part(lambda:{'hold':laps,'prof':prof,'look':look}[KIND](v))
