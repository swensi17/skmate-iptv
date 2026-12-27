"""Проверка плеера на сборке --features check: check-player.py <программа> <папка> <файл.ts> [efir obryv zapis]
Свой сервер раздаёт каналы со скоростью эфира, считает подключения, рвёт их и отвечает ошибками. Сценарий: check-player.js. Для zapis рядом с файлом.ts лежит film.mkv: две дорожки звука и субтитры."""
import http.server, json, os, select, shutil, socket, subprocess, sys, threading, time, urllib.parse
import psutil
from PIL import Image
sys.stdout.reconfigure(encoding="utf-8")
exe, out, clip = (os.path.abspath(p) for p in sys.argv[1:4]); parts = sys.argv[4:] or ["efir", "obryv", "zapis"]  # ещё ugly: только углы картинки рядом со списком
here = os.path.dirname(os.path.abspath(__file__)); os.makedirs(out, exist_ok=True)
PORT = int(os.environ.get("SKMATE_CHECK_PORT", "18090")); B = f"http://127.0.0.1:{PORT}"
TS = open(clip, "rb").read(); RATE = len(TS) / 40  # ролик длиной 40 секунд
ODD = {41: "404", 42: "403", 43: "silent", 44: "closed", 45: "garbage", 46: "hls"}

def cut(seconds=2):
    """Куски HLS: режем по опорным кадрам, в начало каждого кладём таблицы PAT и PMT."""
    head, marks, pmt = {}, [], None
    for a in range(0, len(TS), 188):
        pid = (TS[a + 1] & 31) << 8 | TS[a + 2]
        if pid == 0 and 0 not in head: head[0] = TS[a:a + 188]; pmt = (TS[a + 15] & 31) << 8 | TS[a + 16]
        elif pid == pmt and pid not in head: head[pid] = TS[a:a + 188]
        elif TS[a + 1] & 64 and TS[a + 3] & 32 and TS[a + 4] and TS[a + 5] & 64:
            pes = a + 5 + TS[a + 4]
            if TS[pes:pes + 3] == b"\0\0\1" and TS[pes + 3] == 0xE0: marks.append(a)
    marks = marks[::seconds] + [len(TS)]
    return [b"".join(head.values()) + TS[x:y] for x, y in zip(marks, marks[1:])]
PIECES = cut()
FILM = os.path.join(os.path.dirname(clip), "film.mkv"); FILM = open(FILM, "rb").read() if os.path.exists(FILM) else b""

class Net:
    """Подключения к каналам: кто открыт, с какой минуты и до какой."""
    lock = threading.Lock(); on = True; seen = []; epoch = 0
    @classmethod
    def begin(cls, name):
        with cls.lock: c = {"name": name, "from": time.time(), "to": None, "epoch": cls.epoch}; cls.seen.append(c); return c
    @classmethod
    def drop(cls):
        with cls.lock: cls.epoch += 1
    @classmethod
    def state(cls):
        with cls.lock: seen = [dict(c) for c in cls.seen]
        now = time.time(); most = 0
        for i, a in enumerate(seen):
            for b in seen[i + 1:]: most = max(most, min(a["to"] or now, b["to"] or now) - max(a["from"], b["from"]))
        return {"total": len(seen), "open": [c["name"] for c in seen if not c["to"]], "names": [c["name"] for c in seen], "overlap": round(most * 1000)}

def gone(s):
    try: return bool(select.select([s], [], [], 0)[0]) and s.recv(1, socket.MSG_PEEK) == b""
    except OSError: return True

