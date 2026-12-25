# Full screen to the small window, over and over: is the picture there, does it move, and the whole journal of a black one.
from feat import *
import feat
LOG=feat.LOG
def pic():
    for _ in range(3):
        i=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
        if i is not None: return i
def col(a): a=a[::3,::3].astype(int); return float((a.max(2)-a.min(2)).mean())
def state(i):
    # the list on the left is light, the small window is at the bottom right
    side=i[330:1000:4,30:330:4]; lst=float(side.min(2).mean())>150; return 'list' if lst else 'full',col(i[840:990,1450:1840]),col(i[150:900,200:1700])
def until(want,secs):
    t=time.time()
    while time.time()-t<secs:
        i=pic(); s=state(i)
        if want(s): return time.time()-t,i,s
        time.sleep(.4)
    return None,i,s
def look(name,secs=25):
    # from the key to the first colours in the small window, then whether it moves
    t0=time.time(); seen=None; notes=[]; k=0
    while time.time()-t0<secs:
        i=pic(); t=time.time()-t0; s=state(i); k+=1
        if k<=2 or int(t)%6==0: cv2.imwrite(f'{OUT}/{name}-{int(t):02d}.jpg',cv2.resize(i,(640,360)),[1,75])
        notes.append(f'{t:.1f}:{s[0]}:{s[1]:.0f}')
        if s[0]=='list' and s[1]>40: seen=t; break
        time.sleep(.5)
    move=None
    if seen is not None: a=pic(); time.sleep(1); b=pic(); move=float(np.abs(a[840:990,1450:1840].astype(int)-b[840:990,1450:1840]).mean())
    good=seen is not None and move>.3; say('>>',name,'picture after',seen and round(seen,1),'moves',move and round(move,2),'OK' if good else 'BLACK or still',' '.join(notes[-6:]))
    if not good: cv2.imwrite(f'{OUT}/{name}-bad.jpg',pic()); 
    return good
def log(name): open(f'{OUT}/{name}.log','w',encoding='utf8').write('\n'.join(l for l in adb('logcat','-d',out=True).decode('utf8','ignore').split('\n') if re.search('OwnTV|VLC|vout|Surface|MediaCodec|ACodec|CCodec|FATAL',l))[-400000:])
def once(n,first,watch):
    adb('logcat','-c'); start(); time.sleep(6); key(20,wait=1) if first else None
    key(23,wait=1); a,i,s=until(lambda s:s[0]=='full' and s[2]>40,4)
    if a is None: key(23,wait=1); a,i,s=until(lambda s:s[0]=='full' and s[2]>40,40)
    if a is None: cv2.imwrite(f'{OUT}/{n:02d}-nofull.jpg',i); say(n,'no full screen picture',s); log(f'{n:02d}-nofull'); return
    time.sleep(watch); say('--',n,'watched',watch); g=True
    for k in range(4):
        key(23,wait=0); g=look(f'{n:02d}-{k}'); 
        if not g: log(f'{n:02d}-{k}-bad'); break
        # back to the full screen through the same row
        key(23,wait=1); a,i,s=until(lambda s:s[0]=='full' and s[2]>40,20)
        if a is None: cv2.imwrite(f'{OUT}/{n:02d}-{k}-back.jpg',i); say('   not back in full screen',s); log(f'{n:02d}-{k}-back'); break
        say('   full screen again after',round(a,1)); time.sleep(watch)
still(True); sh('wm size 1920x1080; wm density 285'); zoom(112); store('live_keys','OK=MINI_PLAYER')
for n in range(16):
    try: once(n,n%2,[0,0,1,3,8,15][n%6])
    except Exception as e: say('stopped',n,repr(e))
open(OUT+'/bad.txt','w').write('\n'.join(bad))
