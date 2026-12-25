import http.server, socketserver, time, os
T0=time.time(); LEN=60.0
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def do_GET(self):
        t=time.time(); p=self.path.split('?')[0]
        if not p.startswith('/live/'):
            try: b=open('.'+p,'rb').read()
            except OSError: self.send_error(404); return
            self.send_response(200); self.send_header('Content-Length',str(len(b))); self.end_headers(); self.wfile.write(b); return
        i=int(p[6:].split('.')[0]); d=open(f'c{i%4}.ts','rb').read(); rate=len(d)/LEN
        print(f'{t:.3f} open {i}',flush=True)
        self.send_response(200); self.send_header('Content-Type','video/mp2t'); self.end_headers()
        # half a second of what has just been on air, then as it comes
        pos=int(((t-T0)%LEN)*rate); start=pos=pos-pos%188; ahead=0.5
        try:
            while True:
                want=start+int((time.time()-t+ahead)*rate); want-=want%188
                while pos<want:
                    q=pos%len(d); n=min(want-pos,len(d)-q); self.wfile.write(d[q:q+n]); pos+=n
                time.sleep(0.02)
        except OSError: print(f'{time.time():.3f} close {i}',flush=True)
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True
S(('',8000),H).serve_forever()
