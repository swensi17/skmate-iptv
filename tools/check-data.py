"""Проверка данных в сборке --features check: check-data.py <программа> <папка для снимков>.
Пять запусков с одной папкой data. Первый добавляет всё, каждый следующий сверяет и меняет настройку, а между ними:
закрытие окна, вылет программы, отключение питания (программа и движок убиты разом), потеря файла localStorage."""
import gzip, http.server, json, os, shutil, subprocess, sys, threading, time, urllib.parse, zlib, psutil
sys.stdout.reconfigure(encoding="utf-8")
here = os.path.dirname(os.path.abspath(__file__)); exe, out = map(os.path.abspath, sys.argv[1:3]); os.makedirs(out, exist_ok=True)
B = "http://127.0.0.1:18090"; USER, PASS = "tester", "s e&c/ret"; seen = []; H0 = int(time.time()) // 3600 * 3600
def say(*a, **k): print(*a, **k, flush=True)
stamp = lambda s: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(s))
def guide(prefix, n, hours):
    """Телегид по каналу за раз; у Xtream получается около 100 МБ."""
    yield '<?xml version="1.0" encoding="UTF-8"?><tv>'
    for i in range(1, n + 1): yield f'<channel id="{prefix}{i}"><display-name>{"Икс" if prefix == "x" else "Канал"} {i}</display-name></channel>'
    when = [(h, stamp(H0 + h * 3600), stamp(H0 + h * 3600 + 3600)) for h in hours]
    for i in range(1, n + 1): yield "".join(f'<programme channel="{prefix}{i}" start="{a}" stop="{b}"><title>Передача {i}-{h}</title><desc>Рассказ о том, что произойдёт в этой передаче и кто в ней участвует.</desc></programme>' for h, a, b in when)
    yield "</tv>"
q = urllib.parse.quote
xlist = f'#EXTM3U\n' + "".join(f'#EXTINF:-1 tvg-id="x{i}" group-title="Группа {i % 20}",Икс {i}\n{B}/live/{q(USER)}/{q(PASS, "")}/{i}.m3u8\n' for i in range(1, 3001))
mlist = f'#EXTM3U x-tvg-url="{B}/go/epg.xml.gz"\n' + "".join(f'#EXTINF:-1 tvg-id="c{i}" group-title="Группа {i % 40}",Канал {i}\n{B}/live/{i}.ts\n' for i in range(1, 30001))
packed_guide = gzip.compress("".join(guide("c", 3000, range(-6, 24))).encode(), 1)
API = {
    "": {"user_info": {"auth": 1, "status": "Active", "max_connections": "2", "active_cons": "0"}, "server_info": {}},
    "get_vod_categories": [{"category_id": "1", "category_name": "Боевики"}], "get_series_categories": [{"category_id": "5", "category_name": "Драмы"}],
    "get_vod_streams": [{"stream_id": i, "name": f"Фильм {i}", "category_id": "1", "container_extension": "mp4", "added": "1700000000"} for i in range(1, 501)],
    "get_series": [{"series_id": i, "name": f"Сериал {i}", "category_id": "5"} for i in range(1, 51)],
    "get_series_info": {"episodes": {"1": [{"id": "9", "episode_num": 1, "title": "Серия 1", "container_extension": "mp4"}]}},
}
class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def send(self, body, status=200, **head):
        body = body if isinstance(body, bytes) else body.encode()
        self.send_response(status); self.send_header("Content-Length", str(len(body)))
        for k, v in head.items(): self.send_header(k.replace("_", "-"), v)
        self.end_headers(); self.wfile.write(body)
    def stream(self, parts, name, **head):
        """Без длины, кусками; в seen попадает, дочитали ли до конца."""
        self.send_response(200); self.send_header("Transfer-Encoding", "chunked")
        for k, v in head.items(): self.send_header(k.replace("_", "-"), v)
        self.end_headers(); n, t = 0, time.time()
        try:
            for p in parts:
                if p: self.wfile.write(b"%x\r\n" % len(p) + p + b"\r\n"); n += len(p)
            self.wfile.write(b"0\r\n\r\n"); how = "целиком"
        except OSError: how = "оборвано"; self.close_connection = True
        seen.append(f"{name} {how}"); say("сервер:", name, how, f"{n / 1e6:.1f} МБ за {time.time() - t:.1f} с")
    def slow(self):
        z = zlib.compressobj(1, zlib.DEFLATED, 31); b = mlist.encode(); step = len(b) // 4 + 1
        for i in range(0, len(b), step):
            if i: time.sleep(8)
            yield z.compress(b[i:i + step]) + z.flush(zlib.Z_SYNC_FLUSH)
        yield z.flush()
    def do_GET(self):
        u = urllib.parse.urlsplit(self.path); p, a = u.path, dict(urllib.parse.parse_qsl(u.query)); login = (a.get("username"), a.get("password")) == (USER, PASS)
        if p.startswith("/go/"): self.send("", 302, Location="/on/" + p[4:]); return
        if p.startswith("/on/"): self.send("", 301, Location=B + "/" + p[4:]); return
        if p == "/echo":
            body = self.rfile.read(int(self.headers.get("Content-Length") or 0)).decode()
            self.send(f"{self.command} {self.headers.get('User-Agent')} {self.headers.get('Referer')} {body}"); return
        if p == "/884": self.send("no", 884); return
        if p == "/endless": self.stream((time.sleep(.05) or b"x" * 1000 for _ in range(2000)), "endless"); return
        if p == "/list.m3u": self.stream(self.slow(), "list", Content_Encoding="gzip"); return
        if p == "/epg.xml.gz": self.send(packed_guide, Content_Type="application/gzip"); seen.append("epg.gz"); return
        if p in ("/get.php", "/xmltv.php", "/player_api.php"):
            seen.append(f"{p} {'вход' if login else 'отказ'}")
            if not login: self.send("", 403); return
            if p == "/get.php": self.send(xlist, Content_Type="audio/x-mpegurl"); return
            if p == "/xmltv.php": self.stream((x.encode() for x in guide("x", 3000, range(-24, 144))), "xmltv"); return
            self.send(json.dumps(API.get(a.get("action", ""), []), ensure_ascii=False), Content_Type="application/json"); return
        self.send("", 404)
    do_POST = do_GET
