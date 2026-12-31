# Каналы стенда: эфир идёт по часам сервера от первого открытия канала, повторное открытие попадает в текущее место.
import http.server as H, os, time
f=lambda *n:b''.join(open(f'srv/{x}.ts','rb').read() for x in n)
LONG=f('long')
KAN={'nazad':f('a','a','a','a'),'vpered':f('a','b','c','d'),'dorozhki':f('p1','p2','p3','p4'),'rovno':LONG,'medlenno':LONG,'obryv':LONG,'dolgo':LONG,'pusto':LONG,'krug':LONG}
SEK={k:(420 if v is LONG else 240) for k,v in KAN.items()}
T0,OTKR={},{}
class S(H.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def do_GET(s):
        p=s.path.split('?')[0]; t=time.time()
        if p.endswith('pl.m3u'):
            b='\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Группа",Канал {k}\nhttp://10.0.2.2:8000/live/{k}.ts' for k in KAN]).encode()
            s.send_response(200); s.send_header('Content-Type','audio/x-mpegurl'); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b); return
        k=p.rsplit('/',1)[-1].split('.')[0]
        if not p.startswith('/live/') or k not in KAN: s.send_error(404); return
        d=KAN[k]; rate=len(d)/SEK[k]; n=OTKR[k]=OTKR.get(k,0)+1; t0=T0.setdefault(k,t); print(f'{t:.2f} открыт {k} раз {n}, место {t-t0:.1f}',flush=True)
        s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers()
        if k=='dolgo': time.sleep(max(0,t0+12-time.time()))
        start=pos=int((time.time()-t0)*rate)//188*188; begin=time.time(); temp=.45 if k=='medlenno' else 1
        try:
            while pos<len(d):
                do=start+int(((time.time()-begin)*temp+.8)*rate)//188*188
                if k=='obryv' and n==1 and time.time()-begin>40: print(f'{time.time():.2f} обрыв {k}',flush=True); return
                if do>pos:
                    pustye=(k=='pusto' and n==1 and time.time()-begin>40) or (k=='krug' and time.time()-begin>8)
                    s.wfile.write((b'\x47\x1f\xff\x10'+b'\xff'*184)*((do-pos)//188) if pustye else d[pos:do]); pos=do
                time.sleep(.02)
        except OSError: print(f'{time.time():.2f} закрыт {k} раз {n}',flush=True)
H.ThreadingHTTPServer(('',8000),S).serve_forever()
