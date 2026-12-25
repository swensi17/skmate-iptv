# All screens at one size, scale and language after another; every rest is photographed and looked over by cut.py.
import os,re,sys,time,struct,subprocess,numpy as np,cv2
from drive import *
import cut
OUT='out'; os.makedirs(OUT+'/cut',exist_ok=True); bad=[]
def shot(name):
    time.sleep(2.2); r=dump(); img=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
    if img is None: print('no picture',name); return r
    if r is not None:
        f=cut.check(r,img,name,OUT); bad.extend(f)
        for x in f: print('CUT',x,flush=True)
    s=960/max(img.shape[:2]); cv2.imwrite(f'{OUT}/{name}.jpg',cv2.resize(img,None,fx=s,fy=s,interpolation=cv2.INTER_AREA),[1,82]); return r
def boot():
    for _ in range(150):
        if sh('getprop sys.boot_completed')=='1' and sh('service check window').endswith('found'): break
        time.sleep(2)
    time.sleep(12)
def start(): sh(f'am force-stop {P}'); time.sleep(1); sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(14)
def zoom(pct):
    k=b'ui_zoom_percent'; v=b'\x18'+bytes([pct]) if pct<128 else b'\x18'+bytes([pct&127|128,pct>>7])
    e=b'\x0a'+bytes([len(k)])+k+b'\x12'+bytes([len(v)])+v; e=b'\x0a'+bytes([len(e)])+e
    f=f'/data/data/{P}/files/datastore/owntv_settings.preferences_pb'; sh(f'am force-stop {P}'); time.sleep(1)
    o=sh(f'stat -c %U:%G {f}'); b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
def lang(tag):
    d=f'/data/data/{P}/shared_prefs'; sh(f'am force-stop {P}'); o=sh(f'stat -c %U:%G {d}')
    open('l.xml','w').write(f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"ui_language\">{tag}</string>\n</map>\n")
    adb('push','l.xml',d+'/owntv_locale.xml'); sh(f'chown {o} {d}/owntv_locale.xml; chmod 660 {d}/owntv_locale.xml; restorecon {d}/owntv_locale.xml')
def rail(root):
    W=max(box(n)[2] for n in root.iter('node')); best=[]
    for edge in (lambda b:b[2]<W*0.17,lambda b:b[0]>W*0.83):
        c=[n for n in root.iter('node') if n.get('clickable')=='true' and edge(box(n)) and box(n)[3]-box(n)[1]>20]; best=max(best,c,key=len)
    return sorted(best,key=lambda n:box(n)[1])
def open_rail():
    for _ in range(4):
        r=dump(); c=rail(r) if r is not None else []
        if len(c)>=6: return c
        key(22 if RTL else 21)
    return []
def tour(t):
    start(); shot(f'{t}-live'); key(*[20]*9,wait=.4); shot(f'{t}-live-down')
    key(22); shot(f'{t}-side'); key(*[20]*6,wait=.4); shot(f'{t}-side-down'); key(4)
    sh('input keyevent --longpress 23'); shot(f'{t}-menu'); key(*[20]*8,wait=.4); shot(f'{t}-menu-down'); key(4)
    key(23,wait=5); key(23,wait=4); shot(f'{t}-full')
    for n,c in (('ok',23),('left',21),('right',22),('menu',82)):
        key(c); shot(f'{t}-full-{n}'); key(*[20]*7,wait=.4); shot(f'{t}-full-{n}-down'); key(4)
    start(); c=open_rail(); shot(f'{t}-rail'); print(t,'rail',len(c),flush=True)
    for i in range(len(c)):
        if i: start(); c=open_rail()
        if i>=len(c): break
        tap(c[i]); time.sleep(3); shot(f'{t}-s{i}'); key(*[20]*7,wait=.4); shot(f'{t}-s{i}-down'); key(23,wait=2); shot(f'{t}-s{i}-ok'); key(*[20]*6,wait=.4); shot(f'{t}-s{i}-ok-down')
    # the settings: every group, then its foot
    start(); c=open_rail(); gear=[n for n in c if re.search('Ещё|Настро|Mehr|More|Einst|المزيد|الإعداد|കൂടുതൽ|ക്രമീ',label(n)+''.join(label(m) for m in n.iter('node')))]
    if c:
        tap(gear[-1] if gear else c[-1]); time.sleep(3)
        for i in range(12):
            key(23,wait=2); shot(f'{t}-set{i:02d}'); key(*[20]*12,wait=.35); shot(f'{t}-set{i:02d}-down'); key(4); key(20)
# The box's density is 320 for 1080 lines, and there Android says "TV". This emulator says "phone" below 600 dp, so its
# density is a little lower and the app's own zoom makes up for it: the same pixels.
CONF={'a':[('ru1080','1920x1080',285,1.0,'ru',112),('ru1080big','1920x1080',285,1.3,'ru',150)],
 'b':[('de720','1280x720',190,1.0,'de',112),('de720big','1280x720',190,2.0,'de',135)],
 'c':[('ar576','1024x576',152,1.0,'ar',112),('ar1080big','1920x1080',285,1.3,'ar',140)],
 'd':[('ml1080','1920x1080',285,1.3,'ml',112),('ru526','1280x526',139,1.0,'ru',150)]}
RTL=False
if __name__=='__main__':
    still(True)
    for t,size,dens,font,loc,z in CONF[sys.argv[1]]:
        sh(f'wm size {size}; wm density {dens}; settings put system font_scale {font}')
        lang(loc.split('-')[0])
        RTL=loc.startswith('ar'); zoom(z); print('==',t,flush=True)
        try: tour(t)
        except Exception as e: print('stopped',t,repr(e))
        c=sh('logcat -d -b crash'); 
        if P in c: open(f'{OUT}/crash-{t}.txt','w').write(c); print('CRASH',t); sh('logcat -b crash -c')
    open(OUT+'/bad.txt','w').write('\n'.join(bad)); print(len(bad),'cuts')
