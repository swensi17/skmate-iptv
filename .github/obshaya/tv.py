# Логотипы в списке каналов на ТВ: было (do) и стало (vse).
import sys; sys.path[:0]=['.github/stend','.github/obshaya']
from obsh import *
import drive
ready(); sh('settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0; settings put secure show_ime_with_hard_keyboard 0')
for kto in ('do','vse'):
    if kto=='do': put('apk/do.apk'); mode('TV'); start(18); drive.still(False); print('вошёл',drive.walk('http://10.0.2.2:8000/tv.m3u')); time.sleep(12)
    else: print('сверху',adb('install','-r','-g','apk/vse.apk',t=280)[-60:]); sh(f'rm -f /data/data/{P}/files/datastore/owntv_settings.preferences_pb; cp /data/local/tmp/nastr /data/data/{P}/files/datastore/owntv_settings.preferences_pb; chown $(stat -c %u:%g /data/data/{P}) /data/data/{P}/files/datastore/owntv_settings.preferences_pb; restorecon -R /data/data/{P}'); start(20); shot(kto+'-spisok'); names(kto)
    sh(f'am force-stop {P}; rm -rf /data/data/{P}/cache/*'); sh(f'am start -n {P}/tv.own.owntv.MainActivity')
    for i in range(6): time.sleep(2.2); shot(f'{kto}-zapusk-{i}')
    for i in range(3): key(DOWN,.3)
    time.sleep(3); shot(kto+'-vniz'); key(OK,8); shot(kto+'-efir'); key(OK,3); shot(kto+'-panel'); names(kto+' панель'); key(BACK,2)
    sh(f'am force-stop {P}; cp /data/data/{P}/files/datastore/owntv_settings.preferences_pb /data/local/tmp/nastr'); keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode','LIGHT')); start(20); shot(kto+'-svetlaya')
    for _ in range(12): key(DOWN,.12)
    shot(kto+'-listanie'); time.sleep(3); shot(kto+'-nizhe')
    sh(f'am force-stop {P}; rm -rf /data/data/{P}/cache/*; cp /data/local/tmp/nastr /data/data/{P}/files/datastore/owntv_settings.preferences_pb'); keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode','DARK')); start(9)
    for _ in range(9): key(DOWN,.1)
    for i in range(3): shot(f'{kto}-tyomnaya-{i}'); time.sleep(3)
    alive(kto)
