# Две резервные копии настоящим приложением: без пароля и с тестовым паролем. Все адреса и имена выдуманы для стенда.
import sys; sys.path[:0]=['.github/stend','.github/obshaya']
from obsh import *
import sqlite3, hashlib
sys.argv=['drive','x']; import drive
A='http://10.0.2.2:8000/imp/'; D=f'/data/data/{P}/databases/owntv.db'; PIN='2468'; PAROL='stend-parol-29'
def pull():
    for s in ('','-wal','-shm'):
        if os.path.exists('k.db'+s): os.remove('k.db'+s)
        d=adb('exec-out',f'cat {D}{s} 2>/dev/null')
        if d: open('k.db'+s,'wb').write(d)
    return sqlite3.connect('k.db')
def edit(f):
    sh(f'am force-stop {P}'); time.sleep(2); c=pull(); f(c); c.commit(); c.execute('pragma wal_checkpoint(truncate)'); c.close()
    own=sh(f'stat -c %u:%g {D}').strip(); adb('push','k.db','/data/local/tmp/k.db'); sh(f'cat /data/local/tmp/k.db > {D}; rm -f {D}-wal {D}-shm; chown {own} {D}; restorecon {D}')
def copy(c,table,**new):
    n=[x[1] for x in c.execute(f'pragma table_info({table})')]; r=dict(zip(n,c.execute(f'select * from {table} order by id limit 1').fetchone())); r.update(new)
    c.execute(f"insert into {table} ({','.join('`'+x+'`' for x in n)}) values ({','.join('?'*len(n))})",[r[x] for x in n])
def bpref(k,v): e=lambda t,b: bytes([t,len(b)])+b; return e(0x0A,e(0x0A,k.encode())+e(0x12,v))
def two(c):
    sol=bytes(range(8)); h=sol.hex()+':'+hashlib.sha256(sol+PIN.encode()).hexdigest()
    c.execute("update profiles set name='Дом'"); copy(c,'profiles',id=2,name='Дача',pinHash=h)
    c.execute("update sources set name='Стенд M3U'"); copy(c,'sources',id=2,name='Стенд Xtream',type='XTREAM',url=A+'x',username='user',password='pass',lastSyncAt=None)
    c.executemany('insert or ignore into profile_source (profileId,sourceId) values (?,?)',[(1,2),(2,1),(2,2)])
def tables(c): return [x[0] for x in c.execute("select name from sqlite_master where type='table'")]
def enter(wait=20):
    start(wait)
    if tap('Дом',exact=True,wait=12,must=False): time.sleep(6)
def favs(c):
    q=lambda t: c.execute(t).fetchall(); now=int(time.time()*1000)
    L1=[x[0] for x in q('select id from channels where sourceId=1 order by id')]; L2=[x[0] for x in q('select id from channels where sourceId=2 order by id')]
    M=[x[0] for x in q('select id from movies order by id')]; S=[x[0] for x in q('select id from series order by id')]; print('основа',len(L1),len(L2),len(M),len(S))
    for p,t,i in [(1,'LIVE',L1[1]),(1,'LIVE',L2[2]),(1,'MOVIE',M[0]),(1,'MOVIE',M[-1]),(1,'SERIES',S[0]),(2,'LIVE',L1[4]),(2,'MOVIE',M[1])]: c.execute('insert into favorites (profileId,mediaType,itemId,addedAt) values (?,?,?,?)',(p,t,i,now))
def settings():
    [key(LEFT,1.2) for _ in range(4)]; [key(DOWN,.4) for _ in range(9)]; key(UP,.8); shot('menyu'); key(OK,4); shot('nastroyki'); names('настройки')
    for _ in range(25):
        N=nodes()
        if any('Резервн' in s for s,_,_,_ in N): break
        key(DOWN,.5)
    tap('Резервн',after=4); shot('razdel'); names('раздел')
    if not any('Сохранить копию на этом' in s for s,_,_,_ in nodes()): key(OK,3); names('раздел ещё раз')
def typed(t):
    for how in (0,1):
        E=[(s,b) for s,b,c,_ in nodes() if 'EditText' in c]
        if not E or E[0][0]: break
        hit(E[0][1]); time.sleep(1)
        for _ in range(how): key(OK,1)
        sh(f'input text {t}'); time.sleep(1.5); key(66,1)
        if b'mInputShown=true' in adb('shell','dumpsys input_method'): key(BACK,1)
def save(parol,name):
    sh('mkdir -p /sdcard/Kopiya; rm -rf /sdcard/Kopiya/*')
    if not tap('Сохранить копию на этом',after=3): return
    names('профили'); tap('Дача',after=2); typed(PIN); shot('pin'); tap('Разблокировать',wait=6,after=2,must=False); shot('profili'); names('профили 2')
    tap('Продолжить',after=2); [key(DOWN,.4) for _ in range(12)]; names('разделы'); tap('Выбрать папку',after=3); names('папки'); shot('papki')
    if not any('Kopiya' in s for s,_,_,_ in nodes()): tap('Внутреннее хранилище',after=2)
    for _ in range(12):
        if any(s=='Kopiya' for s,_,_,_ in nodes()): break
        key(DOWN,.4)
    tap('Kopiya',exact=True,after=2); shot('papka'); tap('Использовать эту папку',after=3)
    if parol: typed(PAROL); shot('parol'); tap('Зашифровать и экспортировать',after=6)
    else: tap('Экспортировать без шифрования',after=6)
    shot('sohraneno'); names('итог'); f=sh('ls /sdcard/Kopiya').split(); print('файлы',f)
    for x in f: d=adb('exec-out',f'cat /sdcard/Kopiya/{x}'); open('out/'+name+os.path.splitext(x)[1],'wb').write(d); print('ФАЙЛ',name,x,len(d),d[:4])
