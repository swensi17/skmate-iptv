# Channels that bring their beginning and then nothing to show: how long each stands still before it plays.
import sys,time,numpy as np,cv2
from tour import *
LOG=open(OUT+'/stuck.txt','w',encoding='utf8')
def say(*a): print(*a,flush=True); print(*a,file=LOG,flush=True)
def pic(): return cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
still(True); adb('logcat','-c'); start(); key(20,wait=.5); t0=time.time(); key(23,wait=.2); key(23,wait=.2)
for n,ms in enumerate(range(500,2400,200)):
    if n: t0=time.time(); key(166,wait=.2)
    last=None; run=0; moved=None; k=0
    while time.time()-t0<75:
        i=pic(); t=time.time()-t0
        if i is None: continue
        g=i[120:-200:4,::4].astype(int); d=0 if last is None else float(np.abs(g-last).mean()); last=g; run=run+1 if d>.4 else 0; k+=1
        if k in (4,12): cv2.imwrite(f'{OUT}/stuck-{n}-{int(t):02d}.jpg',cv2.resize(i,(640,360)),[1,75])
        if run>=6 and t>10: moved=t; break
        time.sleep(.7)
    cv2.imwrite(f'{OUT}/stuck-{n}-end.jpg',cv2.resize(i,(640,360)),[1,75]); say(n,'about',ms,'plays after',moved and round(moved,1))
open(f'{OUT}/stuck.log','w',encoding='utf8').write(adb('logcat','-d',out=True).decode('utf8','ignore'))
