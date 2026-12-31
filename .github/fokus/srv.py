import http.server as H, time, select, socket, sys
D={i:open(f'srv/k{i}.ts','rb').read() for i in range(1,13)}; SEK=1200
def epg():
    t=lambda s:time.strftime('%Y%m%d%H%M%S +0000',time.gmtime(s)); n=int(time.time())//1800*1800
    return ('<?xml version="1.0" encoding="UTF-8"?><tv>'+''.join(f'<channel id="k{k}"><display-name>Канал {k}</display-name></channel>' for k in range(1,8))+''.join(f'<programme channel="k{k}" start="{t(n+i*1800)}" stop="{t(n+i*1800+1800)}"><title lang="ru">Передача {i+60} канала {k}</title><desc>Стенд.</desc></programme>' for k in range(1,8) for i in range(-40,12))+'</tv>').encode()
class S(H.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def whole(s,b,t):
        s.send_response(200); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def do_GET(s):
        p=s.path.split('?')[0]; print(f'{time.time():.1f}',s.path,flush=True)
        if p.endswith('pl.m3u'):
            A=' catchup="default" catchup-days="3" catchup-source="http://10.0.2.2:8000/arh/7.ts?utc={utc}&end={utcend}"'
            return s.whole('\n'.join(['#EXTM3U x-tvg-url="http://10.0.2.2:8000/epg.xml"']+[f'#EXTINF:-1 tvg-id="k{k}"{A if k==7 else ""} group-title="Группа",Канал {k}\nhttp://10.0.2.2:8000/live/{k}.ts' for k in D]).encode(),'audio/x-mpegurl')
        if p.endswith('epg.xml'): return s.whole(epg(),'application/xml')
        try: d=D[int(p.rsplit('/',1)[-1].split('.')[0])]
        except Exception: s.send_error(404); return
        s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers(); rate=len(d)/SEK; b=time.time(); pos=0
        try:
            while pos<len(d):
                if select.select([s.connection],[],[],0)[0] and s.connection.recv(1,socket.MSG_PEEK)==b'': return
                do=int((time.time()-b+3)*rate)//188*188
                if do>pos: s.wfile.write(d[pos:do]); pos=do
                time.sleep(.05)
        except OSError: pass
H.ThreadingHTTPServer(('',8000),S).serve_forever()
