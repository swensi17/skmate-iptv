# Надпись под кругом вместе с быстрым восстановлением. Аргументы: список каналов с длиной, или yazyki.
import sys; sys.path.insert(0,'.github/stend')
from obsh import *
import gzip
def over():
    """Плейлист поставлен прежней сборкой, новая ложится сверху."""
    r=adb('install','-r','-g','apk/vse.apk',t=280); print('сверху',r[-60:])
    if b'Success' not in r: sys.exit('новая сборка не встала')
ready(); put('apk/do.apk'); print('импорт',bring('http://10.0.2.2:8000/pl.m3u')); over()
if not see('Меню',5) and not (begin() or see('Меню',30)): sys.exit('нет каналов')
sh(f'am force-stop {P}'); keep('shared_prefs/live_player.xml',b"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"choice\">SYSTEM</string>\n</map>\n")
def words(): return [(s,b) for s,b,_,_ in nodes() if re.search('не отвечает|интернет|antwortet|تستجيب|Нет сигнала',s)]
def one(k,sec):
    begin(); adb('logcat','-c'); r=S.Popen(['adb','shell',f'screenrecord --size 540x1140 --bit-rate 3000000 --time-limit {sec} /sdcard/z.mp4'])
    t0=time.time(); print(f'=== {k}'); tap(f'Канал {k}',after=0,wait=15); was=None
    while time.time()-t0<sec-4:
        w=words(); a=[s for s,_ in w]
        if a!=was: print(f'  {time.time()-t0:.1f} с надпись',a,[b for _,b in w]); was=a
        if w and not os.path.exists(f'out/est-{k}'): open(f'out/est-{k}','w').close(); shot(k)
        time.sleep(.4)
    r.wait(); time.sleep(1); shot(k+'-konets'); adb('pull','/sdcard/z.mp4',f'out/{k}.mp4'); j=adb('logcat','-d','-v','time').decode('utf8','ignore'); open(f'out/log-{k}.txt','w').write(j)
    # Кадры самой картинки, пять в секунду, серым: разбор потом.
    raw=S.run(['ffmpeg','-loglevel','error','-i',f'out/{k}.mp4','-vf','fps=5,crop=540:420:0:0,scale=270:210,format=gray','-f','rawvideo','-'],capture_output=True).stdout
    open(f'out/{k}.gray.gz','wb').write(gzip.compress(raw)); print('  кадров',len(raw)//(270*210))
    for l in j.splitlines():
        if 'OwnTV-LivePreviewEngine' in l and not re.search(r'decoder:|url=',l): print('   ',l[:200])
def tongue(t):
    sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/owntv_locale.xml')
    keep('shared_prefs/owntv_locale.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"ui_language\">{t}</string>\n</map>\n".encode())
def tongues():
    def go(tag):
        begin(); tap('Канал molchit',after=0,wait=15); end=time.time()+45
        while time.time()<end:
            w=words()
            if w: print(tag,w); break
            time.sleep(1)
        else: print('НЕТ НАДПИСИ',tag)
        shot(tag)
    def corner(tag):
        key(3,3); shot(tag); time.sleep(6); shot(tag+'-2'); print(tag,sh('dumpsys activity activities | grep -iE "pinned" | head -3').strip()[:300])
    for t in ('de','ru','ar'):
        tongue(t); go(t); corner('ugol-'+t)
        sh('settings put system font_scale 1.3; wm density 540'); time.sleep(3); go(t+'-uzkiy-krupno')
        if t=='de': turned(True); time.sleep(2); shot('de-uzkiy-lezha'); turned(False)
        sh('settings put system font_scale 1.0; wm density reset'); time.sleep(3)
    # Планшет: картинка в углу рядом со списком.
    sh('wm size 1600x2560; wm density 320'); time.sleep(4)
    for t in ('de','ar'): tongue(t); go('planshet-'+t); turned(True); time.sleep(14); shot('planshet-lezha-'+t); names('планшет лёжа '+t); turned(False)
if sys.argv[1]=='yazyki': part(tongues)
else:
    for x in sys.argv[1:]: k,s=x.split(':'); part(one,k,int(s))
