# Every shape of the picture on both engines, live and in a film, a 4:3 video on a 16:9 screen. python3 format.py <apk>
import sys
APK=sys.argv[1]; sys.argv[1:]=['tv',APK]
from slab import *
import plavno,dec26
FAIL=[]; ENG=os.environ.get('ENG','EXO_ONLY,MPV_ONLY').split(',')
def chk(ok,what,*a): say('PASS' if ok else 'FAIL',what,*a); ok or FAIL.append(what)
U='http://10.0.2.2:8000/'
WANT={'FIT':(1440,1080),'FILL':(1728,1080),'SCALE_135':(1920,1080),'STRETCH':(1920,1080),'ORIGINAL':(960,720),'FORCE_16_9':(1920,1080),'FORCE_4_3':(1440,1080),'FORCE_239':(1920,803)}
def media():
    sh_=lambda c:subprocess.run(c,shell=True,cwd='w',check=True)
    # A white field with a cross: whatever is not black is the picture.
    src="-f lavfi -i color=c=0xC0C0C0:size=%s:rate=25 -f lavfi -i sine=440"
    sh_('ffmpeg -y -loglevel error '+src%'960x720'+' -t 1800 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 25 -bf 0 -c:a aac -f mpegts long.ts')
    sh_('ffmpeg -y -loglevel error '+src%'960x720'+' -t 900 -c:v libx264 -preset ultrafast -pix_fmt yuv420p -g 25 -c:a aac -movflags +faststart film.mp4')
    open('w/vse.m3u','w',encoding='utf8').write('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Общие",Первый канал {i}\n{U}live/{i}.ts' for i in range(1,9)]+[f'#EXTINF:-1 group-title="Фильмы",{t}\n{U}movie/{i}.mp4' for i,t in enumerate(('Остров проклятых (2010)','Сквозь снег (2013)','Олдбой (2003)','Т-34 (2018)','Ведьма (2015)','Начало (2010)'),1)])+'\n')
def picture(name):
    img=cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1); cv2.imwrite(f'out/z-{name}.jpg',cv2.resize(img,(640,360)),[1,80]); m=img.min(axis=2)>90
    c=np.where(m.mean(axis=0)>.5)[0]; r=np.where(m.mean(axis=1)>.4)[0]
    return (int(c[-1]-c[0]+1),int(r[-1]-r[0]+1)) if len(c) and len(r) else (0,0)
def is_(name,want):
    for k in range(4):
        time.sleep(6); got=picture(name)
        if all(abs(a-b)<=8 for a,b in zip(got,want)): break
    chk(all(abs(a-b)<=8 for a,b in zip(got,want)),name,'picture',got,'wanted',want); return got
def live(e):
    store('live_engine',e)
    for z,w in WANT.items(): store('default_zoom',z); full(); is_(f'live-{e}-{z}',w)
    say('engine',e,sh("logcat -d | grep -acE 'mpv|MPV'"),sh("logcat -d | grep -acE 'ExoPlayer|MediaCodec'"))
def film_(e):
    store('vod_engine',e)
    for n,(z,w) in enumerate(WANT.items()):
        # The playlist's own film, by the link the TV's home row opens: the library plays from its own sources only.
        store('default_zoom',z); say('link',sh(f"am start -a android.intent.action.VIEW -d 'owntv://play/movie?itemId=1' {P}")[-160:]); time.sleep(14)
        q=spot('^(Смотреть|Воспроизвести|Продолжить|Сначала|С начала)',10,1); q and touch(q); n==0 and snap(f'film-{e}')
        time.sleep(4); is_(f'film-{e}-{z}',w)
def kept():
    # Chosen in the player it is this channel's own; the next one has the usual shape, and coming back brings it again.
    store('live_engine',ENG[0]); store('default_zoom','FIT'); store('live_keys','OK=ASPECT,UP=ASPECT,RIGHT=ASPECT'); full(); time.sleep(8); q=None
    for n,k in enumerate((23,19,22,23)):
        key(k,wait=3); snap(f'shapes-{n}'); say('asked by',k,names_()[:200]); q=spot('2[.,]39',10,1)
        if q: break
    if not q: chk(False,'2.39 is in the list'); return
    touch(q); time.sleep(3); key(4,wait=2) if re.search('2[.,]39',names_()) else None
    is_('kept-chosen',WANT['FORCE_239']); key(167,wait=6); is_('kept-next-channel',WANT['FIT']); key(166,wait=6); is_('kept-back',WANT['FORCE_239'])
    full(); is_('kept-after-restart',WANT['FORCE_239'])
if __name__=='__main__':
    media(); still(False); sh("settings put global policy_control 'immersive.full=*'; settings put secure immersive_mode_confirmations confirmed"); setup(APK) if False else None
    say(adb('install','-g',f'a/{APK}.apk')); os.system('. .github/tv/tvpref.sh >/dev/null 2>&1'); dec26.fresh(U+'vse.m3u'); dec26.see('^(Ваши каналы|Все каналы)[|]',200); time.sleep(20); say('in',names_()[:300])
    for e in ENG: part(lambda:live(e))
    for e in ENG: part(lambda:film_(e))
    part(kept); crash('format'); say('FAILED',len(FAIL),FAIL); sys.exit(1 if FAIL else 0)
