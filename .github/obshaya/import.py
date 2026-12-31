# Обязательный шаг: первый импорт новой сборкой с нуля и повторное обновление. import.py telefon|tv вид...
import sys; sys.path[:0]=['.github/stend','.github/obshaya']
from obsh import *
import sqlite3, urllib.request
gde,*vidy=sys.argv[1:]; sys.argv=['drive','x','stop']; import drive
A='http://10.0.2.2:8000/imp/'; AP='/sdcard/Download/spisok.m3u'
LINK={'pusto':A+'pusto.m3u','pustoi':A+'pustoi.m3u','ssylka':A+'list.m3u','gz':A+'list.m3u.gz','gzip':A+'ce.m3u','fayl':AP,'avto':A+'list.m3u','derzhit':A+'derzhit.m3u','beskonca':A+'beskonca.m3u','oshibka':A+'oshibka.m3u','potom':A+'potom.m3u','beskonca':A+'beskonca.m3u','beskgz':A+'beskgz.m3u','potomvis':A+'potomvis.m3u'}
BAD=[]; GZ={}
def ver(n): urllib.request.urlopen(f'http://127.0.0.1:8000/ver?{n}').read()
def sboy(x=''): urllib.request.urlopen(f'http://127.0.0.1:8000/sboy?{x}').read(); print('сервер рвёт:',x or 'ничего')
def base():
    """Что лежит в базе: имена каналов, число фильмов, сериалов и серий."""
    D=f'/data/data/{P}/databases/'; f=[x for x in sh(f'ls {D}').split() if re.fullmatch(r'\w+\.db',x) and 'owntv' in x] or ['owntv.db']
    for s in ('','-wal','-shm'):
        if os.path.exists('b.db'+s): os.remove('b.db'+s)
        d=adb('exec-out',f'cat {D}{f[0]}{s} 2>/dev/null')
        if d: open('b.db'+s,'wb').write(d)
    try:
        c=sqlite3.connect('b.db'); q=lambda t: c.execute(t).fetchall()
        r=dict(kanaly=sorted(x[0] for x in q('select name from channels')),filmy=q('select count(*) from movies')[0][0],serialy=q('select count(*) from series')[0][0],oshibka=[x[0] for x in q('select lastSyncAt from sources')]); c.close(); return r
    except Exception as e: return dict(kanaly=[],beda=repr(e))
WAS=[f'Канал {i}' for i in range(1,7)]; NEW=sorted([f'Канал {i}' for i in (1,2,4,5,6)]+['Канал новый','Канал второй новый'])
def check(tag,want,sec=60):
    end=time.time()+sec; b={}
    while time.time()<end:
        b=base()
        if b['kanaly']==want and b.get('filmy')==3 and b.get('serialy')==1: break
        time.sleep(3)
    ok=b['kanaly']==want and b.get('filmy')==3 and (b.get('serialy')==1)
    print('ВЕРНО' if ok else '!!! НЕВЕРНО',tag,json.dumps(b,ensure_ascii=False)); shot(tag)
    if not ok: BAD.append(tag); names(tag)
    return ok
def field(word,text):
    for s,b,c,_ in nodes():
        if word.lower() in s.lower(): hit(b); break
    time.sleep(1); sh(f'input text {text}'); time.sleep(1)
def push():
    open('spisok.m3u','wb').write(urllib.request.urlopen('http://127.0.0.1:8000/imp/list.m3u').read()); sh(f'mkdir -p {AP.rsplit("/",1)[0]}'); adb('push','spisok.m3u',AP)
    sh(f'appops set {P} MANAGE_EXTERNAL_STORAGE allow') if gde=='tv' else (sh(f'am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{AP}'), time.sleep(3))
