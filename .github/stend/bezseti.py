# Загрузка, ошибки и без сети. svetlyi или tyomnyi.
from obsh import *
def net(on): sh('svc wifi '+('enable' if on else 'disable')+'; svc data '+('enable' if on else 'disable')); time.sleep(8 if on else 4)
ready(); put('apk/posle.apk')
if sys.argv[1]=='tyomnyi': keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode','DARK'))
def lists():
    mode('PHONE'); start(18); tap('Принять',wait=40)
    for name,url,wait in (('oshibka-pleylista','http://10.0.2.2:8000/bad.m3u',8),):
        tap('Добавить плейлист',wait=20); tap('Ссылка на плейлист'); tap('#edit'); sh(f'input text {url}'); time.sleep(1); key(BACK); time.sleep(1); tap('Начать импорт',after=wait); shot(name); names(name)
def good():
    adb('shell','pm','clear',P); 
    if sys.argv[1]=='tyomnyi': keep('files/datastore/owntv_settings.preferences_pb',pref('theme_mode','DARK'))
    mode('PHONE'); start(18); tap('Принять',wait=40); tap('Добавить плейлист',wait=20); tap('Ссылка на плейлист'); tap('#edit'); sh('input text http://10.0.2.2:8000/slow.m3u'); time.sleep(1); key(BACK); time.sleep(1)
    tap('Начать импорт',after=3); shot('import-idyot'); names('импорт идёт'); see('Меню',60); tap('Позже',wait=3,must=False); time.sleep(5)
def broken():
    begin(); tap('Второй сломанный',after=2); shot('pleer-gruzitsya')
    for i in range(8):
        time.sleep(9); T=' '.join(s for s,_,_,_ in nodes())
        if 'Повторить' in T or 'Не удалось' in T: print('ошибка видна через',(i+1)*10,'с'); break
    shot('pleer-oshibka'); names('плеер: ошибка'); key(BACK,2); print('список',len(menus()))
def cut():
    begin(); tap('Первый',after=8); say('с сетью'); net(False); time.sleep(25); print('пинг',sh('ping -c1 -W2 10.0.2.2')[-90:].strip()); shot('pleer-bez-seti'); names('плеер без сети'); say('без сети'); net(True); time.sleep(25); shot('pleer-set-vernulas'); say('сеть вернулась')
def loading():
    begin(); nav(1); time.sleep(.4); shot('mediateka-gruzitsya'); names('медиатека грузится')
def offline():
    net(False); begin(); shot('kanaly-bez-seti'); print('список без сети',len(menus())); nav(1); time.sleep(.5); shot('mediateka-bez-seti-srazu'); time.sleep(15); shot('mediateka-bez-seti'); names('медиатека без сети')
    F=films()
    if F: hit(F[0][1]); time.sleep(6); shot('film-bez-seti'); names('фильм без сети')
    net(True); begin(); nav(1); time.sleep(14); shot('mediateka-set-vernulas'); names('сеть вернулась')
def empty():
    sh(f'pm clear {P}'); mode('PHONE'); net(False); start(18); tap('Принять',wait=30); shot('pusto-bez-seti'); names('пусто'); net(True)
for f in (lists,good,loading,broken,cut,offline,empty): part(f)