class Server(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
server = Server(("127.0.0.1", 18090), H); threading.Thread(target=server.serve_forever, daemon=True).start()

def shot(pid, name):
    f = os.path.join(out, name + ".png")
    if os.name != "nt": subprocess.run(["import", "-window", "root", f], timeout=30); return
    import ctypes; from PIL import ImageGrab  # весь экран: только на машине GitHub, там чужих окон нет
    ctypes.windll.user32.SetProcessDPIAware(); ImageGrab.grab().save(f)
def close(pid):
    """Закрыть как человек: крестиком."""
    if os.name != "nt": subprocess.run(["wmctrl", "-c", "SkMate IPTV"]); return
    subprocess.run(["taskkill", "/PID", str(pid)], capture_output=True)
mine = os.path.join(out, "moy-spisok.m3u8")
open(mine, "w", encoding="utf-8").write(f'#EXTM3U\n#EXTINF:-1 group-title="Свои",Из файла 1\n{B}/live/f1.ts\n#EXTINF:-1,Из файла 2\n{B}/live/f2.ts\n')
def pick(pid):
    """Нажимает Enter на строке «Выбрать файл» и вводит путь в окне системы."""
    if os.name != "nt":
        subprocess.run(["xdotool", "key", "Return"]); time.sleep(3); shot(pid, "dialog")
        # Первая косая черта открывает строку пути, и пока та появляется, следующие буквы теряются.
        subprocess.run(["xdotool", "type", mine[0]]); time.sleep(1); subprocess.run(["xdotool", "type", "--delay", "30", mine[1:]]); time.sleep(1); subprocess.run(["xdotool", "key", "Return"]); return
    import ctypes; u = ctypes.windll.user32; u.FindWindowW.restype = u.GetDlgItem.restype = ctypes.c_void_p
    u.GetDlgItem.argtypes = [ctypes.c_void_p, ctypes.c_int]; u.SendMessageW.argtypes = u.PostMessageW.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_void_p, ctypes.c_void_p]; u.SetForegroundWindow.argtypes = [ctypes.c_void_p]
    main = u.FindWindowW(None, "SkMate IPTV"); u.SetForegroundWindow(main); time.sleep(.5); u.keybd_event(13, 28, 0, 0); time.sleep(.08); u.keybd_event(13, 28, 2, 0)
    u.IsWindowVisible.argtypes = [ctypes.c_void_p]; text = ctypes.create_unicode_buffer(mine); field = 0x47C
    def dialogs():
        """Видимые окна выбора: у них есть поле имени файла. Скрытые чужие окна того же класса не считаются."""
        found = []; each = ctypes.WINFUNCTYPE(ctypes.c_int, ctypes.c_void_p, ctypes.c_void_p)
        def look(h, _):
            name = ctypes.create_unicode_buffer(20); u.GetClassNameW(ctypes.c_void_p(h), name, 20)
            if name.value == "#32770" and u.IsWindowVisible(h) and u.GetDlgItem(h, field): found.append(h)
            return 1
        u.EnumWindows(each(look), None); return found
    end = time.time() + 30; seen_it = False
    while time.time() < end:
        now = dialogs()
        if not now and seen_it: say("окно выбора закрылось"); return
        if now:
            if not seen_it: time.sleep(1.5); shot(pid, "dialog"); seen_it = True
            h = now[0]; box = u.GetDlgItem(h, field); u.SendMessageW(box, 0xC, None, ctypes.cast(text, ctypes.c_void_p)); time.sleep(.3)
            back = ctypes.create_unicode_buffer(500); u.SendMessageW(box, 0xD, 500, ctypes.cast(back, ctypes.c_void_p))
            if back.value == mine: u.PostMessageW(h, 0x111, 1, None)
            else: say("путь не вписался:", repr(back.value))
        time.sleep(1)
    for h in dialogs(): u.PostMessageW(h, 0x111, 2, None)  # отмена: пока окно открыто, программа не слышит страницу
    say("окно выбора", "не закрылось" if seen_it else "не появилось")
