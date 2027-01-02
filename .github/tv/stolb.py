# What the columns cost: the cursor on the switch, coming down to a channel, lying there while its line runs, and after it stopped. python3 stolb.py <old>,<new>
import sys
APKS=sys.argv[1]; sys.argv[1:]=['tv',APKS]
from slab import *
from plavno import flag
from dec26 import focused
from puzyr import reach
NAMES=APKS.split(','); TURNS=int(os.environ.get('TURNS','2'))
def still_(v,n): say('cursor',v,n,focused()[:90]); step(v,n,lambda:None,2.5)
def go(v,r):
    say(v,adb('install','-r','-d',f'a/{v}.apk')); dex('speed-profile')
    for look,name in (('Колонки','columns'),('Список','list')):
        view(0); flag('player_panel_columns',look=='Колонки'); store('live_view','LIST'); begin(); time.sleep(16); key(20,wait=1)
        if not reach(look): continue
        time.sleep(3); still_(v,f'{name}: cursor on the switch')
        # The same channel in the same look on both versions: first as it is reached by the remote, then left alone.
        step(v,f'{name}: down to the channel',lambda:taps([DOWN],.1),2.5); still_(v,f'{name}: lies on the channel'); r==0 and snap(f'{v}-{name}-channel')
        time.sleep(40); still_(v,f'{name}: lies there 45 s later')
    # The change itself, and what follows it.
    view(0); flag('player_panel_columns',False); store('live_view','LIST'); begin(); time.sleep(16); key(20,wait=1)
    if reach('Колонки'):
        step(v,'picked columns',lambda:taps([OK],.1),2.5); still_(v,'picked columns, the next 2.5 s'); r==0 and snap(f'{v}-picked'); time.sleep(40); still_(v,'picked columns, 45 s later')
    crash(v)
if __name__=='__main__':
    still(False); setup(NAMES[0])
    for r in range(TURNS):
        for v in NAMES[r%2:]+NAMES[:r%2]: part(lambda:go(v,r))
