# The switch of looks before and after: frames while the cursor goes along it and while a look changes, and a film of the bubble. python3 puzyr.py <old>,<new>
import sys
APKS=sys.argv[1]; sys.argv[1:]=['tv',APKS]
from slab import *
import slab,cv2
from plavno import flag,film
from dec26 import focused
NAMES=APKS.split(','); TURNS=int(os.environ.get('TURNS','3')); LOOKS=['Плитки','Список','Колонки','Сетка']
def reach(w):
    for _ in range(9):
        if re.match('(Плитки|Список|Колонки|Сетка)([ /]|$)',focused()): break
        key(19,wait=.5)
    for i in range(18):
        if re.match(w,focused()): return True
        key(22 if i<9 else 21,wait=.6)
    say('FAIL not reached',w,focused()); return False
def crops(name):
    # Every new frame of the switch alone, one under another.
    c=cv2.VideoCapture(f'out/{name}.mp4'); last=None; rows=[]
    while True:
        ok,f=c.read()
        if not ok: break
        h,w=f.shape[:2]; f=f[int(h*.09):int(h*.17),int(w*.1):int(w*.56)]
        if last is None or cv2.absdiff(f,last).max()>40: rows.append(f); last=f
    say('film',name,len(rows),'different frames'); rows and cv2.imwrite(f'out/p-{name}.png',cv2.vconcat(rows[:40]))
def go(v,r):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile'); view(0); flag('player_panel_columns',False); store('live_view','LIST'); begin(); time.sleep(16); key(20,wait=1)
    if not reach('Плитки'): return
    r==0 and snap(f'{v}-switch')
    for _ in range(3): step(v,'cursor over the looks',lambda:taps([RIGHT]*2+[LEFT]*2,.5),1); step(v,'cursor fast',lambda:taps([RIGHT]*2+[LEFT]*2,.06),1)
    if r==0: film(f'{v}-cursor',lambda:taps([RIGHT]*3+[LEFT]*3,.45)); crops(f'{v}-cursor')
    for w in ('Плитки','Список','Колонки','Список','Плитки','Список'):
        if reach(w): step(v,f'look {w}',lambda:taps([OK],.1),2.5)
    for w in ('Сетка','Список'):
        if reach(w): step(v,f'look {w} over screens',lambda:taps([OK],.1),4)
    if r==0 and reach('Сетка'): film(f'{v}-screens',lambda:taps([OK],.1)); crops(f'{v}-screens')
    crash(v)
if __name__=='__main__':
    still(False); setup(NAMES[0])
    for r in range(TURNS):
        for v in NAMES[r%2:]+NAMES[:r%2]: part(lambda:go(v,r))
