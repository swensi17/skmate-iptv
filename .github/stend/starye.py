# Старый телефон, 10 000 каналов: osnova (список, плеер, поворот, назад), kino (медиатека, фильм), korotko (Android 7).
from obsh import *
what=sys.argv[1]; ready(); put('apk/posle.apk')
def live():
    note(chto='первый запуск',vsego=cold()); 
    if not bring('http://10.0.2.2:8000/big.m3u',240): return
    shot('spisok'); time.sleep(10)
    for _ in range(3): note(chto='запуск, 10 000 каналов',vsego=cold()); time.sleep(6)
def list_():
    begin(); shot('kanaly')
    def fling():
        for _ in range(3): swipe(1800,500,120); time.sleep(.35)
        for _ in range(3): swipe(500,1800,120); time.sleep(.35)
    frames('posle','список 10 000',fling,3)
    m=menus()
    if m: hit(m[0]); time.sleep(1.5); shot('list'); key(BACK,1.2)
    tap('Категории',wait=5,after=1.5,must=False); shot('kategorii'); key(BACK,1.2); print('список виден после Назад',bool(menus()))
def player():
    if not tap('Канал 0',after=8): return
    say('стоя'); shot('pleer'); turned(True); shot('pleer-lezha'); say('на боку'); names('плеер на боку'); turned(False); shot('pleer-snova'); say('снова стоя')
    key(BACK,2); shot('polosa'); names('после Назад'); say('полоса'); print('список',len(menus()))
def turn():
    begin(); 
    for i in range(3): turned(True); turned(False)
    shot('posle-povorotov'); print('список после поворотов',len(menus()))
def hall():
    begin(); nav(1); time.sleep(20); shot('mediateka'); names('медиатека')
    frames('posle','медиатека',lambda:(swipe(1700,700),time.sleep(.7),swipe(700,1700),time.sleep(.7)),3); swipe(700,1700); time.sleep(1.5)
    F=films()
    if F: hit(F[0][1]); time.sleep(8); shot('film'); names('фильм'); turned(True); shot('film-lezha'); turned(False); key(BACK,2); shot('nazad-iz-filma'); print('та же медиатека',bool(films()))
    else: print('НЕТ ФИЛЬМОВ'); names('медиатека без фильмов')
def out():
    begin(); key(BACK,.6); print('первый Назад',bool(sh(f'pidof {P}').strip())); shot('nazad'); key(BACK,2); a=sh('dumpsys activity activities | grep -iE "mResumedActivity|topResumedActivity"'); print('после второго Назад',a.strip()[:160])
part(live)
if what in('osnova','korotko'): part(list_); part(player)
if what=='osnova': part(turn); part(out)
if what in('kino','korotko'): part(hall)
print('память',mem())
