# The first channel after an installation, over and over: how long until its picture moves, and the whole journal.
import os,subprocess,sys,time,numpy as np,cv2
import tour
from tour import *
LOG=open(OUT+'/first.txt','w',encoding='utf8')
def say(*a): print(*a,flush=True); print(*a,file=LOG,flush=True)
def pic(): return cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
def fonts(): return sh(f'ls -la /data/data/{P}/app_vlc/.cache/fontconfig 2>&1 | tail -n +2').replace('\n',' ; ')
def watch(name):
    # OK on the channel, OK again for the full screen, then a look every second or so
    key(20,wait=.5); t0=time.time(); key(23,wait=.2); key(23,wait=.2); last=None; moved=None; n=0
    while time.time()-t0<100:
        i=pic(); t=time.time()-t0
        if i is None: continue
        g=i[60:-60:4,::4].astype(int); colour=float((g.max(2)-g.min(2)).mean()); d=0 if last is None else float(np.abs(g-last).mean()); last=g; n+=1
        if n<=4 or n%8==0: cv2.imwrite(f'{OUT}/{name}-{int(t):03d}.jpg',cv2.resize(i,(640,360)),[1,70])
        if colour>60 and d>.4: moved=t; break
        time.sleep(.7)
    say(name,'moves after',moved and round(moved,1),'s; colour',round(colour)); 
    if moved is None: cv2.imwrite(f'{OUT}/{name}-stuck.jpg',i)
    open(f'{OUT}/{name}.log','w',encoding='utf8').write(adb('logcat','-d',out=True).decode('utf8','ignore'))
def once(i,rest):
    sh(f'pm clear {P}'); adb('logcat','-c'); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(14)
    w=subprocess.run(['python3','.github/tv/drive.py','http://10.0.2.2:8000/rich.m3u'],capture_output=True,text=True); still(True)
    say(f'-- {i} rest {rest} walk {w.returncode}; fonts:',fonts())
    if rest is not None: time.sleep(rest); sh(f'am force-stop {P}'); say('stopped; fonts:',fonts()); adb('logcat','-c'); start()
    watch(f'{i:02d}-rest{rest}'); say('fonts:',fonts())
for i,rest in enumerate([0,45,0,5,15,45,None,0,30,45,None,5]):
    try: once(i,rest)
    except Exception as e: say('failed',i,repr(e))