def telefon(v):
    mode('PHONE'); start(18); tap('Принять',wait=40); tap('Добавить плейлист',wait=25)
    if v=='fayl':
        tap('Локальный файл',after=5); shot('vybor-fayla')
        if not tap('spisok.m3u',wait=6,must=False,exact=True): tap('Show roots',wait=5); tap('Downloads',wait=5,after=3); tap('spisok.m3u',wait=8,exact=True)
        time.sleep(4)
    elif v in('xtream','sboy','dalshe'):
        tap('Xtream',after=2)
        for i,t in enumerate((A+'x','user','pass')):
            E=[b for s,b,c,_ in nodes() if 'EditText' in c]
            if len(E)>i: hit(E[i]); time.sleep(1); sh(f'input text {t}'); time.sleep(1); key(BACK,1)
    else: tap('Ссылка на плейлист'); tap('#edit'); sh(f'input text {LINK[v]}'); time.sleep(1); key(BACK,1)
    shot('forma-'+v)
    if not tap('Начать импорт',after=4): swipe(1700,700); tap('Начать импорт',after=4)
def tv(v):
    mode('TV'); start(18); drive.still(False)
    if v not in('xtream','sboy','dalshe'): sys.argv=['drive','x']; print('дошёл',drive.walk(LINK[v])); return
    sys.argv=['drive','x','stop']; print('форма',drive.walk('Начать импорт')); tap('Xtream',exact=True,after=2,must=False)
    E=lambda: [(x,b) for x,b,c,_ in nodes() if 'EditText' in c]
    for i,t in enumerate((A+'x','user','pass')):
        for how in (1,0,2):
            N=E()
            if len(N)<=i: print('полей',len(N)); break
            if N[i][0]: break
            hit(N[i][1]); time.sleep(1)
            for _ in range(how): key(OK,1)
            sh(f'input text {t}'); time.sleep(1.5); key(66,1)
            if b'mInputShown=true' in adb('shell','dumpsys input_method'): key(BACK,1)
    shot('forma-xtream'); names('форма xtream'); tap('Начать импорт',after=10)
    if v in('sboy','dalshe'): return
    sys.argv=['drive','x']; print('дошёл',drive.walk('Начать импорт'))
def again():
    """Повторное обновление рукой, как у зрителя."""
    if gde=='telefon':
        begin(); nav(4); time.sleep(3); tap('Плейлисты',after=3); shot('pleylisty')
        N=[b for s,b,_,_ in nodes() if re.search(r'M3U / M3U8|^Xtream',s)] or [b for s,b,_,_ in nodes() if 'spisok' in s.lower()]
        if N: hit(N[0]); time.sleep(2)
        return tap('Обновить сейчас',after=3)
    # Меню сбоку: влево до упора, вниз до профиля, над ним Настройки.
    start(16); [key(LEFT,1.2) for _ in range(4)]; [key(DOWN,.4) for _ in range(9)]; key(UP,.8); shot('menyu'); names('меню'); key(OK,4)
    if not any('Плейлисты' in x for x,_,_,_ in nodes()): shot('ne-nastroyki'); names('не настройки')
    for _ in range(14):
        if any('Плейлисты' in x for x,_,_,_ in nodes()): break
        key(DOWN,.5)
    tap('Плейлисты',after=3); shot('pleylisty'); names('плейлисты')
    N=[b for x,b,_,_ in nodes() if re.search(r'^\d+ плейлист',x)]
    if N: hit(N[0]); time.sleep(3); shot('spisok'); names('список')
    see=lambda: any('Повторная синхронизация' in x for x,_,_,_ in nodes())
    if not see():
        N=[b for x,b,_,_ in nodes() if re.search(r'10\.0\.2\.2|spisok|M3U|Xtream|канал',x) and b[0]>900 and b[1]>150]
        if N: hit(N[0]); time.sleep(2)
        if not see(): key(OK,2)
    ok=tap('Повторная синхронизация',after=2); shot('vybor-obnovleniya'); names('выбор обновления')
    tap('синхронизировать сейчас',after=3); return ok
def said(tag,wait=25,word='Не удалось'):
    """Отказ назван словами, а не молчанием."""
    end=time.time()+wait; T=[]
    while time.time()<end:
        T=[s for s,_,_,_ in nodes()]
        if any(word in s for s in T): break
        time.sleep(1)
    print('на экране',tag,T[:14]); shot(tag); return any(word in s for s in T)
