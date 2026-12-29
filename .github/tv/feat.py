# What is new in this build, one thing after another, each photographed.
import tour
from tour import *
LOG=open(OUT+'/feat.txt','w',encoding='utf8')
def say(*a): print(*a,flush=True); print(*a,file=LOG,flush=True)
def texts(r): return ' / '.join(label(n) for n in r.iter('node') if label(n)!='|') if r is not None else '-'
def snap(name): r=shot('f-'+name); say('##',name,'::',texts(r)[:700]); return r
def put(name,xml):
    d=f'/data/data/{P}/shared_prefs'; sh(f'am force-stop {P}'); o=sh(f'stat -c %U:%G {d}'); open('p.xml','w').write("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n"+xml+'\n</map>\n')
    adb('push','p.xml',f'{d}/{name}.xml'); sh(f'chown {o} {d}/{name}.xml; chmod 660 {d}/{name}.xml; restorecon {d}/{name}.xml')
def var(n):
    o=b''
    while n>127: o+=bytes([n&127|128]); n>>=7
    return o+bytes([n])
def store(k,v):
    k=k.encode(); v=b'\x08'+bytes([v]) if isinstance(v,bool) else b'\x18'+var(v) if isinstance(v,int) else b'\x2a'+var(len(v))+v.encode()
    e=b'\x0a'+var(len(k))+k+b'\x12'+var(len(v))+v; e=b'\x0a'+var(len(e))+e
    f=f'/data/data/{P}/files/datastore/owntv_settings.preferences_pb'; sh(f'am force-stop {P}'); time.sleep(1); o=sh(f'stat -c %U:%G {f}')
    b=adb('exec-out',f'cat {f}',out=True); open('z.pb','wb').write(b+e); adb('push','z.pb',f); sh(f'chown {o} {f}; restorecon {f}')
def view(mode=0,rows=0,first=False): put('channel_view',f'<int name="mode" value="{mode}" /><int name="rows" value="{rows}" /><boolean name="programme_first" value="{str(first).lower()}" />')
def on(): sh('dumpsys power >/dev/null'); return P in sh('dumpsys activity activities | grep -E "mResumedActivity|ResumedActivity"')
def full(): start(); key(20,wait=4); key(23,wait=6); key(23,wait=6)
def both(name): full(); key(23,wait=2); snap(name+'-panel'); start(); snap(name+'-list')
def part(f):
    try: f()
    except Exception as e: say('stopped',f.__name__,repr(e))
def lists():
    store('live_keys','OK=CHANNEL_LIST'); view(); both('usual'); view(first=True); both('programme'); view(rows=15); both('rows15')
    view(mode=1); both('compact'); store('font_size_percent',140); view(); both('font140'); view(rows=10,first=True); both('font140-rows10-programme'); store('font_size_percent',100); view()
def back():
    store('live_keys','BACK=CHANNEL_LIST'); full(); snap('back-0'); key(4,wait=2); snap('back-1'); key(4,wait=2); snap('back-2'); key(4,wait=3); snap('back-3'); say('app on screen',on())
    full(); sh('input keyevent --longpress 4'); time.sleep(3); say('after a long Back the app is on screen:',on()); store('live_keys','')
def form(tag):
    for i,p in enumerate(['^Плейлисты и EPG','^Плейлисты[|]']):
        d=dump(); n=None if d is None else find(d,p,20)
        if n is None: say('not found',p); continue
        tap(n); snap(f'{tag}-form-{i}')
    if n is None: return
    # the first press only brings the focus back after a tap, the second opens the row's menu
    n=None
    for i in range(2,4):
        key(23,wait=3); snap(f'{tag}-form-{i}'); d=dump(); n=None if d is None else find(d,'^Изменить|^Редактировать|^Правка',10)
        if n is not None: break
    if n is None: say('no edit button'); return
    tap(n); time.sleep(4); snap(f'{tag}-edit'); key(20,20,20); snap(f'{tag}-edit-down'); time.sleep(8); snap(f'{tag}-edit-later')
def mini():
    # the small player first, then the settings and the form it used to close: from the menu, and right from the channel
    store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=5); snap('mini-on'); to_rail(6); key(23,wait=6); snap('mini-search'); store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=5); to_rail(7); key(23,wait=4); snap('mini-settings'); form('mini')
    for job in ('SETTINGS','PLAYLISTS'):
        store('live_keys','OK='+job); full(); key(23,wait=5); snap('from-'+job.lower()); form('from-'+job.lower())
    # a place beside the settings: the picture stays where it was chosen
    store('mini_player_position','BOTTOM_LEFT'); store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=5); snap('left-on'); to_rail(7); key(23,wait=4); snap('left-settings'); form('left'); store('mini_player_position','BOTTOM_RIGHT')
    store('live_keys','')
def sound():
    store('live_keys','OK=AUDIO'); full(); key(23,wait=3); snap('sound'); key(*[20]*6,wait=.4); snap('sound-down'); store('live_keys','')
if __name__=='__main__':
    still(True); sh('wm size 1920x1080; wm density 285'); zoom(112)
    for f in (lists,back,mini,sound): part(f)
    c=sh('logcat -d -b crash'); say('CRASH' if P in c else 'no crash'); P in c and open(OUT+'/crash.txt','w').write(c)
    open(OUT+'/bad.txt','w').write('\n'.join(bad)); say(len(bad),'cuts',bad)
