# QR through several addresses and the update without GitHub's API, on a TV whose network closes them.
import base64,hashlib,json,socket,urllib.request
from dec26 import *
import dec26
D=f'/data/data/{P}'; qr=cv2.QRCodeDetector()
def own(path): o=sh(f'stat -c %u:%g {D}'); sh(f'chown {o} {path}; restorecon {path}')
def picture(): return cv2.imdecode(np.frombuffer(adb('exec-out','screencap -p',out=True),np.uint8),1)
def code(want,secs,t):
    while time.time()-t<secs:
        i=picture(); s=''
        try: s=qr.detectAndDecode(i)[0]
        except cv2.error: pass
        if s and re.search(want,s): return s,time.time()-t
    return '',secs
def hosts(*names): sh("grep -v closed /system/etc/hosts > /data/local/tmp/h; "+"; ".join(f"echo '127.0.0.1 {n} # closed' >> /data/local/tmp/h" for n in names)+("; " if names else "")+"cat /data/local/tmp/h > /system/etc/hosts"); say('closed',names,sh('grep -c closed /system/etc/hosts'))
def drop(on,where): sh(f'iptables -{"I" if on else "D"} OUTPUT {where} -j DROP')
def wizard(pat):
    for i in range(40):
        r=dump()
        if r is None: key(23,wait=3); continue
        n=find(r,pat)
        if n is not None: return n
        for p in ORDER:
            if re.search('Вручную|Ввести',p): continue
            n=find(r,p,24)
            if n is not None: tap(n); break
        else: key(20)
    say('lost at',texts(dump())[:300])
def phone():
    first=sorted({a[4][0] for a in socket.getaddrinfo('nutrokstore.xyz',443,socket.AF_INET)}); say('first address',len(first)); sh('ip6tables -P OUTPUT DROP')
    ways=json.dumps([{'id':'1','base':'nutrokstore.xyz/skmate/tv/pair'},{'id':'2','base':'10.0.2.2:8443/pair'}]).replace('"','&quot;')
    put('phone_relay_ways',f'<string name="list">{ways}</string>')
    for a in first: drop(True,'-d '+a)
    start(); n=wizard('^Удалённо'); 
    if n is None: ok('phone: the row is there',False); snap('ph-lost'); return
    b=box(n); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); t=time.time(); s,took=code('skmate',40,t)
    if not s: key(23); t=time.time(); s,took=code('skmate',40,t)
    snap('ph-second'); say('QR',re.sub('k=.*','k=…',s),f'{took:.1f} s'); ok('phone: the first address is silent, the second gives the code',bool(re.search(r'\?c=654321&s=2#k=',s)),f'{took:.1f} s'); ok('phone: it takes seconds',took<8,f'{took:.1f}')
    # every address silent, a new code asked for
    drop(True,'-p tcp --dport 8443'); n=find(dump(),'^Новый код'); b=box(n) if n is not None else [0,0,0,0]; sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); t=time.time(); s2,took=code(r'http://(10|192|fe|\[)',60,t)
    if not s2: key(23); t=time.time(); s2,took=code(r'http://(10|192)',60,t)
    r=snap('ph-own'); say('QR',s2,f'{took:.1f} s'); ok('phone: all silent, the window over the own Wi-Fi comes in seconds',bool(s2) and took<9,f'{took:.1f}'); ok('phone: it says so','Wi-Fi' in texts(r))
    drop(False,'-p tcp --dport 8443'); t=time.time(); s,took=code('skmate',90,t); snap('ph-back'); ok('phone: the code comes once an address answers',bool(s),f'{took:.1f}')
    if not s: return
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
    k=base64.urlsafe_b64decode(s.split('#k=')[1]+'='); e=lambda x: base64.urlsafe_b64encode(x).decode().rstrip('='); nonce=os.urandom(12)
    box_=AESGCM(k).encrypt(nonce,json.dumps({'kind':'m3u','url':'http://10.0.2.2:8000/only.m3u','name':'С телефона'}).encode(),b'skmate-pair-v1:654321')
    open('w/b.tmp','w').write(json.dumps({'kind':'enc','n':e(nonce),'b':e(box_)})); os.rename('w/b.tmp','w/box.json'); time.sleep(20); r=snap('ph-form'); ok('phone: the playlist sent there is in the form','only.m3u' in texts(r) or 'С телефона' in texts(r),texts(r)[:300])
