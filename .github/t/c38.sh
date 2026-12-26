#!/bin/bash
# inside ubuntu:16.04 with Chromium of the LG sets of 2016: does it open what the phone sealed, before the fix and after
apt-get update -qq >/dev/null; apt-get install -y -qq xvfb libgtk2.0-0 libnss3 libgconf-2-4 libxss1 libasound2 libxtst6 libcups2 libgcrypt20 python3 libgnome-keyring0 libpango1.0-0 >/dev/null 2>&1
ln -s /lib/x86_64-linux-gnu/libudev.so.1 /lib/x86_64-linux-gnu/libudev.so.0; cd /w/c38; ldd chrome-linux/chrome | grep "not found"
PYTHONIOENCODING=utf8 python3 - <<'P' &
import http.server, socketserver
class T(socketserver.ThreadingMixIn, http.server.HTTPServer): daemon_threads=True
class H(http.server.SimpleHTTPRequestHandler):
    def do_POST(s):
        t=s.rfile.read(int(s.headers['Content-Length'])).decode(); print('CHECK webos3',t,flush=True); s.send_response(200); s.end_headers()
    def log_message(s,*a): print("CHECK-req",a[1:],flush=True)
T(('127.0.0.1',8000),H).serve_forever()
P
sleep 1; timeout 40 xvfb-run -a chrome-linux/chrome --no-sandbox --no-first-run --disable-gpu --user-data-dir=/tmp/p http://127.0.0.1:8000/t.html 2>&1 | tail -8; exit 0
