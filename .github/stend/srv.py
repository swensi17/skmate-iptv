# Плейлист, видео с перемоткой и ответы каталога по названию сериала.
import http.server as H, json, os, re, time
SHOW={'id':1399,'name':'Game of Thrones','original_name':'Game of Thrones','original_language':'en','first_air_date':'2011-04-17','vote_average':8.4,'vote_count':20000,'popularity':300.0,'overview':'Стенд.','genre_ids':[],'adult':False,'poster_path':None,'backdrop_path':None}
NAMES=['Первый','Культура','Планета','Кино','Новости','Спорт','Музыка','Детский','История','Наука','Путешествия','Комедия','Драма','Природа']
PL=['#EXTM3U url-tvg="http://10.0.2.2:8000/epg.xml"']
for i,n in enumerate(NAMES,1): PL+=[f'#EXTINF:-1 tvg-id="k{i}" tvg-logo="http://10.0.2.2:8000/l{i%4}.png" group-title="{["Общие","Познавательные"][i%2]}",{n}',f'http://10.0.2.2:8000/live/{i}.ts']
PL[3:3]=['#EXTINF:-1 group-title="Общие",Второй сломанный','http://10.0.2.2:8000/live/net']
BIG='\n'.join(['#EXTM3U url-tvg="http://10.0.2.2:8000/big.xml"']+[f'#EXTINF:-1 tvg-id="b{i}" tvg-logo="http://10.0.2.2:8000/l{i%4}.png?{i}" group-title="Раздел {i%40+1}",Канал {i:05d}\nhttp://10.0.2.2:8000/live/{i}.ts' for i in range(1,10001)]).encode()
def big():
    t=lambda x: time.strftime('%Y%m%d%H%M%S +0000',time.gmtime(x)); now=int(time.time())//3600*3600
    return ''.join(['<?xml version="1.0" encoding="UTF-8"?><tv>']+[f'<channel id="b{i}"><display-name>Канал {i:05d}</display-name></channel>' for i in range(1,10001)]+[f'<programme start="{t(now+h*3600)}" stop="{t(now+h*3600+3600)}" channel="b{i}"><title>Передача {h+2} о городах</title></programme>' for i in range(1,10001) for h in range(-1,5)]+['</tv>']).encode()
def epg():
    t=lambda x: time.strftime('%Y%m%d%H%M%S +0000',time.gmtime(x)); now=int(time.time())//3600*3600
    o=['<?xml version="1.0" encoding="UTF-8"?><tv>']+[f'<channel id="k{i}"><display-name>{n}</display-name></channel>' for i,n in enumerate(NAMES,1)]
    for i in range(1,len(NAMES)+1):
        for h in range(-3,12): o.append(f'<programme start="{t(now+h*3600-i*120)}" stop="{t(now+h*3600+3600-i*120)}" channel="k{i}"><title>Передача {h+4} о городах и людях</title></programme>')
    return ''.join(o)+'</tv>'
class S(H.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def out(s,b,t,code=200,extra=()):
        s.send_response(code); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b)))
        for k,v in extra: s.send_header(k,v)
        s.end_headers()
        if s.command!='HEAD': s.wfile.write(b)
    def do_HEAD(s): s.do_GET()
    def do_GET(s):
        p=s.path.split('?')[0]
        if p.endswith('big.m3u'): return s.out(BIG,'audio/x-mpegurl')
        if p.endswith('big.xml'): return s.out(big(),'application/xml')
        if p.endswith('bad.m3u'): return s.out(b'','text/plain',500)
        if p.endswith('slow.m3u'): time.sleep(9); return s.out('\n'.join(PL).encode(),'audio/x-mpegurl')
        if p.startswith('/3/'):
            if 'search/tv' in p: a={'page':1,'results':[SHOW],'total_results':1,'total_pages':1}
            elif p.startswith('/3/tv/1399') and '/season' not in p: a=dict(SHOW,genres=[],seasons=[],number_of_seasons=1)
            else: a={'page':1,'results':[]}
            return s.out(json.dumps(a).encode(),'application/json')
        if p.endswith('pl.m3u'): return s.out('\n'.join(PL).encode(),'audio/x-mpegurl')
        if p.endswith('epg.xml'): return s.out(epg().encode(),'application/xml')
        if p.endswith('.png'): return s.out(open('srv'+p,'rb').read(),'image/png')
        if not p.endswith(('.mp4','.ts')): return s.out(b'',"text/plain",404)
        n=os.path.getsize('srv/v.mp4'); m=re.match(r'bytes=(\d+)-(\d*)',s.headers.get('Range') or ''); a=int(m[1]) if m else 0; b=int(m[2]) if m and m[2] else n-1; b=min(b,n-1)
        s.send_response(206 if m else 200); s.send_header('Content-Type','video/mp4'); s.send_header('Accept-Ranges','bytes'); s.send_header('Content-Length',str(b-a+1))
        if m: s.send_header('Content-Range',f'bytes {a}-{b}/{n}')
        s.end_headers()
        if s.command=='HEAD': return
        with open('srv/v.mp4','rb') as f:
            f.seek(a); left=b-a+1; t0=time.time(); sent=0; rate=n/1500
            while left>0:
                c=f.read(min(16384,left)); left-=len(c); sent+=len(c)
                # Канал идёт как в эфире, с запасом в шесть секунд.
                if '/live/' in p: time.sleep(max(0,sent/rate-6-(time.time()-t0)))
                try: s.wfile.write(c)
                except OSError: s.close_connection=True; return
H.ThreadingHTTPServer(('',8000),S).serve_forever()
