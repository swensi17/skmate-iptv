import http.server,time,os,datetime
B='http://10.0.2.2:8000'
N=["Первый канал","Россия 1 HD","Матч ТВ","ТНТ4 HD","Очень длинное название телеканала о путешествиях и природе HD"]
G=lambda i:"Общие" if i<20 else "Спорт" if i<30 else "Познавательные и детские каналы"
P=["Новости","Очень длинное название передачи о том как всё устроено на самом деле","Матч дня: Спартак — Зенит","Х/ф «Осенний марафон»"]
os.makedirs('w/s',exist_ok=True); os.chdir('w')
m=f'#EXTM3U url-tvg="{B}/epg.xml"\n'
for i in range(40):
    m+=f'#EXTINF:-1 tvg-id="c{i}" catchup="default" catchup-days="3" catchup-source="{B}/arc.mp4?utc=${{start}}" group-title="{G(i)}",{N[i%5]} {i+1}\n{B}/s/live.m3u8?c={i}\n'
m+=f'#EXTINF:-1 group-title="Спорт",Нет сигнала\n{B}/dead.m3u8\n'
for i in range(12): m+=f'#EXTINF:-1 group-title="Фильмы {i%2+1}",Осенний марафон {i+1} (19{70+i})\n{B}/movie/{i}.mp4\n'
for i in range(6): m+=f'#EXTINF:-1 group-title="Сериалы",Следствие ведут S01E0{i+1}\n{B}/series/{i}.mp4\n'
for n,q in (('1080','r1080'),('1080i','r1080i'),('576','r576'),('720','r720')): m+=f'#EXTINF:-1 group-title="Рама",Рама {n}\n{B}/s/{q}.m3u8\n'
m+=f'#EXTINF:-1 group-title="Рама",Рама фильм (2020)\n{B}/movie/rama.mp4\n'
open('pl.m3u','w').write(m)
k='#EXTM3U\n'
for i in range(60): k+=f'#EXTINF:-1 group-title="{("Боевики","Комедии")[i%2]}",Кинолента {i+1} (20{10+i%15})\n{B}/movie/k{i}.mp4\n'
for i in range(12): k+=f'#EXTINF:-1 group-title="Сериалы",Тайна S01E{i+1:02d}\n{B}/series/t{i}.mp4\n'
open('vod.m3u','w').write(k)
with open('films.m3u','w') as o:
    o.write('#EXTM3U\n')
    for i in range(3000): o.write(f'#EXTINF:-1 tvg-logo="{B}/p.jpg?{i}" group-title="Фильмы {i%2+1}",Кинолента с длинным названием {i+1} ({1970+i%50})\n{B}/movie/f{i}.mp4\n')
import gzip
gzip.open('gz.m3u.gz','wb').write(m.encode()); open('u16.m3u','wb').write(b'\xff\xfe'+m.encode('utf-16-le'))
with open('big.m3u','w') as o:
    o.write('#EXTM3U\n')
    for i in range(30000): o.write(f'#EXTINF:-1 tvg-id="b{i}" tvg-logo="{B}/p.jpg" group-title="Группа {i//500}",Большой канал {i}\n{B}/s/live.m3u8?b={i}\n')
with open('many.m3u','w') as o:
    o.write('#EXTM3U\n')
    for i in range(900): o.write(f'#EXTINF:-1 group-title="Группа номер {i//3+1}",Канал {i+1}\n{B}/s/live.m3u8?g={i}\n')
    for i in range(60): o.write(f'#EXTINF:-1 group-title="Фильмы {i//6+1}",Кинолента {i+1} (2010)\n{B}/movie/g{i}.mp4\n')
with open('huge.m3u','w') as o:
    o.write('#EXTM3U\n'); pad='описание'*120
    for i in range(80000): o.write(f'#EXTINF:-1 tvg-id="h{i}" tvg-info="{pad}" group-title="Огромная {i//1000}",Канал из огромного {i}\n{B}/s/live.m3u8?h={i}\n')
f=lambda t:datetime.datetime.fromtimestamp(t,datetime.timezone.utc).strftime('%Y%m%d%H%M%S +0000')
t0=int(time.time())//1800*1800-2*86400; x='<?xml version="1.0" encoding="UTF-8"?><tv>'
for i in range(40): x+=f'<channel id="c{i}"><display-name>{N[i%5]} {i+1}</display-name></channel>'
for i in range(40):
    for k in range(144): x+=f'<programme start="{f(t0+k*1800)}" stop="{f(t0+k*1800+1800)}" channel="c{i}"><title>{P[(k+i)%4]}</title><desc>Описание передачи, несколько строк текста, чтобы увидеть, как он ложится на узкий экран и не обрезается ли.</desc></programme>'
