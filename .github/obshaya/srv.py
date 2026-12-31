# Каналы с бедами эфира. Время канала идёт по часам сервера от первого открытия.
import http.server as H, gzip, json, time, urllib.parse as Q, threading, select, socket
f=lambda n: open(f'srv/{n}.ts','rb').read()
DOLGO=f('dolgo'); RATE=len(DOLGO)/420; NUL=(b'\x47\x1f\xff\x10'+b'\xff'*184)
W='dolgo'
KAN={'molchit':[(W,20),(None,5000)],'rovno':[(W,400)],'skachok':[('a',30),('b',30),('c',30),('a',30),('b',30)],'nazad':[('a',30)]*5,'dorozhki':[('p1',30),('p2',30),('p3',30),('p4',30)],
 'smena':[('s1',30),('s2',30),('s3',30),('s4',30)],'pusto12':[(W,25),('pusto',12),(W,25),('pusto',12),(W,40)],'pusto60':[(W,25),('pusto',60),(W,60)],
 'tish5':[(W,25),(None,5),(W,20),(None,5),(W,60)],'tish15':[(W,25),(None,15),(W,60)],'mig':[(W,25)]+[(None,8),('pusto',1.5)]*7+[(W,60)]}
CASH={x:f(x) for k in KAN.values() for x,_ in k if x and x not in ('pusto',W)}
LOGO={'krasnyi':'l0','siniy':'l1','chern':'chern','bel':'bel','ramka':'ramka','dlin':'dlin','bityi':'net','medlenno':'l2','bez':None}
VER=[1]; SBOY=set()
def imp():
    ks=[f'Канал {i}' for i in range(1,7)] if VER[0]==1 else ['Канал 1','Канал 2','Канал 4','Канал 5','Канал 6','Канал новый','Канал второй новый']
    U='http://10.0.2.2:8000'
    return ks,'\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Группа",{k}\n{U}/live/rovno.ts?{sum(k.encode())}' for i,k in enumerate(ks)]+[f'#EXTINF:-1 group-title="Фильмы",Фильм {i} (2020)\n{U}/movie/{i}.mp4' for i in (1,2,3)]+[f'#EXTINF:-1 group-title="Сериалы",Сериал S01E0{i}\n{U}/series/{i}.mp4' for i in (1,2)]).encode()
def xt(q):
    ks,_=imp(); a=q.get('action',[''])[0]; I=lambda k: 1000+sum(k.encode())
    if not a: return {'user_info':{'username':'user','password':'pass','auth':1,'status':'Active','exp_date':None,'is_trial':'0','active_cons':'0','max_connections':'1','allowed_output_formats':['ts']},'server_info':{'url':'10.0.2.2','port':'8000','server_protocol':'http','timezone':'UTC','timestamp_now':int(time.time())}}
    if a.endswith('categories'): return [{'category_id':'1','category_name':'Группа','parent_id':0}]
    if a=='get_live_streams': return [{'num':i+1,'name':k,'stream_type':'live','stream_id':I(k),'stream_icon':'','epg_channel_id':None,'category_id':'1','tv_archive':0,'tv_archive_duration':0} for i,k in enumerate(ks)]
    if a=='get_vod_streams': return [{'num':i,'name':f'Фильм {i} (2020)','stream_id':i,'stream_icon':'','rating':'7','category_id':'1','container_extension':'mp4','added':'1700000000'} for i in (1,2,3)]
    if a=='get_series': return [{'num':1,'name':'Сериал','series_id':9,'cover':'','category_id':'1','last_modified':'1700000000'}]
    if a=='get_series_info': return {'seasons':[],'info':{'name':'Сериал'},'episodes':{'1':[{'id':'91','episode_num':1,'title':'Серия 1','container_extension':'mp4','season':1}]}}
    return []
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
    def out(s,b,t,code=200,enc=None):
        s.send_response(code); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b)))
        if enc: s.send_header('Content-Encoding',enc)
        s.end_headers()
        try: s.wfile.write(b)
        except OSError: pass
    def do_GET(s):
        p=s.path.split('?')[0]; k=p.rsplit('/',1)[-1].split('.')[0]; U='http://10.0.2.2:8000'
        if p=='/ver': VER[0]=int(s.path.split('?')[1]); return s.out(b'ok','text/plain')
        if p=='/sboy': SBOY.clear(); SBOY.update(x for x in s.path.partition('?')[2].split(',') if x); return s.out(b'ok','text/plain')
        if p.startswith('/imp/') and Q.parse_qs(s.path.partition('?')[2]).get('action',[''])[0] in SBOY:
            say('ОБРЫВ',s.path); s.close_connection=True; s.connection.shutdown(socket.SHUT_RDWR); return
        if p.startswith('/imp/'):
            say('импорт',s.path); body=imp()[1]
            if 'player_api' in p: return s.out(json.dumps(xt(Q.parse_qs(s.path.partition('?')[2])),ensure_ascii=False).encode(),'application/json')
            if p.endswith('.gz'): return s.out(gzip.compress(body),'application/octet-stream')
            if p.endswith('ce.m3u'): return s.out(gzip.compress(body),'audio/x-mpegurl',enc='gzip')
            if k in('derzhit','beskonca','beskgz') or (k=='potomvis' and VER[0]==4):
                # Список отдан, а соединение сервер не закрывает: с длиной и без неё.
                s.protocol_version='HTTP/1.1'; s.close_connection=True
                s.send_response(200); s.send_header('Content-Type','audio/x-mpegurl')
                if k=='derzhit': s.send_header('Content-Length',str(len(body))); s.send_header('Connection','keep-alive')
                s.end_headers(); s.wfile.write(gzip.compress(body) if k=='beskgz' else body+(b'' if k=='derzhit' else b'\n')); s.wfile.flush(); t=time.time()
                while time.time()-t<600 and not closed(s.connection): time.sleep(.2)
                return say('соединение отпущено',k,f'через {time.time()-t:.0f} с')
            if k=='pustoi' or (k=='pusto' and VER[0]==5): return s.out(b'#EXTM3U\n','audio/x-mpegurl')
            if k=='pusto': return s.out(body,'audio/x-mpegurl')
            if k=='oshibka' or (k=='potom' and VER[0]==3): return s.out(b'<!DOCTYPE html><html><head><title>502 Bad Gateway</title></head><body><h1>502 Bad Gateway</h1><p>nginx</p></body></html>','text/html')
            if k in('potom','potomvis'): return s.out(body,'audio/x-mpegurl')
            if p.endswith('list.m3u'): return s.out(body,'audio/x-mpegurl')
            return s.out(b'','text/plain',404)
        if k=='pl': return s.out('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 group-title="Группа",Канал {c}\n{U}/live/{c}.ts' for c in KAN]).encode(),'audio/x-mpegurl')
        if k=='bolshoi': return s.out('\n'.join(['#EXTM3U']+[f'#EXTINF:-1 tvg-id="k{i}" group-title="Группа {i//500}",Канал {i}\n{U}/live/rovno.ts?{i}' for i in range(1,20001)]).encode(),'audio/x-mpegurl')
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
