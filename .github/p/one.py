"""Провайдер с одним подключением: бесконечный MPEG-TS. Второе одновременное подключение получает отказ и пишется в журнал."""
import http.server,subprocess,threading,time,select
T0=time.time(); L=threading.Lock(); live={}; num=[0]
def log(*a):
    with open('conn.txt','a') as f: f.write(f'{time.time():.2f} '+' '.join(map(str,a))+'\n')
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def do_HEAD(s): log('HEAD',s.path); s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers()
    def do_GET(s):
        # Закрытое соединение старый поток замечает на сотые доли секунды позже: это не второе подключение.
        z=time.time()
        while live and time.time()-z<.15: time.sleep(.01)
        with L:
            num[0]+=1; n=num[0]; busy=dict(live)
            if not busy: live[n]=s.path
        ua=s.headers.get('User-Agent','')[:30].replace(' ','_')
        if busy: log('REFUSED',n,s.path,ua,'занято',busy); s.send_response(403); s.send_header('Content-Length','0'); s.end_headers(); return
        log('OPEN',n,s.path,ua); z=time.time(); k=0
        p=subprocess.Popen(['ffmpeg','-loglevel','error','-re','-stream_loop','-1','-i','w/one.ts','-c','copy','-f','mpegts','pipe:1'],stdout=subprocess.PIPE)
        try:
            s.send_response(200); s.send_header('Content-Type','video/mp2t'); s.end_headers()
            while True:
                r,_,_=select.select([s.connection,p.stdout],[],[],5)
                if s.connection in r and not s.connection.recv(1024): break
                if p.stdout in r:
                    d=p.stdout.read1(65536)
                    if not d: break
                    s.wfile.write(d); k+=len(d)
        except OSError: pass
        finally:
            p.kill(); p.wait()
            with L: live.pop(n,None)
            log('CLOSE',n,s.path,round(time.time()-z,1),'s',k,'b')
http.server.ThreadingHTTPServer(('',8005),H).serve_forever()
