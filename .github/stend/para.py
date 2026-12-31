# Было и стало на одном эмуляторе: до, после, после, до. Перед каждым кругом чистая установка.
from obsh import *
ready()
def round_(kto):
    put(f'apk/{kto}.apk',compiled=True); 
    if not bring('http://10.0.2.2:8000/pl.m3u'): return
    time.sleep(8)
    for _ in range(3): note(kto=kto,chto='запуск',vsego=cold()); time.sleep(5)
    begin(); m=menus(); c=[b for s,b,_,_ in nodes() if s=='Категории']
    on=lambda b: (lambda: (hit(b),time.sleep(1.3)))
    back=lambda: key(BACK,1.3)
    def roll(): swipe(1600,700); time.sleep(.9); swipe(700,1600); time.sleep(.9)
    if m: frames(kto,'лист',[on(m[0]),back])
    if c: frames(kto,'страница',[on(c[0]),back])
    frames(kto,'список',roll)
    if m:
        # Лист остаётся на месте: тянем чуть вниз, он возвращается.
        hit(m[0]); time.sleep(1.5); frames(kto,'лист под пальцем',lambda:(swipe(1300,1400,600),time.sleep(.9)),4); key(BACK,1.5)
    begin()
    if tap('Первый',after=6):
        def down(): key(BACK,1.5)
        def up():
            N=[b for s,b,_,_ in nodes() if s.startswith('Первый')]
            if N: hit(N[-1]); time.sleep(1.5)
        frames(kto,'плеер вниз и обратно',[down,up],3); key(BACK,1.5)
        frames(kto,'полоса под пальцем',lambda:(sh('input swipe 450 1930 600 1930 700'),time.sleep(.9)))
    kino(kto)
def kino(kto):
    def roll(): swipe(1600,700); time.sleep(.9); swipe(700,1600); time.sleep(.9)
    begin(); nav(1); time.sleep(16); frames(kto,'вход в медиатеку',[lambda:(nav(0),time.sleep(1.5)),lambda:(nav(1),time.sleep(2.5))],4)
    frames(kto,'медиатека',roll)
    swipe(700,1700); time.sleep(1); swipe(700,1700); time.sleep(1.5); F=films()
    if F: frames(kto,'фильм',[lambda:(hit(F[0][1]),time.sleep(2.5)),lambda:key(BACK,1.5)],4)
    else: names('нет фильмов')
def ryadami():
    """Та же новая сборка, медиатека рядами вместо сетки."""
    look('FULL'); kino('posle, полный вид')
for i,k in enumerate(('do','posle','posle','do')):
    print('=== круг',i+1,k); part(round_,k)
    if k=='posle' and i==2: part(ryadami)
