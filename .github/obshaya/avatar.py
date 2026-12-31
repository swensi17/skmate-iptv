# Окно аватара и страница профилей: играет один раз и встаёт, на лёгком виде стоит сразу.
import sys; sys.path[:0]=['.github/stend','.github/obshaya']
from obsh import *
sys.argv=['drive','x']; import drive
BAD=[]
def count(tag,sec=8):
    sh(f'dumpsys gfxinfo {P} reset'); time.sleep(sec); g=sh(f'dumpsys gfxinfo {P}'); m=re.search(r'Total frames rendered: (\d+)',g); k=int(m[1]) if m else -1; print('КАДРЫ',tag,k,'за',sec,'с'); return k
def ok(what,good,*a):
    print('ВЕРНО' if good else '!!! НЕВЕРНО',what,*a)
    if not good: BAD.append(what)
def k(tag): return [key(LEFT,1) for _ in range(4)]+[key(DOWN,.4) for _ in range(9)] and shot(tag)
ready(); put('apk/vse.apk'); mode('TV'); start(18); print('вошёл',drive.walk('http://10.0.2.2:8000/pl.m3u')); time.sleep(8); sh('settings put global animator_duration_scale 1; settings put global transition_animation_scale 1; settings put global window_animation_scale 1')
for look in ('FULL','LIGHT'):
    sh(f'am force-stop {P}; rm -f /data/data/{P}/shared_prefs/look.xml'); keep('shared_prefs/look.xml',f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"interface_look\">{look}</string>\n</map>\n".encode())
    for what,press in (('okno',lambda: sh('input keyevent --longpress 23')),('profili',lambda: key(OK,0))):
        start(18); tap('Больше не напоминать',wait=3,must=False); k(f'{look}-{what}-menu'); press(); time.sleep(1.5); T=[s for s,_,_,_ in nodes()]; shot(f'{look}-{what}'); print('на экране',look,what,T[:14])
        key(RIGHT,0); a=count(f'{look} {what} сразу',5); time.sleep(3); b=count(f'{look} {what} потом',8); shot(f'{look}-{what}-stoit')
        ok(f'{look} {what} открылось',not any('Все каналы'==s for s in T),T[:5]); ok(f'{look} {what} стоит через 8 с',b<10,b)
        if look=='LIGHT': ok(f'{look} {what} без движения сразу',a<40,a)
        alive(look+what)
print('ИТОГ аватар',BAD or 'всё верно'); open('out/itog','w').write('bad' if BAD else 'ok')