def digest(where):
    # Android 7 has no sha256sum: the file is hashed here
    import hashlib
    f=sh('ls '+where+' 2>/dev/null').split('\n')[0].strip()
    if not f: return ''
    adb('pull',f,'got.apk'); return hashlib.sha256(open('got.apk','rb').read()).hexdigest() if os.path.exists('got.apk') else ''
def update():
    hosts('api.github.com'); sh(f'rm -f {D}/files/update-answer.json {D}/cache/releases.*'); sh('logcat -c'); start(); a=see('Доступно обновление',60); r=snap('up-card'); ok('update: found without the API',bool(a) and '2.9.21' in texts(r),a)
    f=sh(f'cat {D}/files/update-answer.json'); say('kept',re.sub('[0-9a-f]{50}','…',f)[:300])
    press('^Обновить сейчас',10); a=see('^Установить',180); r=snap('up-ready'); ok('update: downloaded and checked against the published sum',bool(a),texts(r)[-300:]); sums=urllib.request.urlopen('https://github.com/swensi17/skmate-iptv/releases/download/v2.9.21/SHA256SUMS.txt').read().decode()
    m=digest(f'{D}/files/updates/*.apk'); ok('update: it is the published file',bool(m) and m+'  SkMate-IPTV-v2.9.21-x86_64.apk' in sums,m[:12])
    hosts('api.github.com','github.com'); at=sh(f'cat {D}/files/update-answer.json')[:40]; start(); a=see('^Установить',60); snap('up-again'); ok('update: the next start asks nobody',bool(a) and sh(f'cat {D}/files/update-answer.json')[:40]==at,a)
def versions():
    hosts('api.github.com'); start(); key(4,wait=2) if see('^Обновить сейчас',6) else None
    # the card of the update already downloaded comes with every start: it goes first, then the menu
    for n in (-2,-2,-3):
        start(); see('^Позже',20); key(4,wait=4); away(n); t=texts(dump() or dump())
        if re.search(SET,t): break
    else: snap('ver-lost'); ok('versions: settings',False,t[:200]); return
    key(*[19]*15,wait=.3)
    for want in ('Общие настройки|Приложение','Другие версии'):
        for i in range(30):
            if re.search(want,title(focused())): break
            key(20,wait=.4)
        key(23,wait=4)
    a=see('^2.9.20',40); r=snap('ver-list'); t=texts(r); ok('versions: the list is read off the pages',bool(a) and '2.9.19' in t,t[:300])
    for i in range(12):
        if title(focused()).startswith('2.9.19'): break
        key(20,wait=.5)
    key(23,wait=4); snap('ver-page'); press('^2. Сохранить версию',20); key(23,wait=3); snap('ver-ask'); say('the system asks',press('^(Разрешить|Allow|ALLOW)[|]*$',8)); a=see('Сохранено в .*2.9.19',150); snap('ver-saved'); m=digest('/sdcard/Download/*2.9.19*.apk')
    sums=urllib.request.urlopen('https://github.com/swensi17/skmate-iptv/releases/download/v2.9.19/SHA256SUMS.txt').read().decode(); m or say('  storage',sh(f'ls -ld /sdcard/Download /storage/emulated/0; df -k /sdcard | tail -1; dumpsys package {P} | grep -E "userId=|EXTERNAL_STORAGE"; U=$(stat -c %u {D}); su $U sh -c "echo a > /sdcard/Download/a.txt; ls -l /sdcard/Download" 2>&1')); ok('versions: the older file is saved and is the published one',bool(m) and m+'  SkMate-IPTV-v2.9.19-x86_64.apk' in sums,a,m[:12])
still(True); zoom(112) if sh(f'ls {D}/files/datastore 2>/dev/null') else None
sh(f'monkey -p {P} -c android.intent.category.LEANBACK_LAUNCHER 1'); time.sleep(20); subprocess.run(['bash','.github/tv/tvpref.sh'],capture_output=True)
say('===== phone'); part(phone)
say('===== update'); hosts('api.github.com','github.com'); part(lambda: fresh('http://10.0.2.2:8000/only.m3u')); part(update); say('===== versions'); part(versions)
c=sh('logcat -d -b crash'); ok('no crash',P not in c,c[:1500] if P in c else ''); say('RESULT failed:',dec26.bad2 or 'none'); sys.exit(1 if dec26.bad2 else 0)