data = os.path.join(os.path.dirname(exe), "data"); shutil.rmtree(data, ignore_errors=True); os.makedirs(data)
bad = []; most = 0
code = open(os.path.join(here, "check-data.js"), encoding="utf-8").read()
for run in range(5):
    script = os.path.join(out, "scenario.js"); open(script, "w", encoding="utf-8").write(f"window.__run = {run};\n" + code)
    log = os.path.join(out, f"data{run}.txt"); open(log, "w").close(); end = time.time() + (480 if run == 0 else 150); n = 0; done = False
    env = os.environ | {"SKMATE_CHECK_LOG": log, "SKMATE_CHECK_T0": str(int(time.time() * 1000)), "SKMATE_CHECK_JS": script}
    p = psutil.Popen([exe], env=env, stderr=open(os.path.join(out, f"data-err{run}.txt"), "wb"))
    while time.time() < end and p.poll() is None and not done:
        lines = open(log, encoding="utf-8", errors="replace").read().splitlines()
        for l in lines[n:]:
            t, k, v = (l.split("\t") + ["", ""])[:3]; say(run, t, k, v[:700])
            if k in ("bad", "error", "jserror"): bad.append(f"запуск {run + 1}: {k} {v}")
            if k == "shot": shot(p.pid, v)
            if k == "pick": pick(p.pid)
            done |= k in ("done", "error")
        n = len(lines)
        try: most = max(most, p.memory_info().rss)
        except psutil.Error: pass
        time.sleep(.1)
    if not done: bad.append(f"запуск {run + 1}: не дошёл до конца, код {p.poll()}")
    if not done or bad: shot(p.pid, f"end{run}")
    kids = p.children(recursive=True) if p.is_running() else []
    if run in (0, 4):
        close(p.pid)
        try: say("закрылась сама, код", p.wait(15))
        except psutil.TimeoutExpired: bad.append(f"запуск {run + 1}: окно не закрылось")
        if server: server.shutdown(); server.server_close(); server = None  # дальше без сети
    if run == 1:
        p.kill(); say("вылет: движок ушёл сам" if not psutil.wait_procs(kids, 10)[1] else "вылет: движок остался")
    for x in kids + [p]:
        try: x.kill()
        except psutil.Error: pass
    psutil.wait_procs(kids + [p], 10); time.sleep(1)
    if run == 3:
        lost = [d for d, _, _ in os.walk(os.path.join(data, "web")) if os.path.basename(d).lower() in ("local storage", "localstorage")]; say("потерян:", *lost)
        for d in lost: shutil.rmtree(d)
        if not lost: bad.append("localStorage движка не найден")
    if any("error" in b or "не дошёл" in b for b in bad): break
for need in ("/get.php отказ", "/get.php вход", "/xmltv.php вход", "/player_api.php вход", "list целиком", "xmltv целиком", "endless оборвано"):
    if need not in seen: bad.append(f"сервер не видел: {need}")
journal = open(os.path.join(data, "journal.log"), encoding="utf-8", errors="replace").read(); shutil.copy(os.path.join(data, "journal.log"), out)
if any(x in journal for x in (PASS, q(PASS, ""), "username=")): bad.append("логин или пароль попал в журнал")
say("память самой программы, не больше:", most >> 20, "МБ"); say("журнал:", journal[-2500:])
if " restored " not in journal: bad.append("вторая копия хранилища ни разу не понадобилась")
if bad: say("не прошло:", *bad, sep="\n  "); sys.exit(1)
say("всё прошло")