open('epg.xml','w').write(x+'</tv>')
x='<?xml version="1.0" encoding="UTF-8"?><tv>'+''.join(f'<channel id="d{i}"><display-name>Второй {i+1}</display-name></channel>' for i in range(8))
for i in range(8):
    for k in range(144): x+=f'<programme start="{f(t0+k*1800)}" stop="{f(t0+k*1800+1800)}" channel="d{i}"><title>Вторая программа</title></programme>'
open('epg2.xml','w').write(x+'</tv>')
open('pl2.m3u','w').write(f'#EXTM3U url-tvg="{B}/epg2.xml"\n'+''.join(f'#EXTINF:-1 tvg-id="d{i}" group-title="Вторые",Второй {i+1}\n{B}/s/live.m3u8?d={i}\n' for i in range(8)))
import json,urllib.parse
def xt(q):
    a=q.get('action',[''])[0]; cat=lambda p:[{'category_id':str(i),'category_name':f'{p} {i}'} for i in (1,2)]
    if a=='get_live_categories': return cat('Каналы')
    if a=='get_vod_categories': return cat('Кино')
    if a=='get_series_categories': return cat('Сериалы')
    if a=='get_live_streams': return [{'num':i+1,'name':f'Xtream канал {i+1}','stream_id':900+i,'stream_icon':B+'/p.jpg','category_id':str(i%2+1),'tv_archive':1,'tv_archive_duration':3} for i in range(12)]
    if a=='get_vod_streams': return [{'num':i+1,'name':f'Кино с постером {i+1}','stream_id':700+i,'stream_icon':B+'/p.jpg','rating':'7.4','category_id':str(i%2+1),'container_extension':'mp4','plot':'Сюжет фильма '*12} for i in range(9)]
    if a=='get_series': return [{'num':i+1,'name':f'Сериал с длинным названием {i+1}','series_id':500+i,'cover':B+'/p.jpg','plot':'Описание сериала '*12,'rating':'8.1','category_id':str(i%2+1),'year':'2024'} for i in range(7)]
    if a=='get_series_info': return {'seasons':[],'info':{'name':'Сериал','plot':'Описание'},'episodes':{str(n):[{'id':str(n*100+e),'episode_num':e,'title':f'Серия {e}: очень длинное название серии для проверки','container_extension':'mp4','season':n,'info':{'duration_secs':300}} for e in range(1,9)] for n in (1,2)}}
    if a: return []
    return {'user_info':{'username':'u','password':'p','auth':1,'status':'Active','exp_date':str(int(time.time())+9e6).split('.')[0],'max_connections':'3','active_cons':'0','is_trial':'0','allowed_output_formats':['m3u8','ts']},'server_info':{'url':'10.0.2.2','port':'8000','server_protocol':'http','timezone':'UTC','timestamp_now':int(time.time()),'time_now':time.strftime('%Y-%m-%d %H:%M:%S',time.gmtime())}}
class H(http.server.SimpleHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def do_GET(s):
        p=s.path.split('?')[0]
        if p=='/player_api.php':
            d=json.dumps(xt(urllib.parse.parse_qs(s.path.split('?')[1]))).encode(); s.send_response(200); s.send_header('Content-Type','application/json'); s.send_header('Content-Length',str(len(d))); s.end_headers(); s.wfile.write(d); s.wfile.flush(); time.sleep(.3); return
        if p=='/xmltv.php': s.path='/epg.xml'; return super().do_GET()
        if p.startswith('/live/'): s.send_response(302); s.send_header('Location',B+'/s/live.m3u8'); s.send_header('Content-Length','0'); s.end_headers(); return
        if p.endswith('.mp4'):
            d=open('rama.mp4' if 'rama' in p else 'film.mp4','rb').read(); r=s.headers.get('Range'); a=0; e=len(d)-1
            if r:
                q=r.split('=')[1].split('-'); a=int(q[0] or 0); e=int(q[1]) if q[1] else e
            s.send_response(206 if r else 200); s.send_header('Content-Type','video/mp4'); s.send_header('Accept-Ranges','bytes'); s.send_header('Content-Length',str(e-a+1))
            if r: s.send_header('Content-Range',f'bytes {a}-{e}/{len(d)}')
            s.end_headers()
            try: s.wfile.write(d[a:e+1])
            except OSError: pass
        else: super().do_GET()
    do_HEAD=do_GET
http.server.ThreadingHTTPServer.request_queue_size=128
http.server.ThreadingHTTPServer(('',8000),H).serve_forever()
