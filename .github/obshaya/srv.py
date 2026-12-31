# Каналы с бедами эфира. Время канала идёт по часам сервера от первого открытия.
import http.server as H, time, threading, select, socket
f=lambda n: open(f'srv/{n}.ts','rb').read()
DOLGO=f('dolgo'); RATE=len(DOLGO)/420; NUL=(b'\x47\x1f\xff\x10'+b'\xff'*184)
W='dolgo'
KAN={'skachok':[('a',30),('b',30),('c',30),('a',30),('b',30)],'nazad':[('a',30)]*5,'dorozhki':[('p1',30),('p2',30),('p3',30),('p4',30)],
 'smena':[('s1',30),('s2',30),('s3',30),('s4',30)],'pusto12':[(W,25),('pusto',12),(W,25),('pusto',12),(W,40)],'pusto60':[(W,25),('pusto',60),(W,60)],
 'tish5':[(W,25),(None,5),(W,20),(None,5),(W,60)],'tish15':[(W,25),(None,15),(W,60)],'mig':[(W,25)]+[(None,8),('pusto',1.5)]*7+[(W,60)],
 'molchit':[(W,20),(None,900)],'rovno':[(W,400)]}
CASH={x:f(x) for k in KAN.values() for x,_ in k if x and x not in ('pusto',W)}
LOGO={'krasnyi':'l0','siniy':'l1','chern':'chern','bel':'bel','ramka':'ramka','dlin':'dlin','bityi':'net','medlenno':'l2','bez':None}
T0={}; say=lambda *a: print(f'{time.time():.1f}',*a,flush=True)
def closed(c):
    try: return bool(select.select([c],[],[],0)[0]) and c.recv(1,socket.MSG_PEEK)==b''
    except OSError: return True
def between(k,a,b):
    """Что канал отдал между секундами a и b своего эфира."""
    out=b''; t=0
    for what,dur in KAN[k]:
        x,y=max(a,t),min(b,t+dur)
        if y>x and what:
            n=lambda s: int(s*RATE)//188*188
            if what=='pusto': out+=NUL*((n(y)-n(x))//188)
            elif what==W: out+=DOLGO[n(x):n(y)]
            else: d=CASH[what]; r=len(d)/dur; m=lambda s: int((s-t)*r)//188*188; out+=d[m(x):m(y)]
        t+=dur
    return out,t
class S(H.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def out(s,b,t,code=200):
        s.send_response(code); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b))); s.end_headers()
        try: s.wfile.write(b)
        except OSError: pass
    def do_GET(s):
        p=s.path.split('?')[0]; k=p.rsplit('/',1)[-1].split('.')[0]; U='http://10.0.2.2:8000'
        if k=='pl': return s.out('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Группа",Канал {c}\n{U}/live/{c}.ts' for c in KAN]).encode(),'audio/x-mpegurl')
        if k=='tv': return s.out('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 {f"tvg-logo={chr(34)}{U}/{n}.png?{c}{chr(34)}" if n else ""} group-title="Группа",Канал {c}\n{U}/live/rovno.ts?{c}' for c,n in list(LOGO.items())+[(f'{i:02d}',f'l{i%4}') for i in range(1,30)]]).encode(),'audio/x-mpegurl')
        if p.endswith('.png'):
            if 'medlenno' in s.path: time.sleep(6)
            try: return s.out(open(f'srv/{k}.png','rb').read(),'image/png')
            except OSError: return s.out(b'','text/plain',404)
        if not p.startswith('/live/') or k not in KAN: return s.out(b'','text/plain',404)
        t0=T0.setdefault(k,time.time()); at=time.time()-t0; say('открыт',k,f'{at:.1f}')
        s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers(); sent=at
        try:
            while not closed(s.connection):
                to=time.time()-t0+.8; d,full=between(k,sent,to); sent=to
                if d: s.wfile.write(d)
                if to>full: break
                time.sleep(.05)
        except OSError: pass
        say('закрыт',k,f'{time.time()-t0:.1f}')
H.ThreadingHTTPServer(('',8000),S).serve_forever()
