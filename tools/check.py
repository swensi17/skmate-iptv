"""Проверка сборки --features check: запуск, память по дереву процессов, снимки. check.py <программа> <папка> [повторов] [файл.ts]"""
import http.server, json, os, platform, subprocess, sys, threading, time, psutil
sys.stdout.reconfigure(encoding="utf-8")
exe, out = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]); runs = int(sys.argv[3]) if len(sys.argv) > 3 else 1
clip = os.path.abspath(sys.argv[4]) if len(sys.argv) > 4 else None
os.makedirs(out, exist_ok=True); N = int(os.environ.get("SKMATE_CHECK_N", "30000")); B = "http://127.0.0.1:18080"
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
        self.send_response(200 if body else 404); self.send_header("Content-Length", str(len(body or b""))); self.end_headers(); self.wfile.write(body or b"")
    do_HEAD = do_GET
class Server(http.server.ThreadingHTTPServer):
    def handle_error(self, *a): pass
threading.Thread(target=Server(("127.0.0.1", 18080), H).serve_forever, daemon=True).start()
def mem(p):
    a = {"procs": 0, "uss": 0, "rss": 0, "private": 0, "pss": 0}; names = []
    for q in [p] + p.children(recursive=True):
        try: m = q.memory_full_info()
        except psutil.Error: continue
        a["procs"] += 1; a["uss"] += m.uss; a["rss"] += m.rss; a["private"] += getattr(m, "private", 0); a["pss"] += getattr(m, "pss", 0); names.append(f"{q.name()}:{m.uss >> 20}")
    return {k: v if k == "procs" else round(v / 1048576, 1) for k, v in a.items()} | {"by": names}
def cpu(p, sec=3):
    ps = [p] + p.children(recursive=True); f = lambda: sum(sum(q.cpu_times()[:2]) for q in ps if q.is_running()); a = f(); time.sleep(sec); return round((f() - a) / sec * 100, 1)
PID = 0
def window_shot(name):
    """Только своё окно (PrintWindow с флагом 2): чужие окна на экране в снимок не попадают."""
    import ctypes as c, struct, zlib
    from ctypes import wintypes as w
    u, g = c.WinDLL("user32"), c.WinDLL("gdi32"); found = []
    for f in (u.GetDC, u.GetWindowDC, g.CreateCompatibleDC, g.CreateCompatibleBitmap, g.SelectObject): f.restype = c.c_void_p
    g.CreateCompatibleDC.argtypes = [c.c_void_p]; g.CreateCompatibleBitmap.argtypes = [c.c_void_p, c.c_int, c.c_int]; g.SelectObject.argtypes = [c.c_void_p, c.c_void_p]
    u.PrintWindow.argtypes = [w.HWND, c.c_void_p, c.c_uint]; g.GetDIBits.argtypes = [c.c_void_p, c.c_void_p, c.c_uint, c.c_uint, c.c_void_p, c.c_void_p, c.c_uint]
    u.SetProcessDPIAware()
    @c.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def each(h, _):
        q = w.DWORD(); u.GetWindowThreadProcessId(h, c.byref(q)); r = w.RECT(); u.GetClientRect(h, c.byref(r))
        if q.value == PID and u.IsWindowVisible(h) and r.right > 300: found.append((h, r.right, r.bottom))
        return True
    u.EnumWindows(each, 0)
    if not found: return
    h, W, H = found[0]; dc = g.CreateCompatibleDC(None); bmp = g.CreateCompatibleBitmap(u.GetDC(None), W, H); g.SelectObject(dc, bmp); u.PrintWindow(h, dc, 3)
    head = struct.pack("<IiiHHIIiiII", 40, W, -H, 1, 32, 0, 0, 0, 0, 0, 0); buf = c.create_string_buffer(W * H * 4); g.GetDIBits(dc, bmp, 0, H, buf, c.create_string_buffer(head, 64), 0)
    d = buf.raw; rows = b"".join(b"\0" + bytes(x for px in range(y * W * 4, (y + 1) * W * 4, 4) for x in (d[px + 2], d[px + 1], d[px])) for y in range(H))
    part = lambda t, b: struct.pack(">I", len(b)) + t + b + struct.pack(">I", zlib.crc32(t + b))
    open(name, "wb").write(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 2, 0, 0, 0)) + part(b"IDAT", zlib.compress(rows)) + part(b"IEND", b""))
def shot(name):
    try:
        if os.name == "nt":
            window_shot(name)
        elif os.environ.get("WAYLAND_DISPLAY"): subprocess.run(["grim", name], timeout=30)
        else: subprocess.run(["import", "-window", "root", name], timeout=30)
    except Exception as e: print("снимок", e)
