"""Замер пробы: запуск, память по дереву процессов, снимки. zamer.py <программа> <папка> [повторов] [файл.ts]"""
import http.server, json, os, platform, subprocess, sys, threading, time, psutil
exe, out = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]); runs = int(sys.argv[3]) if len(sys.argv) > 3 else 1
clip = os.path.abspath(sys.argv[4]) if len(sys.argv) > 4 else None
os.makedirs(out, exist_ok=True); N = int(os.environ.get("PROBA_N", "30000")); B = "http://127.0.0.1:18080"
NAMES = ["Канал {} HD", "Канал {} قناة الجزيرة الإخبارية", "Канал {} 中央电视台综合频道", "Канал {} Первый развлекательный о путешествиях и природе"]
pl = f'#EXTM3U x-tvg-url="{B}/epg.xml"\n' + "\n".join(f'#EXTINF:-1 tvg-id="c{i}" group-title="Группа {i % 40}",{NAMES[i % 4].format(i)}\n{B}/live/{i}.ts' for i in range(1, N + 1))
def epg():
    t = int(time.time()) // 3600 * 3600; f = lambda s: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(s)); yield "<tv>"
    for i in range(1, 1001): yield f'<channel id="c{i}"><display-name>Канал {i}</display-name></channel>'
    for i in range(1, 1001):
        for h in range(-6, 24): yield f'<programme channel="c{i}" start="{f(t + h * 3600)}" stop="{f(t + h * 3600 + 3600)}"><title>Передача {i}-{h}</title><desc>Рассказ о том, что произойдёт в этой передаче и кто в ней участвует.</desc></programme>'
    yield "</tv>"
guide = "".join(epg()).encode(); pl = pl.encode()
class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_GET(self):
        p = self.path
        if p.startswith("/live") and clip:
            size = os.path.getsize(clip); a = 0; r = self.headers.get("Range")
            if r: a = int(r.split("=")[1].split("-")[0])
            self.send_response(206 if r else 200); self.send_header("Content-Length", str(size - a)); self.send_header("Accept-Ranges", "bytes"); self.send_header("Content-Type", "video/mp2t")
            if r: self.send_header("Content-Range", f"bytes {a}-{size - 1}/{size}")
            self.end_headers()
            try:
                with open(clip, "rb") as f:
                    f.seek(a)
                    while b := f.read(1 << 17): self.wfile.write(b)
            except OSError: pass
            return
        body = pl if p.startswith("/pl") else guide if p.startswith("/epg") else None
        self.send_response(200 if body else 404); self.send_header("Access-Control-Allow-Origin", "*"); self.send_header("Content-Length", str(len(body or b""))); self.end_headers(); self.wfile.write(body or b"")
    do_HEAD = do_GET
threading.Thread(target=http.server.ThreadingHTTPServer(("127.0.0.1", 18080), H).serve_forever, daemon=True).start()
def mem(p):
    a = {"procs": 0, "uss": 0, "rss": 0, "private": 0, "pss": 0}; names = []
    for q in [p] + p.children(recursive=True):
        try: m = q.memory_full_info()
        except psutil.Error: continue
        a["procs"] += 1; a["uss"] += m.uss; a["rss"] += m.rss; a["private"] += getattr(m, "private", 0); a["pss"] += getattr(m, "pss", 0); names.append(f"{q.name()}:{m.uss >> 20}")
    return {k: v if k == "procs" else round(v / 1048576, 1) for k, v in a.items()} | {"by": names}
def cpu(p, sec=3):
    ps = [p] + p.children(recursive=True); f = lambda: sum(sum(q.cpu_times()[:2]) for q in ps if q.is_running()); a = f(); time.sleep(sec); return round((f() - a) / sec * 100, 1)
def shot(name):
    try:
        if os.name == "nt":
            subprocess.run(["powershell", "-NoProfile", "-c", "Add-Type -A System.Windows.Forms,System.Drawing;$b=[Windows.Forms.Screen]::PrimaryScreen.Bounds;$i=New-Object Drawing.Bitmap $b.Width,$b.Height;[Drawing.Graphics]::FromImage($i).CopyFromScreen(0,0,0,0,$i.Size);$i.Save('%s')" % name.replace("'", "''")], timeout=30)
        elif os.environ.get("WAYLAND_DISPLAY"): subprocess.run(["grim", name], timeout=30)
        else: subprocess.run(["import", "-window", "root", name], timeout=30)
    except Exception as e: print("снимок", e)
res = []
for n in range(runs):
    log = os.path.join(out, f"log{n}.txt"); open(log, "w").close()
    env = os.environ | {"PROBA_LOG": log, "PROBA_T0": str(int(time.time() * 1000)), "PROBA_JS": os.path.join(os.path.dirname(os.path.abspath(__file__)), "seed.js"), "PROBA_PL": B + "/pl.m3u", "PROBA_EPG": B + "/epg.xml", "PROBA_LIVE": B + "/live/1.ts"}
    p = psutil.Popen([exe], env=env, stderr=open(os.path.join(out, f"err{n}.txt"), "wb")); seen, r, end = 0, {}, time.time() + 150
    while time.time() < end and p.is_running() and p.poll() is None:
        lines = open(log, encoding="utf-8", errors="replace").read().splitlines()
        for l in lines[seen:]:
            t, k, v = (l.split("\t") + ["", ""])[:3]; print(n, t, k, v[:400], flush=True)
            if k in ("main", "window", "script", "list", "picture") and k not in r: r[k] = int(t)
            if k.startswith("scroll"): r[k] = v
            if k == "facts": r["facts"] = v
            if k in ("idle", "full", "mini"):
                r["mem_" + k] = mem(p); r["cpu_" + k] = cpu(p, 2)
                if n == 0: shot(os.path.join(out, k + ".png"))
            if k == "done": end = 0
        seen = len(lines); time.sleep(.1)
    if n == 0: shot(os.path.join(out, "end.png"))
    if p.poll() is not None: r["exit"] = p.poll()
    for q in p.children(recursive=True) + [p] if p.is_running() else []:
        try: q.kill()
        except psutil.Error: pass
    res.append(r); print(json.dumps(r, ensure_ascii=False)); time.sleep(3)
json.dump({"os": platform.platform(), "exe_mb": round(os.path.getsize(exe) / 1048576, 1), "runs": res}, open(os.path.join(out, "itog.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
