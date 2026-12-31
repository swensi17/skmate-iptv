import http.server, socketserver, time, os, re
T0=time.time(); LEN=float(os.environ.get('LEN','60'))
DUD={}; NULL=bytes([0x47,0x1f,0xff,0x10])+bytes([255])*184
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def dud(self,ms,t):
        # The first connections bring [ms] of the channel and empty packets after it; one made 12 s later is whole.
        d=open(f'c{ms//100%4}.ts','rb').read(); rate=len(d)/LEN; bad=t-DUD.setdefault(ms,t)<12; good=int(ms/1000*rate)//188*188
        print(f'{t:.3f} dud {ms} {"bad" if bad else "whole"}',flush=True)
        self.send_response(200); self.send_header('Content-Type','video/mp2t'); self.end_headers(); pos=0
        try:
            while True:
                want=int((time.time()-t+.5)*rate)//188*188
                if want>pos:
                    if bad and ms%200==0:
                        # Picture and sound go on, the clock (PCR) is gone: the bytes count, the buffer cannot fill.
                        b=bytearray(d[pos%len(d):pos%len(d)+want-pos])
                        for k in range(0,len(b),188):
                            if pos+k>=good and b[k+3]&0x20 and b[k+4]>0 and b[k+5]&0x10: b[k+5]&=0xEF
                    elif bad: b=d[pos:min(want,good)]; b+=NULL*((want-pos-len(b))//188)
                    else: b=d[pos:want]
                    self.wfile.write(b); pos=want
                time.sleep(.02)
        except OSError: print(f'{time.time():.3f} dud {ms} closed after {time.time()-t:.1f}',flush=True)
    def do_GET(self):
        t=time.time(); p=self.path.split('?')[0]
        print(f'{t:.3f} agent {p} {self.headers.get("User-Agent")}',flush=True)
        if p.startswith('/own/'):
            # this one lets in the player it knows and no other
            if 'MyBox' not in (self.headers.get('User-Agent') or ''): self.send_error(403); return
            p=self.path='/'+p[5:]
        if p.startswith('/dud/'): self.dud(int(p[5:].split('.')[0]),t); return
        if p.startswith('/movie/'):
            b=open('film.mp4','rb').read(); g=re.match(r'bytes=(\d+)-(\d*)',self.headers.get('Range') or ''); a=int(g[1]) if g else 0; z=int(g[2]) if g and g[2] else len(b)-1
            self.send_response(206 if g else 200); self.send_header('Content-Type','video/mp4'); self.send_header('Accept-Ranges','bytes'); self.send_header('Content-Length',str(z+1-a))
            if g: self.send_header('Content-Range',f'bytes {a}-{z}/{len(b)}')
            self.end_headers()
            try: self.wfile.write(b[a:z+1])
            except OSError: pass
            return
        if not p.startswith('/live/'):
            try: b=open('.'+p,'rb').read()
            except OSError: self.send_error(404); return
            self.send_response(200); self.send_header('Content-Length',str(len(b))); self.end_headers(); self.wfile.write(b); return
        i=int(p[6:].split('.')[0]); f=open('two.ts' if i==900 else f'c{i%4}.ts','rb'); d=__import__('mmap').mmap(f.fileno(),0,access=1); rate=len(d)/(60 if i==900 else LEN)
        print(f'{t:.3f} open {i} {self.path.partition("?")[2]}'.rstrip(),flush=True)
        if 'utc=' in self.path and os.path.exists('pauza'):
            # a recording from its first second, whatever range is asked; a viewer who stops reading for 8 s is dropped
            m=open('pauza').read().strip(); self.connection.settimeout(8); self.send_response(200); self.send_header('Content-Type','video/mp2t')
            if m=='len': self.send_header('Content-Length',str(int(rate*3600)//188*188))
            self.end_headers(); pos=0; print(f'{t:.3f} archive {m} range {self.headers.get("Range")}',flush=True)
            try:
                while True:
                    want=int((time.time()-t+2)*rate)//188*188
                    while pos<want: q=pos%len(d); n=min(want-pos,len(d)-q,18800); self.wfile.write(d[q:q+n]); pos+=n
                    time.sleep(.02)
            except OSError as e: print(f'{time.time():.3f} archive dropped at {pos/rate:.1f}s {type(e).__name__}',flush=True)
            self.close_connection=True; return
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
