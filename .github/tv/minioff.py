# The mini player and the preview switched off and on again: what the settings say, and what is kept.
from feat import *
import feat
LOG=feat.LOG
def kept(k):
    b=adb('exec-out',f'cat /data/data/{P}/files/datastore/owntv_settings.preferences_pb',out=True); i=b.rfind(k.encode()); return b[i+len(k):i+len(k)+14] if i>=0 else None
def goto(*pats):
    for i in (6,7,5):
        start(); to_rail(i); key(23,wait=4); d=dump()
        if d is not None and find(d,'^Быстрые настройки',10) is not None: break
        snap(f'rail-{i}')
    for p in pats:
        for _ in range(9):
            d=dump(); n=None if d is None else find(d,p,14)
            if n is not None: break
            key(20,20,20,wait=.4)
        if n is None: say('not there',p); return False
        tap(n); time.sleep(1)
    return True
def look(name):
    r=snap(name); t=texts(r); say('>>',name,'| says off:', 'Выключен:' in t,'| size and place shown:', 'РАЗМЕР' in t.upper() and 'ПОЛОЖЕНИЕ' in t.upper(),'| kept',kept('mini_player_style'))
def row(name): r=snap(name); n=[label(x) for x in r.iter('node') if label(x)!='|'] if r is not None else []; i=next((i for i,x in enumerate(n) if x.startswith('Мини-плеер')),-1); say('>> row',name,n[i:i+4])
def switch(tag):
    if not goto('^Настройки плеера','^Мини-плеер[|]'): return
    look(tag+'-open'); key(21,21,wait=.8); key(22,wait=.8); key(23,wait=2); look(tag+'-off'); key(21,wait=.8); key(23,wait=2); look(tag+'-on'); key(4,wait=2); row(tag+'-row')
    key(23,wait=2); look(tag+'-again'); key(21,21,wait=.8); key(22,wait=.8); key(23,wait=2); key(4,wait=2); row(tag+'-row-off'); goto('^Настройки плеера','^Мини-плеер[|]'); look(tag+'-restart-off')
    key(21,21,wait=.8); key(23,wait=2); look(tag+'-restart-on'); goto('^Настройки плеера','^Мини-плеер[|]'); look(tag+'-restart-on2')
def works():
    store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=6); snap('works'); store('live_keys','')
def preview():
    if not goto('^Быстрые настройки'): return
    for i in range(3):
        snap(f'preview-{i}'); say('>> preview',i,kept('live_preview')); d=dump(); tap(find(d,'^Предпросмотр эфира')); time.sleep(1); sh('input keyevent 20; input keyevent 19')
    goto('^Быстрые настройки'); snap('preview-restart'); say('>> preview kept',kept('live_preview'))
still(True); sh('wm size 1920x1080; wm density 285'); zoom(112)
for f in (lambda:switch('mini'),works,preview):
    try: f()
    except Exception as e: say('stopped',repr(e))
open(OUT+'/bad.txt','w').write('\n'.join(bad))
