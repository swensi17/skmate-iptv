# The second address of the code service: gives a code, holds a wait, hands over what box.json says.
import http.server,json,os,socketserver,time
last=[0]
class H(http.server.BaseHTTPRequestHandler):
    protocol_version='HTTP/1.1'
    def log_message(self,*a): pass
    def do_POST(self):
        b=self.rfile.read(int(self.headers.get('Content-Length') or 0)); print(f'{time.time():.3f} {self.path} {b.decode()[:80]}',flush=True)
        if self.path=='/pair/new': o={'code':'654321','secret':'s','until':int(time.time())+600}
        else:
            # a request cut off on its way may come late, with nobody left to read its answer: the newest one gets the box
            o={}; t=time.time(); last[0]+=1; me=last[0]
            while time.time()-t<8 and me==last[0] and not os.path.exists('w/box.json'): time.sleep(.2)
            if me==last[0] and os.path.exists('w/box.json'): o={'payload':json.load(open('w/box.json'))}; os.remove('w/box.json')
        d=json.dumps(o).encode(); self.send_response(200); self.send_header('Content-Type','application/json'); self.send_header('Content-Length',str(len(d))); self.end_headers(); self.wfile.write(d)
class S(socketserver.ThreadingMixIn,http.server.HTTPServer): daemon_threads=True; allow_reuse_address=True
S(('',8443),H).serve_forever()
