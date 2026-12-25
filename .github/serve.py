import http.server,time,os,datetime
B='http://10.0.2.2:8000'
N=["Первый канал","Россия 1 HD","Матч ТВ","ТНТ4 HD","Очень длинное название телеканала о путешествиях и природе HD"]
G=lambda i:"Общие" if i<20 else "Спорт" if i<30 else "Познавательные и детские каналы"
P=["Новости","Очень длинное название передачи о том как всё устроено на самом деле","Матч дня: Спартак — Зенит","Х/ф «Осенний марафон»"]
os.makedirs('w/s',exist_ok=True); os.chdir('w')
m=f'#EXTM3U url-tvg="{B}/epg.xml"\n'
for i in range(40):
    m+=f'#EXTINF:-1 tvg-id="c{i}" catchup="default" catchup-days="3" catchup-source="{B}/arc.mp4?utc=${{start}}" group-title="{G(i)}",{N[i%5]} {i+1}\n{B}/s/live.m3u8?c={i}\n'
for i in range(12): m+=f'#EXTINF:-1 group-title="Фильмы {i%2+1}",Осенний марафон {i+1} (19{70+i})\n{B}/movie/{i}.mp4\n'
for i in range(6): m+=f'#EXTINF:-1 group-title="Сериалы",Следствие ведут S01E0{i+1}\n{B}/series/{i}.mp4\n'
open('pl.m3u','w').write(m)
f=lambda t:datetime.datetime.fromtimestamp(t,datetime.timezone.utc).strftime('%Y%m%d%H%M%S +0000')
t0=int(time.time())//1800*1800-2*86400; x='<?xml version="1.0" encoding="UTF-8"?><tv>'
for i in range(40): x+=f'<channel id="c{i}"><display-name>{N[i%5]} {i+1}</display-name></channel>'
for i in range(40):
    for k in range(144): x+=f'<programme start="{f(t0+k*1800)}" stop="{f(t0+k*1800+1800)}" channel="c{i}"><title>{P[(k+i)%4]}</title><desc>Описание передачи, несколько строк текста, чтобы увидеть, как он ложится на узкий экран и не обрезается ли.</desc></programme>'
open('epg.xml','w').write(x+'</tv>')
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(s):
        p=s.path.split('?')[0]
        if p.endswith('.mp4'):
            d=open('film.mp4','rb').read(); r=s.headers.get('Range'); a=0; e=len(d)-1
            if r:
                q=r.split('=')[1].split('-'); a=int(q[0] or 0); e=int(q[1]) if q[1] else e
            s.send_response(206 if r else 200); s.send_header('Content-Type','video/mp4'); s.send_header('Accept-Ranges','bytes'); s.send_header('Content-Length',str(e-a+1))
            if r: s.send_header('Content-Range',f'bytes {a}-{e}/{len(d)}')
            s.end_headers()
            try: s.wfile.write(d[a:e+1])
            except OSError: pass
        else: super().do_GET()
    do_HEAD=do_GET
http.server.ThreadingHTTPServer(('',8000),H).serve_forever()
