"""Проверка собранного файла: check-paket.py <папка для снимков> <имя> <папка данных> <файл.ts> <команда...>
В папке данных уже лежит плейлист «из файла» от прошлой сборки. Программа должна открыть его, включить канал по Enter и закрыться, и так дважды."""
import http.server, os, subprocess, sys, threading, time, psutil
from PIL import Image
sys.stdout.reconfigure(encoding="utf-8")
if sys.argv[1] == "--no-webview":
    import ctypes; from PIL import ImageGrab
    os.makedirs(sys.argv[2], exist_ok=True); p = subprocess.Popen([sys.argv[3]]); u = ctypes.windll.user32; u.FindWindowW.restype = ctypes.c_void_p; end = time.time() + 20
    while not (h := u.FindWindowW("#32770", "SkMate IPTV")) and time.time() < end and p.poll() is None: time.sleep(.2)
    time.sleep(1); ImageGrab.grab().save(os.path.join(sys.argv[2], "bez-webview2.png")); code = p.poll()
    if code is None: p.kill()
    print("сообщение есть" if h else f"сообщения нет, код {code}"); sys.exit(0 if h else 1)
out, name, data, clip = [os.path.abspath(sys.argv[1]), sys.argv[2], sys.argv[3], os.path.abspath(sys.argv[4])]; cmd = sys.argv[5:]; os.makedirs(out, exist_ok=True)
sent = {}; win = os.name == "nt"
class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def do_GET(self):
        if not self.path.startswith("/live/"): self.send_response(404); self.send_header("Content-Length", "0"); self.end_headers(); return
        size = os.path.getsize(clip); r = self.headers.get("Range"); a = int(r.split("=")[1].split("-")[0]) if r else 0
        self.send_response(206 if r else 200); self.send_header("Content-Type", "video/mp2t"); self.send_header("Accept-Ranges", "bytes"); self.send_header("Content-Length", str(size - a))
        if r: self.send_header("Content-Range", f"bytes {a}-{size - 1}/{size}")
        self.end_headers()
        try:
            with open(clip, "rb") as f:
                f.seek(a)
                while b := f.read(1 << 16): self.wfile.write(b); sent[self.path] = sent.get(self.path, 0) + len(b)
        except OSError: pass
class Server(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
threading.Thread(target=Server(("127.0.0.1", 18090), H).serve_forever, daemon=True).start()
def shot(what):
    f = os.path.join(out, f"{name}-{what}.png")
    if win:
        import ctypes; from PIL import ImageGrab  # весь экран: только на машине GitHub
        ctypes.windll.user32.SetProcessDPIAware(); ImageGrab.grab().save(f)
    else: subprocess.run(["import", "-window", "root", f], timeout=60)
    im = Image.open(f).convert("RGB"); im.thumbnail((320, 320)); d = [im.getpixel((x, y)) for y in range(im.height) for x in range(im.width)]
    return round(sum(max(p) - min(p) > 150 for p in d) / len(d), 3), len(set(d))
def ours():
    """Живые процессы программы. Завершённый, у которого ещё не спросили код выхода, живым не считается."""
    return [q for q in psutil.process_iter(["name", "status"]) if "skmate-iptv" in (q.info["name"] or "") and q.info["status"] != psutil.STATUS_ZOMBIE]
def windows():
    if not win: return subprocess.run(["xdotool", "search", "--onlyvisible", "--name", "SkMate IPTV"], capture_output=True, text=True).stdout.split()
    import ctypes as c; from ctypes import wintypes as w
    u = c.windll.user32; pids = {q.pid for q in ours()}; found = []
    @c.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def each(h, _):
        q = w.DWORD(); u.GetWindowThreadProcessId(h, c.byref(q)); r = w.RECT(); u.GetClientRect(h, c.byref(r))
        if q.value in pids and u.IsWindowVisible(h) and r.right > 300: found.append(h)
        return True
    u.EnumWindows(each, 0); return found
def enter():
    if not win: subprocess.run(["xdotool", "windowactivate", "--sync", windows()[-1], "key", "Return"]); return
    import ctypes; u = ctypes.windll.user32; u.SetForegroundWindow(windows()[0]); time.sleep(.5); u.keybd_event(13, 28, 0, 0); time.sleep(.08); u.keybd_event(13, 28, 2, 0)
def close():
    if not win:
        subprocess.run(["wmctrl", "-c", "SkMate IPTV"]); return
    import ctypes; ctypes.windll.user32.PostMessageW(windows()[0], 0x10, 0, 0)
def until(look, sec):
    end = time.time() + sec
    while time.time() < end:
        if x := look(): return x
        time.sleep(.2)
bad = []; err = open(os.path.join(out, name + "-err.txt"), "wb")
def turn(n):
    """Открыть, увидеть список, включить канал, закрыть."""
    sent.clear(); t = time.time(); p = subprocess.Popen(cmd, stdout=err, stderr=err)
    if not until(windows, 60): bad.append(f"запуск {n}: окна нет"); return
    print(name, f"запуск {n}: окно через {time.time() - t:.1f} с", flush=True); time.sleep(15); print("список:", shot(f"spisok{n}"))
    # Поверх списка может стоять приглашение в Telegram: первый Enter закрывает его, канал включает следующий.
    for _ in range(3):
        enter()
        if until(lambda: sent, 6): break
    if not until(lambda: sent.get("/live/f1.ts", 0) > 3_000_000, 30): bad.append(f"запуск {n}: канал из сохранённого плейлиста не открылся: {sent}")
    time.sleep(6); b = shot(f"kanal{n}"); print("канал:", b, sent)
    if b[0] < .3: bad.append(f"запуск {n}: картинки не видно: {b}")
    if not win and n == 1:
        try: maps = "".join(open(f"/proc/{q.pid}/maps").read() for q in ours()).splitlines()
        except OSError as e: maps = []; print("библиотеки не видны:", e)
        for lib in ("libmpv", "libwebkit2gtk", "libjack", "libpipewire", "libasound"): print(f"{lib}:", {l.split()[-1] for l in maps if lib in l})
    if not ours(): bad.append(f"запуск {n}: программа упала")
    close()
    if until(lambda: not ours(), 20) is None: bad.append(f"запуск {n}: не закрылась"); print("окна после закрытия:", windows(), [(q.pid, q.info) for q in ours()], flush=True)
    else:
        try: code = p.wait(20)
        except subprocess.TimeoutExpired: code = "нет"
        print("закрылась, код", code)
        if code: bad.append(f"запуск {n}: закрылась с кодом {code}")
    for q in ours(): q.kill()
    time.sleep(2)
for n in (1, 2): turn(n)
j = os.path.join(data, "journal.log"); print("журнал:", open(j, encoding="utf-8", errors="replace").read()[-600:] if os.path.exists(j) else "нет")
if not os.path.exists(j): bad.append("данные не там, где ждали")
if bad: print("не прошло:", *bad, sep="\n  "); sys.exit(1)
print(name, "прошло")
