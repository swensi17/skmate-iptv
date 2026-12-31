# Память: 10 минут листания, замер после уборки каждый круг. Каналы, медиатека и фильм по кругу.
from obsh import *
kto=sys.argv[1]; ready(); put(f'apk/{kto}.apk'); 
def run():
    if not bring('http://10.0.2.2:8000/big.m3u',240): return
    time.sleep(8); begin(); note(kto=kto,chto='память',minuta=0,**mem()); a=time.time(); i=0
    while time.time()-a<620:
        i+=1; nav(0); time.sleep(1.2)
        for _ in range(10): swipe(1800,500,120); time.sleep(.35)
        for _ in range(10): swipe(500,1800,120); time.sleep(.35)
        nav(1); time.sleep(6 if i==1 else 2)
        for _ in range(6): swipe(1700,700,200); time.sleep(.5)
        for _ in range(7): swipe(700,1700,200); time.sleep(.5)
        F=films()
        if F: hit(F[i%len(F)][1]); time.sleep(3); key(BACK,1.5)
        nav(0); time.sleep(2); note(kto=kto,chto='память',minuta=round((time.time()-a)/60,1),krug=i,**mem())
    shot('konec'); print('кругов',i)
part(run)