class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def answer(self, code, body=b"", kind="text/plain"):
        self.send_response(code); self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_GET(self):
        path, _, query = self.path.partition("?"); q = dict(urllib.parse.parse_qsl(query)); name = path.rsplit("/", 1)[-1]
        if path == "/pl.m3u":
            url = lambda i: "http://127.0.0.1:9/live/44.ts" if ODD.get(i) == "closed" else f"{B}/hls/{i}.m3u8" if ODD.get(i) == "hls" else f"{B}/live/{i}.ts"
            return self.answer(200, ("#EXTM3U\n" + "\n".join(f'#EXTINF:-1 group-title="Группа",Канал {i} {ODD.get(i, "")}\n{url(i)}' for i in range(1, 61))).encode())
        if path.startswith("/ctl/"): return self.answer(200, json.dumps(control(name, q), ensure_ascii=False).encode(), "application/json")
        if not Net.on: self.close_connection = True; self.connection.close(); return
        if path.startswith("/hls/"): return self.hls(name)
        if path == "/film.mkv": return self.film()
        if path.startswith("/event/"):  # запись передачи, которая ещё идёт: конца у списка нет
            if name.endswith(".ts"): return self.answer(200, PIECES[int(name[:-3])], "video/mp2t")
            return self.answer(200, ("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n" + "\n".join(f"#EXTINF:2.0,\n{n}.ts" for n in range(18))).encode(), "application/vnd.apple.mpegurl")
        if path.startswith("/live/"): return self.live(int(name.split(".")[0]))
        self.answer(404)
    def hls(self, name):
        if name.endswith(".ts"): return self.answer(200, PIECES[int(name[:-3]) % len(PIECES)], "video/mp2t")
        last = int(time.time() / 2); first = last - 6; lines = ["#EXTM3U", "#EXT-X-VERSION:3", "#EXT-X-TARGETDURATION:2", f"#EXT-X-MEDIA-SEQUENCE:{first}", f"#EXT-X-DISCONTINUITY-SEQUENCE:{(first - 1) // len(PIECES)}"]
        for n in range(first, last): lines += (["#EXT-X-DISCONTINUITY"] if n % len(PIECES) == 0 else []) + ["#EXTINF:2.0,", f"{n}.ts"]
        self.answer(200, "\n".join(lines).encode(), "application/vnd.apple.mpegurl")
    def film(self):
        r = self.headers.get("Range"); a, _, b = (r or "bytes=0-").split("=")[1].partition("-"); a = int(a); b = int(b or len(FILM) - 1)
        self.send_response(206 if r else 200); self.send_header("Content-Type", "video/x-matroska"); self.send_header("Accept-Ranges", "bytes"); self.send_header("Content-Length", str(b + 1 - a))
        if r: self.send_header("Content-Range", f"bytes {a}-{b}/{len(FILM)}")
        self.end_headers()
        try: self.wfile.write(FILM[a:b + 1])
        except OSError: pass
    def live(self, i):
        c = Net.begin(i); odd = ODD.get(i)
        try:
            if odd and odd.isdigit(): return self.answer(int(odd))
            if odd == "silent":
                while not gone(self.connection): time.sleep(.05)
                return
            self.close_connection = True
            self.send_response(200); self.send_header("Content-Type", "video/mp2t"); self.send_header("Connection", "close"); self.end_headers()
            if odd == "garbage": self.wfile.write(os.urandom(1 << 20)); return
            begun, sent = time.time(), 0
            while Net.on and c["epoch"] == Net.epoch and not gone(self.connection):
                due = int((time.time() - begun + 1.5) * RATE) // 188 * 188
                while sent < due:
                    a = sent % len(TS); n = min(188 * 56, due - sent, len(TS) - a); self.connection.sendall(TS[a:a + n]); sent += n
                time.sleep(.02)
        except OSError: pass
        finally: c["to"] = time.time()