def close():
    """Закрыть окно как человек. Движок пишет данные на диск с задержкой, и убитый разом теряет последние секунды: это сценарий check-data.py."""
    if os.name == "nt": subprocess.run(["taskkill", "/PID", str(PID)], capture_output=True)
    elif os.environ.get("WAYLAND_DISPLAY"):
        import glob
        for s in glob.glob(os.path.join(os.environ["XDG_RUNTIME_DIR"], "sway-ipc.*.sock")): subprocess.run(["swaymsg", "-s", s, f"[pid={PID}] kill"], capture_output=True)
    else: subprocess.run(["wmctrl", "-c", "SkMate IPTV"])
# Папка data рядом с программой: проверка не трогает настоящие плейлисты и настройки.
import shutil
own = os.path.join(os.path.dirname(exe), "data"); shutil.rmtree(own, ignore_errors=True); os.makedirs(own)
def bright(name):
    """Доля сочных точек в снимке: их даёт только испытательная картинка, экраны серые."""
    from PIL import Image
    im = Image.open(name).convert("RGB"); im.thumbnail((320, 320)); d = list(im.getdata()); return round(sum(max(p) - min(p) > 150 for p in d) / len(d), 3)
def fails(n, x):
    if n == 0 and "added" not in x: yield "плейлист не добавился"
    if "list" not in x: yield "нет списка каналов"
    if len(x.get("ready", [])) < 2: yield "канал не открылся дважды"
    if any('audio: ""' in v for _, v in x.get("ready", [])): yield "нет звуковой дорожки"
    if x.get("bright_full", 0) < .5: yield "картинки не видно во весь экран"
    if x.get("bright_mini", 0) < .06: yield "картинки не видно рядом со списком"
    if " с картинкой 100%" not in x.get("scrollvideo", ""): yield "картинка пропадала при прокрутке"
    yield from (str(v) for v in x.get("errors", []) + [x[k] for k in ("error", "exit") if k in x])
res = []
for n in range(runs):
    log = os.path.join(out, f"log{n}.txt"); open(log, "w").close()
    env = os.environ | {"SKMATE_CHECK_LOG": log, "SKMATE_CHECK_T0": str(int(time.time() * 1000)), "SKMATE_CHECK_JS": os.path.join(os.path.dirname(os.path.abspath(__file__)), "check.js")}
    p = psutil.Popen([exe], env=env, stderr=open(os.path.join(out, f"err{n}.txt"), "wb")); PID = p.pid; seen, r, end = 0, {}, time.time() + 110
    while time.time() < end and p.is_running() and p.poll() is None:
        lines = open(log, encoding="utf-8", errors="replace").read().splitlines()
        for l in lines[seen:]:
            t, k, v = (l.split("\t") + ["", ""])[:3]; print(n, t, k, v[:400], flush=True)
            if k in ("main", "script", "list") and k not in r: r[k] = int(t)
            if k.startswith("scroll"): r[k] = v
            if k == "player" and "Ready" in v: r.setdefault("ready", []).append([int(t), v])
            if k == "open" : r["open"] = int(t)
            if k == "jserror" or k == "player" and "Failed" in v: r.setdefault("errors", []).append(v)
            if k in ("added", "error"): r[k] = v
            if k in ("idle", "full", "mini"):
                r["mem_" + k] = mem(p); r["cpu_" + k] = cpu(p, 2)
                f = os.path.join(out, f"{k}{n}.png"); shot(f)
                if k != "idle": r["bright_" + k] = bright(f)
            if k == "done": end = 0
        seen = len(lines); time.sleep(.1)
    shot(os.path.join(out, f"end{n}.png"))
    if p.poll() is not None: r["exit"] = p.poll()
    kids = p.children(recursive=True) if p.is_running() else []
    if "exit" not in r:
        close()
        try: p.wait(15)
        except psutil.TimeoutExpired: r.setdefault("errors", []).append("окно не закрылось")
        psutil.wait_procs(kids, 5)
    for q in kids + [p]:
        try: q.kill()
        except psutil.Error: pass
    res.append(r); print(json.dumps(r, ensure_ascii=False)); time.sleep(3)
json.dump({"os": platform.platform(), "exe_mb": round(os.path.getsize(exe) / 1048576, 1), "runs": res}, open(os.path.join(out, "itog.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
bad = [f"запуск {n + 1}: {why}" for n, x in enumerate(res) for why in fails(n, x)]
if bad: print("не прошло:", *bad, sep="\n  "); sys.exit(1)
