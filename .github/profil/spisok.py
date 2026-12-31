# Прокрутка списка каналов на одном эмуляторе. profil: запись стеков; krugi: сборки по очереди.
import sys; sys.path[:0]=['.github/stend','.github/profil']
from obsh import *; from razbor import razbor
ready(); what=sys.argv[1]; order=sys.argv[2:]
def fling():
    for _ in range(3): swipe(1800,500,120); time.sleep(.45)
    for _ in range(3): swipe(500,1800,120); time.sleep(.45)
def slow():
    swipe(1700,700,600); time.sleep(.8); swipe(700,1700,600); time.sleep(.8)
def round_(kto,n):
    put(f'apk/{kto}.apk',compiled=True)
    if not bring('http://10.0.2.2:8000/big.m3u',240): return
    see('Передача',60); time.sleep(15); begin(15)
    if what=='krugi': frames(kto,'рывок',fling,6); frames(kto,'медленно',slow,6); return
    fling(); fling(); shot('spisok')
    for name,act in (('ryvok',lambda:(fling(),fling(),fling())),('medlenno',lambda:(slow(),slow(),slow(),slow()))):
        print(sh(f'rm -f /data/local/tmp/p.trace; am profile start --sampling 500 {P} /data/local/tmp/p.trace')); time.sleep(1); act(); print(sh(f'am profile stop {P}')); time.sleep(6)
        adb('pull','/data/local/tmp/p.trace',f'out/{name}.trace'); print('=====',name,kto); 
        with open(f'out/profil-{name}-{kto}.txt','w',encoding='utf8') as f: razbor(f'out/{name}.trace',lambda s:(f.write(s+'\n'),print(s)))
for i,k in enumerate(order): print('=== круг',i+1,k); part(round_,k,i)
