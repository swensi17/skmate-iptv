# Сломанный канал и обрывы: когда зритель видит слова и возвращается ли видео само.
import sys,subprocess; sys.path[:0]=['.github/stend']
from obsh import *
kto=sys.argv[1]; ready(); put(f'apk/{kto}.apk')
WORDS=('Нет интернета','Канал не отвечает','Не удаётся','Повторить','Сигнал','Соединение')
def server(on):
    if on: subprocess.Popen('nohup python3 .github/stend/srv.py >> out/server.txt 2>&1 &',shell=True)
    else: S.run(['pkill','-f','stend/srv.py'])
def net(on): sh('svc wifi '+('enable' if on else 'disable')+'; svc data '+('enable' if on else 'disable'))
def pos(): a=state(); return a[1] if a else None
def watch(sek,tag,back=False):
    """Каждые две-три секунды: что написано на картинке и идёт ли видео. back: ждать, пока видео пойдёт."""
    t0=time.time(); was=None
    while time.time()-t0<sek:
        t=time.time()-t0; T=[s for s,_,_,_ in nodes() if any(w in s for w in WORDS)]; m=re.search(r'state=(?:PlaybackState \{state=)?(?:\w+\()?(\d)',sh('dumpsys media_session')); now=(tuple(T),m and m[1])
        if now!=was: print(f'  {tag} {t:5.0f} с: слова {list(now[0])}, состояние {now[1]}'); was=now; shot(tag+f'-{t:.0f}')
        if back and now[1]=='3' and not T: print(f'ИТОГ {tag}: видео вернулось само через {t:.0f} с'); return
        time.sleep(1)
    if back: print(f'ИТОГ {tag}: само НЕ вернулось за {sek} с')
def log(tag): t=adb('logcat','-d').decode('utf8','ignore'); open(f'out/polnyi-{tag}.txt','w').write(t); print('\n'.join('    '+l[6:150] for l in t.splitlines() if re.search(r'reconnect \d+,|gave up|probe after|play\(\)',l))); alive(tag)
def play(name): begin(); return tap(name,after=.5)
def broken(): play('Второй сломанный'); watch(60,'сломанный'); log('broken')
def server_short(): play('Первый'); time.sleep(12); server(False); watch(45,'канал молчит'); server(True); watch(60,'канал ожил',True); log('server_short')
def server_long(): play('Первый'); time.sleep(12); server(False); watch(200,'канал молчит долго'); server(True); watch(45,'канал ожил поздно',True); log('server_long')
def net_short(): play('Первый'); time.sleep(12); net(False); watch(45,'нет сети'); net(True); watch(60,'сеть вернулась',True); log('net_short')
def net_long(): play('Первый'); time.sleep(12); net(False); watch(200,'нет сети долго'); net(True); watch(60,'сеть вернулась поздно',True); log('net_long')
if bring('http://10.0.2.2:8000/pl.m3u'):
    time.sleep(5)
    for f in (broken,server_short,net_short,server_long,net_long): part(f)
