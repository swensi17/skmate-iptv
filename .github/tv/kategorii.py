# The categories over the channels: open only while the cursor is in them or in the menu. python3 kategorii.py <apk>; SEED, BURSTS, LOAD=busy loops on the box.
import random,sys
APK=sys.argv[1]; sys.argv[1:]=['tv',APK]
from slab import *
import dec26
L,R,U,D_,O,B='L','R','U','D','O','B'; CODE={L:LEFT,R:RIGHT,U:UP,D_:DOWN,O:OK,B:158}
rnd=random.Random(int(os.environ.get('SEED','1'))); N=int(os.environ.get('BURSTS','60')); LOAD=int(os.environ.get('LOAD','2')); BAD=[]; SEEN=collections.Counter()
def send(seq):
    # (key, held for, rest after), in one process: as fast as a hand with the remote.
    sh(''.join(f'sendevent {D} 1 {CODE[k]} 1; sendevent {D} 0 0 0; sleep {h}; sendevent {D} 1 {CODE[k]} 0; sendevent {D} 0 0 0; sleep {g}; ' for k,h,g in seq))
def where():
    d=None
    for _ in range(4):
        d=dump()
        if d is not None: break
    if d is None: return '?',False,''
    up=any((n.get('text') or '')=='Категории' and box(n)[0]<700 for n in d.iter('node')); f=[n for n in d.iter('node') if n.get('focused')=='true']
    w='none'; t=texts(d)
    if f:
        b=box(f[-1]); w='menu' if b[2]<=100 else 'panel' if 78<=b[0]<=110 and b[2]-b[0]>300 and up else 'list' if b[0]<60 and b[2]-b[0]>150 else f'other {b}'
    return w,up,t
def check(name,seq):
    send(seq); time.sleep(2.2); w,up,t=where(); SEEN[(w.split(' ')[0],up)]+=1
    if up and w not in('panel','menu','?'):
        time.sleep(2); w2,up2,t=where()
        if up2 and w2 not in('panel','menu','?'):
            snap(f'visit-{len(BAD)}'); say('STUCK',name,w2,''.join(f'{k}{h}/{g} ' for k,h,g in seq)); r=[]
            for k in (R,B): send([(k,.05,1.5)]); r.append((k,*where()[:2]))
            say('  after right and back',r); BAD.append(name); home(); return False
    return True
def home():
    begin(); time.sleep(12)
    for i in range(4):
        w,up,t=where()
        if w=='list' and not up: return
        send([(R,.05,.5)] if w in('menu','panel') else [(D_,.05,.5)])
def quiet():
    # Back to the list for the next burst.
    for i in range(6):
        w,up,t=where()
        if w=='list' and not up: return True
        if P not in sh("dumpsys activity activities | grep -m1 -E 'ResumedActivity'"): home(); return True
        send([(R,.05,.8)] if w in('menu','panel') else [(D_,.05,.6)] if w.startswith('other') and i<2 else [(B,.05,1)])
    home(); return False
def sets(name):
    fixed=[[(L,.04,.03),(R,.04,.03)]*3,[(L,.04,.03)]*2,[(L,.04,.03)]*3+[(R,.04,.03)]*2,[(L,.04,.02),(D_,.04,.02),(D_,.04,.02)],[(L,.04,.02),(R,.04,.02)],[(L,.04,.02),(U,.04,.02)],[(L,.8,.05)],[(L,1.6,.05)],[(L,1.2,.02),(R,1.2,.05)],
      [(L,.04,.6),(R,.04,.05),(L,.04,.05)],[(L,.04,.02),(B,.04,.05)],[(L,.04,.7),(B,.04,.05),(L,.04,.05)],[(L,.04,.7),(L,.04,.5),(B,.04,.05)],[(L,.04,.7),(L,.04,.05),(R,.04,.05),(R,.04,.05)],[(D_,1.5,.02),(L,.04,.02),(D_,.04,.02)],[(L,.04,.8),(D_,.04,.1),(D_,.04,.7),(R,.04,.05),(L,.04,.03)],
      [(L,.04,.9),(D_,.04,.05),(O,.04,.03),(L,.04,.05)],[(L,.04,.9),(O,1.0,1.0),(B,.04,.4)],[(L,.04,.9),(D_,.04,.1),(D_,.04,.1),(D_,.04,.1),(D_,.04,.1),(O,1.0,1.0),(B,.04,.1)],[(L,.04,.9),(D_,.04,.1),(D_,.04,.1),(D_,.04,.1),(D_,.04,.1),(O,1.0,1.0),(B,.04,.1),(L,.04,.05)]]
    for i,s in enumerate(fixed): check(f'{name} set {i}',s); quiet()
    for i in range(N):
        s=[(rnd.choice([L,L,L,R,R,R,D_,U,D_,B] if i%3 else [L,L,R,R]),rnd.choice([.03,.05,.05,.5]),rnd.choice([.02,.05,.1,.3])) for _ in range(rnd.randint(2,9))]
        check(f'{name} burst {i}',s); quiet()
def full_and_back(name):
    for i in range(3):
        for s in ([(O,.05,5),(O,.05,6),(B,.05,.05),(L,.05,.03)],[(O,.05,5),(O,.05,6),(B,.05,.4),(L,.05,.03),(R,.05,.03),(L,.05,.03)],[(O,.05,5),(O,.05,6),(L,.05,1),(L,.05,1),(B,.05,.5),(B,.05,.5),(B,.05,.5)]): check(f'{name} full {i}',s); quiet()
def page_and_back(name):
    # From the open categories to the menu, a page of it, and back to the channels.
    for n in (1,2,3,4,5): check(f'{name} page {n}',[(L,.05,1),(L,.05,1)]+[(D_,.05,.25)]*n+[(O,.05,4),(B,.05,1.2),(B,.05,1.2),(R,.05,.6)]); quiet()
def look(pat):
    for _ in range(3):
        d=dump(); n=None if d is None else find(d,pat,20)
        if n is not None: tap(n); time.sleep(4); send([(D_,.05,.8)]*2); break
    w=where(); say('look',pat,w[:2]); snap('look-'+re.sub(r'\W','',pat)); return n is not None
if __name__=='__main__':
    still(False); setup(APK); dec26.still if False else None; snap('begin'); home()
    LOAD and sh(''.join('(while :; do :; done) >/dev/null 2>&1 & ' for _ in range(LOAD)))
    for pat in os.environ.get('LOOKS','^Список|Список$;Плитки$;Колонки$').split(';'):
        part(lambda:(look(pat),quiet(),sets(pat.strip('^$').split('|')[0]),full_and_back(pat),page_and_back(pat)))
    say('LANDED',{f'{a} {"up" if b else ""}':n for (a,b),n in SEEN.items()}); crash('kategorii'); SEEN[('panel',True)]+SEEN[('menu',True)] or BAD.append('the panel never opened: the keys do not go through'); say('FAILED',len(BAD),BAD); sys.exit(1 if BAD else 0)
