# The mini player and the preview switched off and on again: what the settings show, and what is kept.
from feat import *
import feat
LOG=feat.LOG
def kept(k):
    b=adb('exec-out',f'cat /data/data/{P}/files/datastore/owntv_settings.preferences_pb',out=True); i=b.rfind(k.encode()); return bytes(b[i+len(k):i+len(k)+13]) if i>=0 else 'default'
def press(x,y): sh(f'input tap {x} {y}'); time.sleep(2)
def look(name):
    i=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1); cv2.imwrite(f'{OUT}/m-{name}.jpg',cv2.resize(i[60:760,1180:],(740,700)),[1,85]); say('>>',name,'| style',kept('mini_player_style'),'| preview',kept('live_preview'))
def menu(): start(); to_rail(6); key(23,wait=4)
def page(): menu(); press(1418,825)
def editor(): press(1381,654)
OFF=(1725,208); ON=(1356,208)
def switch():
    page(); look('01-row'); editor(); look('02-open'); press(*OFF); look('03-off'); press(*ON); look('04-on'); key(4,wait=2); look('05-row-on')
    editor(); press(*OFF); key(4,wait=2); look('06-row-off'); editor(); look('07-back-off'); page(); look('08-restart-row-off'); editor(); look('09-restart-off')
    press(*ON); look('10-restart-on'); page(); look('11-restart-row-on'); editor(); look('12-restart-on2')
def works():
    store('live_keys','OK=MINI_PLAYER'); full(); key(23,wait=6); snap('works'); store('live_keys','')
def preview():
    menu(); press(1418,202); look('20-preview'); press(1418,186); look('21-preview-off'); press(1418,186); look('22-preview-on'); press(1418,186); menu(); press(1418,202); look('23-preview-restart-off'); press(1418,186); menu(); press(1418,202); look('24-preview-restart-on')
still(True); sh('wm size 1920x1080; wm density 285'); zoom(112)
for f in (switch,works,preview):
    try: f()
    except Exception as e: say('stopped',repr(e))
open(OUT+'/bad.txt','w').write('\n'.join(bad))
