# A provider of several tempers, port 8100, run in w/. /p/<mode>/<n>.ts: one channel, its place counted from the server's start, so
# a second connection goes on where the air is. /link/<kbit>: everything together is let through no faster; 0 takes the limit away.
import http.server,socketserver,time,os,re,mmap,threading,glob
T0=time.time(); f=open('long.ts','rb'); D=mmap.mmap(f.fileno(),0,access=mmap.ACCESS_READ); SECS=1800.0; RATE=len(D)/SECS
f0=open('c0.ts','rb').read(); LINK=[0]; LOCK=threading.Lock(); NEXT=[0.0]; HLS0=[0.0]
def log(*a): print(f'{time.time():.3f}',*a,flush=True)
class H(http.server.BaseHTTPRequestHandler):
    def log_message(self,*a): pass
    def put(self,b):
        for i in range(0,len(b),9400):
            x=b[i:i+9400]
            if LINK[0]:
                with LOCK: at=max(NEXT[0],time.time()); NEXT[0]=at+len(x)*8/LINK[0]/1000
                time.sleep(max(0,at-time.time()))
            self.wfile.write(x)
    def head(self,t,n=None):
        self.send_response(200); self.send_header('Content-Type',t); n is None or self.send_header('Content-Length',str(n)); self.end_headers()
    def air(self,mode):
        # What has been on air by now, and how much of it this provider has let out.
        t=time.time(); self.head('video/mp2t'); first=t-T0; ahead=.5; d=D; rate=RATE
        if mode=='styk': d=f0; rate=len(d)/60
        pos=start=int(first*rate)//188*188; n=0; end=t+60 if mode=='obryv' else 9e18
        log('open',mode); why='player'
        self.connection.setsockopt(6,1,1)
        try:
            while time.time()<end:
                e=time.time()-t
                if mode=='rvano':
                    # two-second lumps, and every 45 s nothing at all for four seconds, then all of it at once
                    a=e-e%2; a=min(a,(e//45)*45+41) if e%45>41 else a; e=a+1.5
                elif mode=='medlenno': e=e*.9
                want=start+int((e+ahead)*rate)//188*188
                while pos<want:
                    q=pos%len(d); k=min(want-pos,len(d)-q,188*700); self.put(d[q:q+k]); pos+=k
                time.sleep(.02)
            why='provider'
        except OSError: pass
        log('close',mode,why,round(time.time()-t,1))
        if why=='provider': self.close_connection=True
    def do_GET(self):
        p=self.path.split('?')[0]
        if p.startswith('/link/'): LINK[0]=int(p[6:]); NEXT[0]=0; log('link',LINK[0]); self.head('text/plain',0); return
        m=re.match(r'/p/(\w+)/',p)
        if m and m[1]=='hls':
            # six-second pieces, five in the list; a piece is there when it has been on air
            if not HLS0[0]: HLS0[0]=time.time()-36
            k=int((time.time()-HLS0[0])/6); k=min(k,len(glob.glob('hls/*.ts'))-1); log('hls list',k)
            b=('#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:7\n#EXT-X-MEDIA-SEQUENCE:%d\n'%(k-5)+''.join(f'#EXTINF:{DUR[i]},\n/seg/{i}.ts\n' for i in range(k-5,k))).encode(); self.head('application/vnd.apple.mpegurl',len(b)); self.wfile.write(b); return
        if p.startswith('/seg/'): b=open('hls/'+p[5:],'rb').read(); self.head('video/mp2t',len(b)); self.put(b); return
        if m: self.air(m[1]); return
        if p.startswith('/live/'): self.air('rovno'); return
        if p.startswith('/logo/'): p='/m%d.png'%(int(p[6:].split('.')[0])%6)
        try: b=open('.'+p,'rb').read()
        except OSError: self.send_error(404); return
        log('file',p,len(b)); self.head('application/octet-stream',len(b))
        try: self.put(b); log('file done',p)
        except OSError: log('file broken',p)
DUR={int(k):v for k,v in (l.split(',')[0:2] for l in [])}
if os.path.exists('hls/l.m3u8'):
    for i,x in enumerate(re.findall(r'#EXTINF:([\d.]+)',open('hls/l.m3u8').read())): DUR[i]=x
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True; request_queue_size=64
S(('',8100),H).serve_forever()
