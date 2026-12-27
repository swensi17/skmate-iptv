# Stands in for GitHub: the latest release and its files, with the faults asked for in mode.json.
import http.server,socketserver,ssl,json,time,hashlib,os,re
D=os.path.abspath('up'); ETAG='"abc123"'
def mode():
    try: return json.load(open(D+'/mode.json'))
    except Exception: return {}
def log(*a): print(f'{time.time():.1f}',*a,flush=True)
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*a): pass
    def text(self,code,b):
        self.send_response(code); self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(b))); self.end_headers(); self.wfile.write(b)
    def do_HEAD(self): self.do_GET()
    def do_GET(self):
        m=mode(); host=self.headers.get('Host',''); v=m.get('version','2.9.20'); f=f'{D}/{v}.apk'; R='/swensi17/skmate-iptv/releases'
        if host.startswith('api.') and m.get('api'): log('refused',m['api'],self.path); return self.text(m['api'],b'{"message":"API rate limit exceeded"}')
        if host.startswith('github') and m.get('pages') and (self.path==R+'/latest' or self.path.endswith('.txt')): log('pages refused',self.path); return self.text(m['pages'],b'{}')
        if host.startswith('github') and self.path==R+'/latest': log('page latest'); self.send_response(302); self.send_header('Location',f'https://github.com{R}/tag/v{v}'); self.send_header('Content-Length','0'); self.end_headers(); return
        if host.startswith('github') and self.path.endswith('/SHA256SUMS.txt'):
            log('page sums'); s=hashlib.sha256(open(f,'rb').read()).hexdigest(); return self.text(200,''.join(f'{s}  SkMate-IPTV-v{v}-{a}.apk\n' for a in ('arm','arm64','x86_64')+(() if m.get('no6') else ('tv-android6',))).encode())
        if host.startswith('api.') and '/releases' in self.path:
            log('ask',self.path); b=open(f,'rb').read(); sha='sha256:'+hashlib.sha256(b).hexdigest()
            names=['SHA256SUMS.txt',f'SkMate-IPTV-v{v}-arm.apk',f'SkMate-IPTV-v{v}-arm64.apk',f'SkMate-IPTV-v{v}-x86_64.apk','SkMate-IPTV.apk','SkMate-Phone-arm64.apk']+([] if m.get('no6') else [f'SkMate-IPTV-v{v}-tv-android6.apk','SkMate-TV-Android6.apk'])
            r={'tag_name':'v'+v,'body':'- проверка','published_at':'2026-12-26T10:00:00Z','assets':[{'name':n,'size':len(b),'digest':sha,'browser_download_url':f'https://github.com/swensi17/skmate-iptv/releases/download/v{v}/{n}'} for n in names]}
            return self.text(200,json.dumps(r if self.path.endswith('latest') else [r]).encode())
        if '/releases/download/' not in self.path or not host.startswith('github'): return self.text(404,b'{}')
        b=bytearray(open(f,'rb').read()); n=len(b)
        if m.get('bad'): b[n//2:n//2+4096]=bytes(x^255 for x in b[n//2:n//2+4096])
        a=0; r=re.match(r'bytes=(\d+)-',self.headers.get('Range','')); 
        if r and self.headers.get('If-Range')==ETAG: a=int(r[1])
        log('file',self.path.rsplit('/',1)[1],'from',a,'of',n,'mode',m)
        if a>=n: self.send_response(416); self.send_header('Content-Length','0'); self.end_headers(); return
        self.send_response(206 if a else 200); self.send_header('ETag',ETAG); self.send_header('Accept-Ranges','bytes'); self.send_header('Content-Length',str(n-a))
        if a: self.send_header('Content-Range',f'bytes {a}-{n-1}/{n}')
        self.end_headers()
        if self.command=='HEAD': return
        end=min(n,a+int(n*m['cut'])) if m.get('cut') else n
        try:
            while a<end:
                k=min(256*1024,end-a); self.wfile.write(b[a:a+k]); a+=k
                if m.get('slow'): time.sleep(k/m['slow'])
        except OSError: log('gone at',a); return
        log('sent to',a)
        if a<n: self.close_connection=True; self.connection.close()
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True; allow_reuse_address=True
c=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); c.load_cert_chain(D+'/s.crt',D+'/s.key'); s=S(('',443),H); s.socket=c.wrap_socket(s.socket,server_side=True); log('up'); s.serve_forever()
