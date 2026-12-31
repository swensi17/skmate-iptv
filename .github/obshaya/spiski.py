# Список на 20 000 каналов: удержание вниз и вверх, открытие панели. spiski.py do vse  (порядок сборок)
import sys; sys.path[:0]=['.github/stend','.github/obshaya']
from obsh import *
poryadok=sys.argv[1:]; sys.argv=['drive','x']; import drive
def hold(code,sec):
    sh(f'for e in /dev/input/event*; do sendevent $e 1 {code} 1; sendevent $e 0 0 0; done; sleep {sec}; for e in /dev/input/event*; do sendevent $e 1 {code} 0; sendevent $e 0 0 0; done'); time.sleep(1)
def where(): return [s for s,_,_,f in nodes() if f][:2]
ready(); sh('settings put global animator_duration_scale 1; settings put secure show_ime_with_hard_keyboard 0')
for kto in poryadok:
    try:
        put(f'apk/{kto}.apk',compiled=True); mode('TV'); start(18); print('вошёл',kto,drive.walk('http://10.0.2.2:8000/bolshoi.m3u')); time.sleep(20)
        start(25); tap('Больше не напоминать',wait=3,must=False); key(DOWN,1); key(DOWN,1); shot(kto+'-spisok'); a=where(); hold(108,4); b=where(); print('удержание',kto,a,'->',b)
        frames(kto,'список вниз',lambda: hold(108,4),4); frames(kto,'список вверх',lambda: hold(103,4),4)
        key(OK,6); key(OK,8); shot(kto+'-efir'); print('память в эфире',kto,mem())
        key(LEFT,3); shot(kto+'-panel'); names(kto+' панель'); key(BACK,2)
        def otkryt(): key(LEFT,2.5); key(BACK,1.5)
        frames(kto,'панель открыть',otkryt,5)
        key(LEFT,3); a=where(); hold(108,4); print('панель удержание',kto,a,'->',where()); frames(kto,'панель вниз',lambda: hold(108,4),4); frames(kto,'панель вверх',lambda: hold(103,4),4); shot(kto+'-panel-posle')
    except Exception as e: print('СБОЙ',kto,repr(e)[:300])
    alive(kto)