class Server(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass

APP = None; LOG = ""
def windows_api():
    import ctypes as c
    from ctypes import wintypes as w
    u, g = c.WinDLL("user32"), c.WinDLL("gdi32"); u.SetProcessDPIAware(); found = []
    @c.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def each(h, _):
        q = w.DWORD(); u.GetWindowThreadProcessId(w.HWND(h), c.byref(q)); r = w.RECT(); u.GetClientRect(w.HWND(h), c.byref(r))
        if q.value == APP.pid and u.IsWindowVisible(w.HWND(h)) and r.right > 300: found.append((h, r.right, r.bottom))
        return True
    u.EnumWindows(each, 0); h, W, H = found[0]; return c, w, u, g, w.HWND(h), W, H
def window_shot(name):
    """Только своё окно: PrintWindow, чужие окна в снимок не попадают."""
    import struct
    c, w, u, g, h, W, H = windows_api(); P = c.c_void_p
    for f in (u.GetDC, g.CreateCompatibleDC, g.CreateCompatibleBitmap, g.SelectObject): f.restype = P
    g.CreateCompatibleDC.argtypes = [P]; g.CreateCompatibleBitmap.argtypes = [P, c.c_int, c.c_int]; g.SelectObject.argtypes = [P, P]; u.ReleaseDC.argtypes = [P, P]; g.DeleteDC.argtypes = [P]; g.DeleteObject.argtypes = [P]
    u.PrintWindow.argtypes = [w.HWND, P, c.c_uint]; g.GetDIBits.argtypes = [P, P, c.c_uint, c.c_uint, P, P, c.c_uint]
    screen = u.GetDC(None); dc = g.CreateCompatibleDC(screen); bmp = g.CreateCompatibleBitmap(screen, W, H); g.SelectObject(dc, bmp); u.PrintWindow(h, dc, 3)
    head = c.create_string_buffer(struct.pack("<IiiHHIIiiII", 40, W, -H, 1, 32, 0, 0, 0, 0, 0, 0), 64); buf = c.create_string_buffer(W * H * 4); g.GetDIBits(dc, bmp, 0, H, buf, head, 0)
    g.DeleteDC(dc); g.DeleteObject(bmp); u.ReleaseDC(None, screen)
    Image.frombuffer("RGB", (W, H), buf.raw, "raw", "BGRX", 0, 1).save(name)
def run(*a): return subprocess.run(a, capture_output=True, text=True, timeout=20).stdout
def x11_window(): return run("xdotool", "search", "--onlyvisible", "--name", "SkMate IPTV").split()[-1]
def window_size():
    """Размер окна у самой системы, а не со слов страницы."""
    if os.name == "nt": return list(windows_api()[-2:])
    if os.environ.get("WAYLAND_DISPLAY"):
        todo = [json.loads(run("swaymsg", "-t", "get_tree", "-r"))]
        while todo:
            n = todo.pop(); todo += n.get("nodes", []) + n.get("floating_nodes", [])
            if n.get("pid") and "SkMate" in (n.get("name") or ""): return [n["rect"]["width"], n["rect"]["height"]]
    g = dict(l.split("=") for l in run("xdotool", "getwindowgeometry", "--shell", x11_window()).split()); return [int(g["WIDTH"]), int(g["HEIGHT"])]
def shot(name):
    if os.name == "nt": window_shot(name)
    elif os.environ.get("WAYLAND_DISPLAY"): w, h = window_size(); run("grim", "-g", f"0,0 {w}x{h}", name)
    else: run("import", "-window", x11_window(), name)
def resize(w, h):
    if os.name == "nt":
        c, wt, u, g, win, W, H = windows_api(); r = wt.RECT(); u.GetWindowRect(win, c.byref(r)); u.SetWindowPos(win, None, 0, 0, r.right - r.left - W + w, r.bottom - r.top - H + h, 0x16)
    elif os.environ.get("WAYLAND_DISPLAY"): run("swaymsg", f"[title=SkMate.*] floating enable, resize set {w} {h}, move absolute position 0 0")
    else: run("xdotool", "windowsize", "--sync", x11_window(), str(w), str(h))
def picture(name, box):
    """Стоит ли картинка ровно в `box` (доли ширины окна): слева у ролика красная полоса, справа голубая, вокруг поля."""
    im = Image.open(name).convert("RGB"); W, H = im.size; x, y, w, h = (v * W for v in box); k = min(w / 16, h / 9); x += (w - 16 * k) / 2; y += (h - 9 * k) / 2; w, h = 16 * k, 9 * k
    def share(px, want):
        got = [im.getpixel((int(px), int(y + h * p / 100))) for p in range(20, 61, 2) if int(y + h * p / 100) < H] if 0 <= px < W else []
        return round(sum(want(*p) for p in got) / max(1, len(got)), 2)
    red = lambda r, g, b: r > 120 and g < 90 and b < 90; cyan = lambda r, g, b: r < 90 and g > 120 and b > 120
    def above(py):  # по красной полосе: левая шестая часть ролика
        got = [im.getpixel((int(x + w * p / 100), int(py))) for p in range(3, 15)] if 0 <= py < H else []
        return round(sum(red(*p) for p in got) / max(1, len(got)), 2)
    # Скруглены ли углы: цвет ролика в самом углу значит, что страница над картинкой не нарисована.
    square = [n for n, px, py, c in (("левый верхний", x + 2, y + 2, red), ("правый верхний", x + w - 3, y + 2, cyan)) if px < W and py < H and c(*im.getpixel((int(px), int(py))))]
    edge = max(4, w * .012)
    return {"window": [W, H], "left": share(x + edge, red), "right": share(x + w - edge, cyan), "out_left": share(x - 4, red), "out_right": share(x + w + 4, cyan), "out_top": above(y - 4), "out_bottom": above(y + h + 4), "fits": y + h <= H + 2, "square": square}
def control(name, q):
    if name == "state": return Net.state()
    if name == "reset":
        with Net.lock: Net.seen[:] = [c for c in Net.seen if not c["to"]]
    if name == "drop": Net.drop()
    if name == "net": Net.on = q["on"] == "1"
    if name == "report": return ([l.split("\t")[2] for l in open(LOG, encoding="utf-8", errors="replace").read().splitlines() if "\treport\t" in l] or [""])[-1]
    if name == "size": resize(int(q["w"]), int(q["h"]))
    if name == "window": return {"size": window_size()}
    if name == "shot":
        try:
            f = os.path.join(out, q["name"] + ".png"); shot(f); return picture(f, [float(v) for v in q["box"].split(",")]) if "box" in q else {}
        except Exception as e: return {"error": repr(e)}
    return {}

threading.Thread(target=Server(("127.0.0.1", PORT), H).serve_forever, daemon=True).start()
# Папка data рядом с программой: проверка не трогает настоящие плейлисты и настройки.
own = os.path.join(os.path.dirname(exe), "data"); bad = []
for part in parts:
    if os.path.isdir(own) and not os.path.exists(os.path.join(own, "check")): sys.exit(f"в {own} чужие данные: проверка их не трогает")
    shutil.rmtree(own, ignore_errors=True); os.makedirs(own); open(os.path.join(own, "check"), "w").close()
    Net.on = True; Net.seen.clear(); LOG = os.path.join(out, part + ".txt"); open(LOG, "w").close(); js = os.path.join(out, part + ".js")
    open(js, "w", encoding="utf-8").write(f'const PART = "{part}", BASE = "{B}";\n' + open(os.path.join(here, "check-player.js"), encoding="utf-8").read())
    env = os.environ | {"SKMATE_CHECK_LOG": LOG, "SKMATE_CHECK_T0": str(int(time.time() * 1000)), "SKMATE_CHECK_JS": js}
    APP = psutil.Popen([exe], env=env, stderr=open(os.path.join(out, part + "-err.txt"), "wb")); seen, done, end = 0, False, time.time() + 200
    while time.time() < end and not done and APP.poll() is None:
        lines = open(LOG, encoding="utf-8", errors="replace").read().splitlines()
        for l in lines[seen:]:
            t, k, v = (l.split("\t") + ["", ""])[:3]; print(part, t, k, v[:500], flush=True)
            if k in ("bad", "error", "jserror"): bad.append(f"{part}: {v}")
            done |= k == "done"
        seen = len(lines); time.sleep(.1)
    if APP.poll() is not None: bad.append(f"{part}: программа закрылась с кодом {APP.poll()}")
    elif not done: bad.append(f"{part}: сценарий не дошёл до конца")
    if APP.poll() is None:
        for q in APP.children(recursive=True) + [APP]:
            try: q.kill()
            except psutil.Error: pass
    psutil.wait_procs([APP], timeout=5); time.sleep(1)
    journal = os.path.join(own, "journal.log")
    if os.path.exists(journal): shutil.copy(journal, os.path.join(out, part + "-journal.txt"))
if bad: print("не прошло:", *bad, sep="\n  "); sys.exit(1)
print("всё прошло")
