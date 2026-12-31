# Было и стало на одном эмуляторе: до, после, после, до. Перед каждым кругом чистая установка.
from obsh import *
ready()
def round_(kto):
    put(f'apk/{kto}.apk',compiled=True); 
    if not bring('http://10.0.2.2:8000/pl.m3u'): return
    time.sleep(8)
    for _ in range(3): note(kto=kto,chto='запуск',vsego=cold()); time.sleep(5)
    begin(); m=menus(); c=[b for s,b,_,_ in nodes() if s=='Категории']
    def again(b):
        def f(): hit(b); time.sleep(1); key(BACK,1)
        return f
    def roll(): swipe(1600,700); time.sleep(.8); swipe(700,1600); time.sleep(.8)
    if m: frames(kto,'лист',again(m[0]))
    if c: frames(kto,'страница',again(c[0]))
    frames(kto,'список',roll)
    if m: hit(m[0]); time.sleep(1.2); frames(kto,'лист под пальцем',lambda:(swipe(1300,1450,500),time.sleep(.8))); key(BACK,1)
    if tap('Первый',after=6,must=False):
        def away():
            key(BACK,1.2); N=[b for s,b,_,_ in nodes() if s.startswith('Первый')]
            if N: hit(N[-1]); time.sleep(1.2)
        frames(kto,'плеер вниз и обратно',away,2); key(BACK,1.5)
        frames(kto,'полоса под пальцем',lambda:(sh('input swipe 450 1930 600 1930 700'),time.sleep(.8)))
    begin(); nav(1); time.sleep(16); frames(kto,'медиатека',roll)
    swipe(700,1700); time.sleep(1); swipe(700,1700); time.sleep(1.5); F=films()
    if F: frames(kto,'фильм',lambda:(hit(F[0][1]),time.sleep(2.5),key(BACK,1.5)))
    else: names('нет фильмов')
for i,k in enumerate(('do','posle','posle','do')):
    print('=== круг',i+1,k); part(round_,k)
