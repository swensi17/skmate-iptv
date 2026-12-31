# Каналы стенда: эфир идёт по часам сервера от первого открытия; каналы odin* пускают одно подключение, второе получает 403 и 10 с отказов.
import http.server as H, os, time, socket, select, re, threading
f=lambda *n:b''.join(open(f'srv/{x}.ts','rb').read() for x in n)
LONG=f('long'); NAZ=f('a','a','a','a'); DOR=f('p1','p2','p3','p4')
KAN={'odinnazad':NAZ,'odindor':DOR,'odinpozdno':DOR,'odinobryv':LONG,'arhiv':LONG,'zapis':NAZ,'pauza':NAZ,'vlcnazad':NAZ,'progrev':LONG}
DOL=NAZ[:len(NAZ)//4]*10; KAN=dict(pstyk=DOL,pnazad=DOL,pdor=DOR+DOR,pauza=DOL,progrev=LONG,pzapis=DOL,arhiv=LONG)
SEK={k:(420 if v is LONG else 600 if v is DOL else 480 if k=='pdor' else 240) for k,v in KAN.items()}
T0,OTKR,ZAN,BLOK={},{},{},{}; Z=threading.Lock()
say=lambda *a:print(f'{time.time():.2f}',*a,flush=True)
def closed(c):
    try: return bool(select.select([c],[],[],0)[0]) and c.recv(1,socket.MSG_PEEK)==b''
    except OSError: return True
def epg():
    t=lambda s:time.strftime('%Y%m%d%H%M%S +0000',time.gmtime(s)); n=int(time.time())//1800*1800
    return ('<?xml version="1.0" encoding="UTF-8"?><tv><channel id="arhiv"><display-name>Канал arhiv</display-name></channel>'+''.join(f'<programme channel="arhiv" start="{t(n+i*1800)}" stop="{t(n+i*1800+1800)}"><title lang="ru">Передача {i+60}</title><desc>Стенд.</desc></programme>' for i in range(-40,12))+'</tv>').encode()
class S(H.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def whole(s,b,t):
        n=len(b); m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or ''); a=int(m[1]) if m else 0; z=min(int(m[2]) if m and m[2] else n-1,n-1)
        s.send_response(206 if m else 200); s.send_header('Content-Type',t); s.send_header('Accept-Ranges','bytes'); s.send_header('Content-Length',str(z-a+1))
        if m: s.send_header('Content-Range',f'bytes {a}-{z}/{n}')
        s.end_headers()
        try: s.wfile.write(b[a:z+1])
        except OSError: pass
    def do_GET(s):
        p=s.path.split('?')[0]; t=time.time()
        if p.endswith('pl.m3u'):
            A=' tvg-id="arhiv" catchup="default" catchup-days="3" catchup-source="http://10.0.2.2:8000/arh/arhiv.ts?utc={utc}&end={utcend}"'
            return s.whole('\n'.join(['#EXTM3U x-tvg-url="http://10.0.2.2:8000/epg.xml"']+[f'#EXTINF:-1{A if k=="arhiv" else ""} group-title="Группа",Канал {k}\nhttp://10.0.2.2:8000/live/{k}.ts' for k in KAN]+['#EXTINF:-1 group-title="Фильмы",Фильм стенда 2020\nhttp://10.0.2.2:8000/movie/1.mp4']).encode(),'audio/x-mpegurl')
        if p.endswith('epg.xml'): say('телегид'); return s.whole(epg(),'application/xml')
        if p.startswith('/arh/'): say('архив',s.path,s.headers.get('Range')); return s.whole(LONG,'video/mp2t')
        if p.startswith('/movie/'): say('фильм',s.headers.get('Range')); return s.whole(open('srv/v.mp4','rb').read(),'video/mp4')
        k=p.rsplit('/',1)[-1].split('.')[0]
        if not p.startswith('/live/') or k not in KAN: s.send_error(404); return
        d=KAN[k]; rate=len(d)/SEK[k]; n=OTKR[k]=OTKR.get(k,0)+1; t0=T0.setdefault(k,t); odin=k.startswith('odin'); me={'c':s.connection,'z':None}
        if odin:
            with Z:
                w=ZAN.get(k); otk=''
                if t<BLOK.get(k,0): otk='блок'
                elif w:
                    if w['z'] is None and closed(w['c']): w['z']=t
                    if w['z'] is None: otk='старое ещё открыто'
                    elif k=='odinpozdno' and t-w['z']<.7: otk=f'старое закрыто {t-w["z"]:.2f} с назад'
                    if otk: BLOK[k]=t+10
                if not otk: ZAN[k]=me
            if otk: say('ОТКАЗ',k,'раз',n,otk); s.send_error(403); return
        say('открыт',k,'раз',n,f'место {t-t0:.1f}', f'после закрытия {t-w["z"]:.2f}' if odin and w and w['z'] else '')
        s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers()
        start=pos=int((time.time()-t0)*rate)//188*188; begin=time.time()
        try:
            while pos<len(d):
                if closed(s.connection): raise OSError
                if k=='odinobryv' and n==1 and time.time()-begin>40: say('обрыв',k); me['z']=time.time(); return
                do=start+int((time.time()-begin+.8)*rate)//188*188
                if do>pos: s.wfile.write(d[pos:do]); pos=do
                time.sleep(.02)
        except OSError:
            me['z']=me['z'] or time.time(); say('закрыт',k,'раз',n)
H.ThreadingHTTPServer(('',8000),S).serve_forever()