ready(); drive.still(True)
sh('settings put secure show_ime_with_hard_keyboard 0'); adb('install','-g','apk/prod.apk',t=280); sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow')
mode('TV'); start(18); drive.still(False); print('мастер',drive.walk(A+'list.m3u')); time.sleep(5)
edit(two); c=pull(); print('таблицы',tables(c)); c.close()
F='files/datastore/owntv_settings.preferences_pb'
keep(F,pref('playlist_auto_refresh','{"1":"STARTUP","2":"STARTUP"}')+pref('theme_mode','DARK')+bpref('ui_zoom_percent',b'\x18\x6e')+bpref('player_clock',b'\x08\x01'))
enter(); shot('vhod'); end=time.time()+300
while time.time()<end:
    c=pull(); 
    try: n=[c.execute(f'select count(*) from {t} where sourceId=2').fetchone()[0] for t in ('channels','movies','series')]
    except Exception as e: n=[repr(e)]
    c.close(); print('xtream',n)
    if n[0] and n[1] and n[2]: break
    time.sleep(10)
time.sleep(8); edit(favs); enter(); settings(); save(False,'kopiya-bez-parolya'); enter(); settings(); save(True,'kopiya-s-parolem')
c=pull(); print('профили',c.execute('select id,name,pinHash is not null from profiles').fetchall()); print('источники',c.execute('select id,name,type,url,lastSyncAt from sources').fetchall()); print('избранное',c.execute('select profileId,mediaType,count(*) from favorites group by 1,2').fetchall())
print('жив' if sh(f'pidof {P}').strip() else 'НЕ ЗАПУЩЕН')

def restore(name):
    """Чистое приложение, тот же плейлист, копия с паролем обратно."""
    f=os.listdir('out'); print('в out',f); sh(f'pm clear {P}'); sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow; pm grant {P} android.permission.READ_EXTERNAL_STORAGE; pm grant {P} android.permission.WRITE_EXTERNAL_STORAGE'); mode('TV'); start(18); drive.still(False); print('мастер',drive.walk(A+'list.m3u')); time.sleep(5)
    enter(); settings(); names('раздел до восстановления')
    if not tap('Восстановить',after=3,wait=6,must=False): [key(DOWN,.5) for _ in range(6)]; tap('Восстановить',after=3)
    names('выбор файла'); shot('vybor')
    for step in range(14):
        N=nodes(); T=[s for s,_,_,_ in N]; print('шаг',step,T[:40])
        if any('Восстановлен' in s or 'Повторно синхронизируйте' in s for s in T): shot('vosstanovleno'); return True
        if any('Не удалось' in s for s in T): shot('ne-udalos'); return False
        if any('EditText' in c for _,_,c,_ in N): typed(PAROL); shot('parol-nazad'); tap('Восстановить','Продолжить','Разблокировать','Готово',exact=True,after=6); continue
        x=next((s for s in T if not s.startswith('Файлы:') and (re.search(r'\.(own|json)\b',s) or s==FAIL)),None)
        if x: tap(x,exact=True,after=4); continue
        if 'Kopiya' in T: tap('Kopiya',exact=True,after=2); continue
        if 'Память' in T and 'Хранилище' in T: tap('Память',exact=True,after=2); continue
        if any('Внутреннее хранилище' in s for s in T): tap('Внутреннее хранилище',after=2); continue
        if any(s in ('Восстановить','Продолжить') for s in T): [key(DOWN,.3) for _ in range(12)]; tap('Продолжить','Восстановить',exact=True,after=6); continue
        key(DOWN,.5)
    return False
def dolgi(tag):
    c=pull(); q=lambda t:c.execute(t).fetchall(); T=[x[0] for x in q("select name from sqlite_master where type='table'") if 'pending' in x[0].lower()]
    print('ДОЛГИ',tag,{t:q(f'select * from `{t}`')[:6] for t in T},'источники',[tuple(x)[:14] for x in q('select id,name,type,lastSyncAt from sources')],'каналы',q('select sourceId,count(*) from channels group by 1'),'избранное',q('select profileId,mediaType,count(*) from favorites group by 1,2')); c.close()
def sled():
    c=pull(); q=lambda t:c.execute(t).fetchall(); o=(sorted(q('select name,pinHash is not null from profiles')),sorted(q('select name,type,url from sources')),sorted(q('select profileId,mediaType,count(*) from favorites group by 1,2'))); c.close(); return o
L=sh('ls -tr /sdcard/Kopiya').split() or ['-']; FAIL=L[-1]; [sh(f'rm /sdcard/Kopiya/{x}') for x in L[:-1]]; print('возвращаем',FAIL,'из',L); do=sled(); print('ДО',do); ok=restore('x'); time.sleep(40); dolgi('сразу'); posle=sled(); [(start(100),dolgi(f'запуск {k}')) for k in range(3) if sled()[2]!=0 and len(sum([[1]*r[2] for r in sled()[2]],[]))<7]; posle=sled(); print('ПОСЛЕ',posle); print('ВОССТАНОВЛЕНИЕ',ok,'профили',do[0]==posle[0],'источники',do[1]==posle[1],'избранное',do[2]==posle[2]); enter(); shot('posle-vozvrata'); names('после возврата'); print('жив' if sh(f'pidof {P}').strip() else 'НЕ ЗАПУЩЕН')
open('out/log.txt','w',encoding='utf8').write(sh('logcat -d -t 4000'))
assert all(any(x.startswith(n) for x in os.listdir('out')) for n in ('kopiya-bez','kopiya-s')),'копий нет'
open('out/itog','w').write('ok')
