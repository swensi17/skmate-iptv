# Ряды медиатеки телефона: отступы и плоский вид.
import sys; sys.path.insert(0,'.github/stend')
from obsh import *
def over():
    """Плейлист поставлен прежней сборкой, новая ложится сверху."""
    r=adb('install','-r','-g','apk/vse.apk',t=280); print('сверху',r[-60:])
    if b'Success' not in r: sys.exit('новая сборка не встала')
ready(); put('apk/do.apk'); bring('http://10.0.2.2:8000/pl.m3u'); over()
def rows(tag):
    begin(); nav(1); time.sleep(22); 
    for i in range(7): shot(f'{tag}-{i}'); swipe(1750,650,700); time.sleep(2.5)
def edges(): names('медиатека'); print([(s[:30],b) for s,b,_,_ in nodes()])
look('FULL'); part(rows,'polnyi')
keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode','DARK')); part(rows,'polnyi-tyomnyi')
look('LIGHT'); part(rows,'lyogkiy')
