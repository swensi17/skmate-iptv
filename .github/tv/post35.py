# Clean pictures at full size with the public playlist: python3 post35.py tv <apk> | phone <apk>.
import sys
from telegid import *
URL='https://nutrokstore.xyz/skmate/playlist.m3u8'
def pic(n):
    for i in range(3):
        b=adb('exec-out','screencap -p',out=True)
        if len(b)>1000: break
    open(f'out/p-{n}.png','wb').write(b); say('PIC',n,'|',names_()[:400])
def tv():
    from tour import zoom
    say('install',adb('install','-g',f'a/{NAMES[0]}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); dec26.fresh(URL); dec26.see('^(Ваши каналы|Все каналы)[|]',240); time.sleep(150); plavno.scale(True)
    sh("settings put global policy_control 'immersive.full=*'"); flag('weather_enabled',False); zoom(112); theme('LIGHT')
    if os.environ.get('SHOTS'): return four(os.environ['SHOTS'].split(','))
    for t in ('LIGHT','DARK'):
        theme(t)
        for w in ('Плитки','Сетка','Список'):
            begin(); time.sleep(12); key(20,wait=1); say('pick',w,pick(w,f'pick-{t}-{w}')); time.sleep(6); pic(f'{t}-{w}-0')
            for i in range(1,5):
                key(*([20]*(3 if w=='Плитки' else 7)),wait=.7); w=='Сетка' or i%2 or key(23,wait=14); time.sleep(6); pic(f'{t}-{w}-{i}')
def four(shots):
    # One look and one theme a picture, the cursor on a channel that plays beside it.
    for s in shots:
        t,w=s.split(':'); theme(t); begin(); time.sleep(12); key(20,wait=1); say('pick',w,pick(w,f'pick-{t}-{w}')); time.sleep(6)
        for i in range(int(os.environ.get('SHOTN','3'))):
            key(*([20]*(int(os.environ.get('STEP','1')) if i else int(os.environ.get('FIRST','2')))),wait=.9)
            if w!='Сетка': key(23,wait=14)
            time.sleep(40 if w=='Колонки' else 8); pic(f'{t}-{w}-{i}')  # the line under the cursor has to stand
def phone():
    say('install',adb('install','-g',f'a/{NAMES[0]}.apk')); sh('settings put system accelerometer_rotation 0; settings put secure immersive_mode_confirmations confirmed'); begin(); time.sleep(8); put('device_mode','<string name="mode">PHONE</string>'); begin(); time.sleep(25)
    for w in ('Принять','Добавить плейлист','Ссылка на плейлист'): press(w,3)
    d=dump(); e=next((n for n in d.iter('node') if 'EditText' in n.get('class','')),None); e is not None and tap(e); sh(f"input text '{URL}'"); time.sleep(2); snap('link'); touch((540,906)); time.sleep(200); plavno.scale(True); snap('begin'); say('begin',names_()[:400])
    put('phone_player','<int name="hide_secs@1" value="20" />'); flag('weather_enabled',False); sh("settings put global sysui_demo_allowed 1")
    import telplayer as tp
    for q in ('360','RT','Deluxe','MMA'):
        begin(); time.sleep(12); 'Позже' in names_() and press('^Позже',2)
        p=spot('^Поиск'); p and touch(p); time.sleep(3); d=dump(); e=next((n for n in d.iter('node') if 'EditText' in n.get('class','')),None) if d is not None else None
        e is not None and tap(e); sh(f'input text {q}'); time.sleep(6); snap(f'search-{q}')
        m=[b for t,b in [(t,b) for t,b,c in tp.nodes()] if q in t and b[1]>400]; say('found',q,m); m and touch(mid_(m[0])); time.sleep(25); tp.raise_(); pic(f'phone-{q}-up')
        if not tp.wide(): tp.turn('Горизонтально')
        time.sleep(8); tp.raise_(); pic(f'phone-{q}-wide'); key(4,wait=3)
if __name__=='__main__': still(False); part(tv if REAL=='tv' else phone); say('done')