def one(v,kto='vse'):
    print(f'===== {gde}: {v}'); ver(1); sh(f'pm clear {P}'); adb('uninstall',P); r=adb('install','-g',f'apk/{kto}.apk',t=280); print('установка с нуля',kto,r[-40:])
    if v=='fayl': push()
    sboy('get_live_streams,get_series' if v in('sboy','dalshe') else '')
    (telefon if gde=='telefon' else tv)(v)
    if v=='sboy' and gde=='telefon':
        # Телефон сначала берёт одни каналы: не пришли они, значит, не пришло ничего.
        ok=said('prervalas',120,'Загрузка прервалась'); b=base(); good=ok and not b['kanaly']; print('ВЕРНО' if good else '!!! НЕВЕРНО','первый импорт с обрывом',b)
        if not good: BAD.append('sboy-stroka')
        sboy(); tap('Повторить',after=3); tap('Начать импорт',after=6)
        if not check('sboy-posle-povtora',WAS): return
        ver(2); sboy('get_vod_streams,get_series'); again(); ok=said('sboy-obnovlenie',60,'Не загрузилось'); check('sboy-prezhnie-na-meste',NEW)
        if not ok: BAD.append('sboy-obnovlenie-stroka')
        sboy(); return
    if v in('sboy','dalshe'):
        ok=said('ne-zagruzilos',120,'Не загрузилось'); b=base(); T=[s for s,_,_,_ in nodes()]; knopka=any('Повторить' in s for s in T)
        good=ok and knopka and not b['kanaly'] and b['filmy']==3; print('ВЕРНО' if good else '!!! НЕВЕРНО','первый импорт с обрывом: строка',ok,'кнопка',knopka,b)
        if not good: BAD.append('sboy-stroka')
        time.sleep(20); T=[s for s,_,_,_ in nodes()]; stoit=any('Не загрузилось' in s for s in T); print('ВЕРНО' if stoit else '!!! НЕВЕРНО','страница стоит через 20 с'); shot('stoit')
        if not stoit: BAD.append(v+'-ne-stoit')
        if v=='dalshe':
            tap('Продолжить',exact=True,after=8); names('после Продолжить'); shot('dalshe'); T=[s for s,_,_,_ in nodes()]; b=base(); good=not any('Всё готово' in s for s in T) and b['filmy']==3 and not b['kanaly']; print('ВЕРНО' if good else '!!! НЕВЕРНО','продолжил без раздела',b)
            if not good: BAD.append('dalshe')
            tap('Больше не напоминать',wait=6,must=False); sboy(); again(); check('dalshe-obnovlenie',WAS); return
        sboy(); tap('Повторить',after=3); time.sleep(6); shot('posle-povtora'); names('после повтора')
        if gde=='tv': sys.argv=['drive','x']; print('дошёл',drive.walk('Начать импорт'))
        if not check('sboy-posle-povtora',WAS): return
        # Обновление: каналы пришли новые, фильмы и сериалы оборвались и остались.
        ver(2); sboy('get_vod_streams,get_series'); again(); ok=said('sboy-obnovlenie',120,'Не загрузилось'); print('строка при обновлении',ok); check('sboy-prezhnie-na-meste',NEW)
        if not ok: BAD.append('sboy-obnovlenie-stroka')
        sboy(); return
    if v=='pustoi':
        ok=said('pustoi',60,'пустой плейлист'); b=base(); print('ВЕРНО' if ok and not b['kanaly'] else '!!! НЕВЕРНО','пустой список при первом импорте',b)
        if not ok or b['kanaly']: BAD.append('pustoi')
        return
    if v=='oshibka':
        ok=said('oshibka'); b=base(); print('ВЕРНО' if ok and not b['kanaly'] else '!!! НЕВЕРНО','страница ошибки вместо плейлиста',b)
        if not ok or b['kanaly']: BAD.append('oshibka')
        return
    if v=='beskonca':
        # Известный случай: соединение открыто, длина не названа. Как на ba3582e9: понятный отказ и пустая база. Хуже нельзя.
        ok=said(f'beskonca-{kto}',45); b=base(); good=ok and not b['kanaly'] or b['kanaly']==WAS
        print('ИЗВЕСТНЫЙ СЛУЧАЙ, как прежде' if good else '!!! ХУЖЕ ПРЕЖНЕГО',kto,b); 
        if not good: BAD.append('beskonca-'+kto)
        return
    if v=='beskgz':
        a=time.time(); 
        while time.time()-a<60:
            b=base(); T=[s for s,_,_,_ in nodes()]
            if b['kanaly'] or any('Не удалось' in s for s in T): break
            time.sleep(1)
        GZ[kto]=(len(b['kanaly']),round(time.time()-a)); time.sleep(3); b=base(); print('gz без длины',kto,'каналов и секунд',GZ[kto],b); shot('beskgz-'+kto); names('beskgz '+kto); print('\n'.join(lines()))
        if len(GZ)==2 and (GZ['vse'][0]<GZ['do'][0] or GZ['vse'][1]>GZ['do'][1]+10): print('!!! ХУЖЕ ПРЕЖНЕГО',GZ); BAD.append('beskgz')
        return
    a=time.time(); good=check(f'pervyi-{v}-{kto}',WAS); print('каналы в базе через',round(time.time()-a),'с после нажатия'); open(f'out/log-pervyi-{v}-{kto}-{n[0]}.txt','wb').write(adb('logcat','-d')); print('\n'.join(l[:200] for l in adb('logcat','-d').decode('utf8','ignore').splitlines() if re.search('SyncManager|XtreamSync|guardStep|CatalogSync|SourceRepository',l)) if v=='xtream' else '')
    if not good: return
    if v=='potomvis':
        ver(4); again(); time.sleep(35); shot('potomvis'); names('обновление, соединение висит'); print('\n'.join(lines())); check('potomvis-kanaly-na-meste',WAS,10); ver(2); again(); check('potomvis-snova-spisok',NEW); return
    if v=='pusto':
        ver(5); again(); ok=said('pusto-obnovlenie',40,'пустой плейлист'); print('строка о пустом',ok); check('pusto-kanaly-na-meste',WAS,10)
        if not ok: BAD.append('pusto-stroka')
        ver(2); again(); check('pusto-snova-spisok',NEW); return
    if v=='potom':
        ver(3); again(); said('potom-stranitsa',20); check('potom-kanaly-na-meste',WAS,10); ver(2); again(); check('potom-snova-spisok',NEW); return
    if v=='avto': return auto()
    if kto=='do': return
    ver(2)
    if v=='fayl' and gde=='tv': push()
    # Телефон держит у себя копию выбранного файла: повторное обновление читает её же.
    adb('logcat','-c'); again(); time.sleep(8 if v=='fayl' else 0); check(f'povtor-{v}',WAS if v=='fayl' and gde=='telefon' else NEW)
def lines(): return [l[:170] for l in adb('logcat','-d').decode('utf8','ignore').splitlines() if re.search(r'M3U file unchanged|M3U phase|checkAutoRefresh playlist|SyncManager',l)]
def auto():
    """Само при запуске: тот же файл и изменившийся. Ждёт зрителя две с половиной минуты."""
    sh(f'am force-stop {P}'); keep('files/datastore/owntv_settings.preferences_pb',pref('playlist_auto_refresh','{"1":"STARTUP"}'))
    for n,want in ((1,WAS),(2,NEW)):
        ver(n); adb('logcat','-c'); start(20); end=time.time()+240
        while time.time()<end and not any('unchanged' in l or 'Result' in l for l in lines()): time.sleep(8)
        print('\n'.join(lines())); check(f'avto-{n}',want,40)
ready(); 
if gde=='tv': sh('settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0; settings put secure show_ime_with_hard_keyboard 0')
for v in vidy:
    print('--- случай',v)
    if ':' in v: part(one,*v.split(':'))
    else: part(one,v)
print('ИТОГ',gde,vidy,'НЕВЕРНО: '+', '.join(BAD) if BAD else 'всё верно'); open('out/itog','w').write('bad' if BAD else 'ok')
