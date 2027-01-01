"""Окно и экраны собранной программы (--features check): настоящая мышь и клавиатура, снимки каждого экрана.
check-ui.py <программа> <папка> <часть> <hd.ts>; части: spisok, pleer, okno, udobno, ekrany, ekrany1080, lite"""
import ctypes, http.server, json, os, queue, re, shutil, subprocess, sys, threading, time, psutil
sys.stdout.reconfigure(encoding="utf-8")
exe, out, part, clip = os.path.abspath(sys.argv[1]), os.path.abspath(sys.argv[2]), sys.argv[3], os.path.abspath(sys.argv[4])
os.makedirs(out, exist_ok=True); WIN = os.name == "nt"; B = "http://127.0.0.1:18090"; N = 3000
data = os.path.join(os.path.dirname(exe), "data"); shutil.rmtree(data, ignore_errors=True); os.makedirs(data)
NAMES = ["Канал {} HD", "Канал {} Новости", "Канал {} Кино", "Канал {} Первый развлекательный о путешествиях и природе"]
pl = (f'#EXTM3U x-tvg-url="{B}/epg.xml"\n' + "\n".join(f'#EXTINF:-1 tvg-id="c{i}" catchup="default" catchup-days="3" catchup-source="{B}/live/{i}.ts?utc=${{start}}" group-title="Группа {i % 12}",{NAMES[i % 4].format(i)}\n{B}/live/{i}.ts' for i in range(1, N + 1))).encode()
def epg():
    t = int(time.time()) // 3600 * 3600; f = lambda s: time.strftime("%Y%m%d%H%M%S +0000", time.gmtime(s)); yield "<tv>"
    for i in range(1, 301): yield f'<channel id="c{i}"><display-name>Канал {i}</display-name></channel>'
    for i in range(1, 301):
        for h in range(-12, 24): yield f'<programme channel="c{i}" start="{f(t + h * 3600)}" stop="{f(t + h * 3600 + 3600)}"><title>Передача {i}-{h}</title><desc>Рассказ о том, что произойдёт в этой передаче.</desc></programme>'
    yield "</tv>"
guide = "".join(epg()).encode(); now, answers = {}, queue.Queue(); seen = []; polls = [0]
class H(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *a): pass
    def send(self, body, code=200):
        self.send_response(code); self.send_header("Content-Length", str(len(body))); self.end_headers(); self.wfile.write(body)
    def do_POST(self):
        a = json.loads(self.rfile.read(int(self.headers.get("Content-Length") or 0))); self.send(b"{}")
        if a["n"] == now.get("n"): now.clear(); answers.put(a)
    def do_GET(self):
        p = self.path
        if p.startswith("/cmd"):
            polls[0] += 1; return self.send(json.dumps(dict(now)).encode()) # просьба висит, пока на неё не ответят
        if p.startswith("/live"):
            seen.append(p); size = os.path.getsize(clip); r = self.headers.get("Range"); a = int(r.split("=")[1].split("-")[0]) if r else 0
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
        self.send(body or b"", 200 if body else 404)
class Server(http.server.ThreadingHTTPServer):
    daemon_threads = True
    def handle_error(self, *a): pass
threading.Thread(target=Server(("127.0.0.1", 18090), H).serve_forever, daemon=True).start()

bad, shots, num = [], [], 0
def say(ok, what, more=""):
    print("да " if ok else "НЕТ", what, more, flush=True)
    if not ok: bad.append(f"{what} {more}".strip())
    return ok
def js(code, wait=15):
    global num; num += 1
    now.update(n=num, js=code); end = time.time() + wait; before = polls[0]
    while time.time() < end:
        try: a = answers.get(timeout=.2)
        except queue.Empty:
            if app.poll() is not None: raise SystemExit(f"программа закрылась: {app.poll()}")
            continue
        if a["n"] == num: return a["v"]
    raise TimeoutError(f"страница не ответила: {code[:80]} · спрашивала {polls[0] - before} раз · {state()}")
def until(code, wait=10):
    end = time.time() + wait; v = None
    while time.time() < end:
        v = js(code)
        if v and not (isinstance(v, dict) and "bad" in v): return v
        time.sleep(.15)
    return None

if WIN:
    from ctypes import wintypes as w
    u, g = ctypes.WinDLL("user32"), ctypes.WinDLL("gdi32"); u.SetProcessDpiAwarenessContext(ctypes.c_void_p(-4)) # точки настоящие при любом масштабе
    VK = {"Up": 38, "Down": 40, "Left": 37, "Right": 39, "Return": 13, "Escape": 27, "BackSpace": 8, "space": 32, "F11": 122, "alt": 18, "ctrl": 17, "Home": 36, "plus": 0xBB, "minus": 0xBD}
    class KI(ctypes.Structure): _fields_ = [("vk", w.WORD), ("scan", w.WORD), ("flags", w.DWORD), ("time", w.DWORD), ("extra", ctypes.c_size_t), ("pad", ctypes.c_ulong * 2)]
    class INPUT(ctypes.Structure): _fields_ = [("type", w.DWORD), ("ki", KI)]
    def hwnd():
        found = []
        @ctypes.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
        def each(h, _):
            q = w.DWORD(); u.GetWindowThreadProcessId(h, ctypes.byref(q)); r = w.RECT(); u.GetClientRect(h, ctypes.byref(r))
            if q.value == app.pid and u.IsWindowVisible(h) and r.right > 300: found.append(h)
            return True
        u.EnumWindows(each, 0); return found[0] if found else None
    def client():
        h = hwnd(); r, p = w.RECT(), w.POINT(0, 0); u.GetClientRect(h, ctypes.byref(r)); u.ClientToScreen(h, ctypes.byref(p)); return p.x, p.y, r.right, r.bottom
    def send(vk=0, scan=0, flags=0):
        i = INPUT(1, KI(vk, scan, flags, 0, 0)); u.SendInput(1, ctypes.byref(i), ctypes.sizeof(INPUT))
    def move(x, y):
        X, Y, W, H = client(); a, b = int(X + x * W), int(Y + y * H); u.SetCursorPos(a - 9, b - 5); time.sleep(.05)
        for _ in range(3): u.mouse_event(1, 3, 2, 0, 0); time.sleep(.02)
        u.SetCursorPos(a, b); time.sleep(.1)
    def button(n=1, times=1):
        d, up = {1: (2, 4), 3: (8, 16)}[n]
        for _ in range(times): u.mouse_event(d, 0, 0, 0, 0); time.sleep(.03); u.mouse_event(up, 0, 0, 0, 0); time.sleep(.06)
    def wheel(steps): # вниз: больше нуля
        for _ in range(abs(steps)): u.mouse_event(0x800, 0, 0, ctypes.c_ulong(-120 if steps > 0 else 120).value, 0); time.sleep(.06)
    def key(combo):
        ks = [VK.get(k) or ord(k.upper()) for k in combo.split("+")]
        ext = lambda v: 1 if v in (37, 38, 39, 40, 36) else 0
        for v in ks: send(v, u.MapVirtualKeyW(v, 0), ext(v))
        time.sleep(.04)
        for v in reversed(ks): send(v, u.MapVirtualKeyW(v, 0), 2 | ext(v))
        time.sleep(.08)
    def typed(s):
        for ch in s: send(0, ord(ch), 4); send(0, ord(ch), 6); time.sleep(.02)
    def clipboard(s): subprocess.run(["powershell", "-NoProfile", "-Command", "Set-Clipboard -Value $env:CLIP"], env=os.environ | {"CLIP": s}, timeout=30)
    def close(): u.PostMessageW(hwnd(), 0x10, 0, 0)
    def scale(percent):
        """Масштаб экрана, как в параметрах Windows: шаги от рекомендованного. Возвращает тот, что получился."""
        n, m = w.UINT(), w.UINT(); u.GetDisplayConfigBufferSizes(2, ctypes.byref(n), ctypes.byref(m))
        paths, modes = ctypes.create_string_buffer(72 * n.value), ctypes.create_string_buffer(64 * m.value); u.QueryDisplayConfig(2, ctypes.byref(n), paths, ctypes.byref(m), modes, None)
        import struct
        who = paths.raw[:12]; info = ctypes.create_string_buffer(struct.pack("<iI", -3, 32) + who + bytes(12), 32)
        if u.DisplayConfigGetDeviceInfo(info): return None
        low, _, high = struct.unpack("<iii", info.raw[20:32]); steps = [100, 125, 150, 175, 200, 225, 250, 300, 350, 400, 450, 500]
        to = max(low, min(high, low + steps.index(percent))); u.DisplayConfigSetDeviceInfo(ctypes.create_string_buffer(struct.pack("<iI", -4, 24) + who + struct.pack("<i", to), 24)); time.sleep(2)
        return steps[to - low]
    def dropped(path):
        """Настоящее перетаскивание: маленькое окно отдаёт файл, как проводник, мышь несёт его в программу."""
        code = """Add-Type -AssemblyName System.Windows.Forms; $f = New-Object Windows.Forms.Form; $f.FormBorderStyle = 'None'; $f.StartPosition = 'Manual'; $f.Left = 1500; $f.Top = 700; $f.Width = 200; $f.Height = 200; $f.TopMost = $true
        $f.Add_MouseDown({ $d = New-Object Windows.Forms.DataObject; $c = New-Object Collections.Specialized.StringCollection; [void]$c.Add($env:DROP); $d.SetFileDropList($c); [void]$f.DoDragDrop($d, 'Copy'); $f.Close() }); [void]$f.ShowDialog()"""
        q = subprocess.Popen(["powershell", "-NoProfile", "-STA", "-Command", code], env=os.environ | {"DROP": path}); time.sleep(5)
        X, Y, W, H = client(); u.SetCursorPos(1600, 800); time.sleep(.3); u.mouse_event(2, 0, 0, 0, 0); time.sleep(.4)
        for i in range(1, 21): u.SetCursorPos(int(1600 + (X + W / 2 - 1600) * i / 20), int(800 + (Y + H / 2 - 800) * i / 20)); u.mouse_event(1, 0, 0, 0, 0); time.sleep(.05)
        time.sleep(.5); u.mouse_event(4, 0, 0, 0, 0)
        try: q.wait(10)
        except subprocess.TimeoutExpired: q.kill()
    # На машине проверки панель задач закрывает низ окна 1920x1080 вместе с кнопками.
    if os.environ.get("GITHUB_ACTIONS"): u.ShowWindow(u.FindWindowW("Shell_TrayWnd", None), 0)
    def minimize(): u.ShowWindow(hwnd(), 6)
    def small(): return not hwnd() # у свёрнутого окна нет размера
    def resize(W, H):
        h = hwnd(); a, b = w.RECT(), w.RECT(); u.GetWindowRect(h, ctypes.byref(a)); u.GetClientRect(h, ctypes.byref(b))
        u.SetWindowPos(h, 0, 0, 0, W + a.right - a.left - b.right, H + a.bottom - a.top - b.bottom, 0x16)
    def front(): # клавиша, которой нет: после неё система разрешает поднять окно
        send(0xE8, 0, 0); send(0xE8, 0, 2); u.SetForegroundWindow(hwnd())
    def state():
        class GUI(ctypes.Structure): _fields_ = [("size", w.DWORD), ("flags", w.DWORD), *[(n, w.HWND) for n in ("active", "focus", "capture", "menu", "move", "caret")], ("rc", w.RECT)]
        h = hwnd(); i = GUI(ctypes.sizeof(GUI)); u.GetGUIThreadInfo(u.GetWindowThreadProcessId(h, None), ctypes.byref(i))
        return f"не отвечает={u.IsHungAppWindow(h)} режим={i.flags} впереди={u.GetForegroundWindow() == h}"
    def grab(name):
        """Только своё окно: чужие окна в снимок не попадают."""
        from PIL import Image
        for f in (u.GetDC, g.CreateCompatibleDC, g.CreateCompatibleBitmap, g.SelectObject): f.restype = ctypes.c_void_p
        g.CreateCompatibleDC.argtypes = [ctypes.c_void_p]; g.CreateCompatibleBitmap.argtypes = [ctypes.c_void_p, ctypes.c_int, ctypes.c_int]; g.SelectObject.argtypes = [ctypes.c_void_p] * 2
        u.PrintWindow.argtypes = [w.HWND, ctypes.c_void_p, ctypes.c_uint]; g.GetDIBits.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_uint, ctypes.c_uint, ctypes.c_void_p, ctypes.c_void_p, ctypes.c_uint]
        import struct
        h = hwnd(); _, _, W, H = client(); dc = g.CreateCompatibleDC(None); bmp = g.CreateCompatibleBitmap(u.GetDC(None), W, H); g.SelectObject(dc, bmp); u.PrintWindow(h, dc, 3)
        head = struct.pack("<IiiHHIIiiII", 40, W, -H, 1, 32, 0, 0, 0, 0, 0, 0); buf = ctypes.create_string_buffer(W * H * 4)
        g.GetDIBits(dc, bmp, 0, H, buf, ctypes.create_string_buffer(head, 64), 0); g.DeleteObject(ctypes.c_void_p(bmp)); g.DeleteDC(ctypes.c_void_p(dc))
        Image.frombytes("RGB", (W, H), buf.raw, "raw", "BGRX").save(name)
else:
    def x(*a): return subprocess.run(["xdotool", *map(str, a)], capture_output=True, text=True, timeout=20).stdout
    def hwnd(): return (x("search", "--onlyvisible", "--name", "^SkMate IPTV$").split() or [None])[-1]
    def client(): # xdotool считает заголовок окна дважды, xwininfo нет
        s = subprocess.run(["xwininfo", "-id", hwnd()], capture_output=True, text=True, env=os.environ | {"LC_ALL": "C"}, timeout=10).stdout
        return tuple(int(re.search(k + r":\s+(-?\d+)", s)[1]) for k in ("Absolute upper-left X", "Absolute upper-left Y", "Width", "Height"))
    def move(a, b):
        X, Y, W, H = client(); p, q = int(X + a * W), int(Y + b * H)
        for d in (12, 7, 3, 0): x("mousemove", p - d, q - d); time.sleep(.03)
        time.sleep(.1)
    def button(n=1, times=1): x("click", "--repeat", times, "--delay", 60, n)
    def wheel(steps): x("click", "--repeat", abs(steps), "--delay", 60, 5 if steps > 0 else 4)
    def key(combo): x("key", "--clearmodifiers", "Alt_L" if combo == "alt" else combo); time.sleep(.08)
    CODES = dict(zip("йцукенгшщзхъ", range(24, 36))) | dict(zip("фывапролджэ", range(38, 49))) | dict(zip("ячсмитьбю", range(52, 61))) | dict(zip("1234567890", range(10, 20))) | {" ": 65}
    def raw(s): x("type", "--delay", 40, s)
    def typed(s):
        """Русская раскладка и сами клавиши, как у человека. `xdotool type` на каждую русскую букву переназначает клавишу."""
        subprocess.run(["setxkbmap", "ru"], check=True, timeout=10); time.sleep(.5)
        x("key", "--delay", 40, *(CODES[c] for c in s)); time.sleep(.3); subprocess.run(["setxkbmap", "us"], check=True, timeout=10); time.sleep(.3)
    copied = []
    def clipboard(s):
        """Через GTK, как обычные программы: xclip не отдаёт text/plain, а без него страница видит пустой буфер."""
        for q in copied: q.kill()
        copied[:] = [subprocess.Popen(["/usr/bin/python3", "-c", "import sys, gi; gi.require_version('Gtk', '3.0'); from gi.repository import Gtk, Gdk; Gtk.Clipboard.get(Gdk.SELECTION_CLIPBOARD).set_text(sys.argv[1], -1); print(1, flush=True); Gtk.main()", s], stdout=subprocess.PIPE)]
        copied[0].stdout.readline(); time.sleep(.4)
    def close(): subprocess.run(["wmctrl", "-i", "-c", hex(int(hwnd()))], timeout=10)
    def minimize(): x("windowminimize", hwnd())
    def small(): return not hwnd()
    def resize(W, H): x("windowsize", hwnd(), W, H)
    def front(): x("windowactivate", hwnd())
    def state(): return ""
    def grab(name): subprocess.run(["import", "-window", hwnd(), name], timeout=30)

def whole(name):
    """Весь экран машины проверки: видны и окна поверх программы. На обычном компьютере не снимаем."""
    if not os.environ.get("GITHUB_ACTIONS"): return
    f = os.path.join(out, f"{len(shots):02}-{name}.png"); shots.append(name)
    if WIN:
        from PIL import ImageGrab
        ImageGrab.grab().save(f)
    else: subprocess.run(["import", "-window", "root", f], timeout=30)
def asks():
    """Вопросы WebView2 поверх окна: маленькие видимые окна его процессов."""
    if not WIN: return []
    kids, found = {q.pid for q in app.children(recursive=True)}, []
    @ctypes.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def each(h, _):
        q = w.DWORD(); u.GetWindowThreadProcessId(h, ctypes.byref(q)); r = w.RECT(); u.GetWindowRect(h, ctypes.byref(r))
        if q.value in kids and u.IsWindowVisible(h) and 40 < r.right - r.left < 600: found.append((r.left, r.top, r.right, r.bottom))
        return True
    u.EnumWindows(each, 0); return found
def shot(name, wait=.7):
    time.sleep(wait); grab(os.path.join(out, f"{len(shots):02}-{name}.png")); shots.append(name)
def click(sel, text="", n=1, times=1):
    at = until(f"T.where({json.dumps(sel)}, {json.dumps(text)})", 8)
    if not say(bool(at), f"есть {sel} {text}".strip()): shot("net-" + "".join(c for c in sel if c.isalnum())); return False
    move(*at); button(n, times); time.sleep(.35); return True
def clean():
    """Страница Windows отпускает свои файлы не сразу после закрытия окна."""
    for _ in range(40):
        shutil.rmtree(data, ignore_errors=True)
        if not os.path.exists(data): break
        time.sleep(.25)
    os.makedirs(data, exist_ok=True)
def start(size=None, state=None):
    global app
    if state: json.dump(state, open(os.path.join(data, "window.json"), "w"))
    t = time.time(); log = os.path.join(out, "log.txt")
    app = psutil.Popen([exe], env=os.environ | {"SKMATE_CHECK_LOG": log, "SKMATE_CHECK_JS": os.path.join(os.path.dirname(os.path.abspath(__file__)), "check-ui.js")}, stderr=open(os.path.join(out, "err.txt"), "ab"))
    while not hwnd() and time.time() < t + 30: time.sleep(.1)
    js("1", 40); time.sleep(.5); front()
def stop():
    say(js("window.jsErrors") == [], "без ошибок страницы", str(js("window.jsErrors"))); close()
    try: app.wait(10)
    except psutil.TimeoutExpired: say(False, "окно закрывается"); [q.kill() for q in app.children(recursive=True) + [app]]
def seed(**more):
    """Без мастера: настройки и плейлист кладутся в хранилище, страница открывается заново."""
    s = {"language": "ru", "theme": "dark", "epgShared": False, "weatherOn": False, "updateOnStart": False, "metadataOn": False, "preview": True} | more
    js(f'localStorage.setItem("skmate.settings.v1", {json.dumps(json.dumps(s))}); localStorage.setItem("skmate.tgWelcome", String(Date.now())); 1')
def wizard():
    url, typed_url = B + "/pl.m3u", False; end = time.time() + 60
    while time.time() < end:
        if js("!document.querySelector('.setup-wizard, .terms') && /Канал \\d/.test(document.body.innerText)"): return True
        if js('!!document.querySelector(".sw-progress")'): time.sleep(.2); continue
        if not typed_url and js("!!T.where('[data-focus=\"sw-f-url\"]')"):
            click('[data-focus="sw-f-url"]'); clipboard(url); key("ctrl+v"); time.sleep(.3)
            say(js("document.activeElement.value") == url, "адрес вставлен из буфера", str(js("document.activeElement.value"))); shot("master-adres"); key("Return"); typed_url = True; time.sleep(.5); continue
        for i in ("terms-accept", "sw-go", "sw-kind-m3u", "sw-card-type", "sw-card-profile", "sw-design-skmate", "sw-next"):
            p = js(f"T.where('[data-focus=\"{i}\"]')")
            if p: move(*p); button(); time.sleep(.5); break
        else: time.sleep(.2)
    return say(False, "мастер дошёл до каналов", js("T.text()")[:200])
def opened():
    js("setTimeout(() => location.reload(), 50); 1"); time.sleep(2); wizard(); time.sleep(2)
def bottom(what):
    """Под последней строкой списка нет пустой полосы: экраны сами оставляют там 8 точек."""
    gap = js("(() => { const v = document.querySelector('.home-rows .vlist'); return v ? innerHeight - v.getBoundingClientRect().bottom : 999; })()")
    say(-1 <= gap <= 12 * max(1, js("innerHeight") / 972), f"список каналов до низа окна, {what}", f"осталось {gap:.1f}")
def rail(where):
    move(.01, .5); time.sleep(.45) # у самого края Linux берёт мышь себе, менять размер окна
    return click(f'[data-focus="nav-{where}"]')
def leave(k="Escape"):
    """Первое «назад» может убрать только плашку поверх картинки, как на пульте."""
    for n in (1, 2):
        key(k)
        if until("!T.player()", 3): return n
    return 0
def play(name):
    """С предпросмотром первый щелчок открывает канал рядом со списком, второй на весь экран; без него хватает одного."""
    click(".lrow", name); until('T.on("video-on")', 20); time.sleep(1)
    if not js("T.player()"): click(".lrow", name)
    return ready()
def ready(): return until('T.on("video-on") && T.player()', 20)
FORBID = r"/samsung|tizen|webos|\bLG\b|media station|\bMSX\b|avplay|обновлени[ея] (приложения|программы)|Android TV/i"
def settings(full=True):
    rail("settings"); say(bool(until('!!document.querySelector(".st-sheet:not(.out)")')), "настройки открылись"); shot("nastroiki")
    found = {}
    for g in js("Array.from(document.querySelectorAll('.st-sheet [data-focus^=\"sheet-\"]')).map((e) => [e.dataset.focus, e.textContent])"):
        if g[0] in ("sheet-search", "sheet-switch"): continue
        js(f"document.querySelector('[data-focus=\"{g[0]}\"]').click()"); time.sleep(.5)
        hit = js(f"((document.querySelector('.st-sheet-body')||document.body).innerText.match({FORBID})||[])[0]")
        if hit: found[g[1]] = hit
        if g[0] in ("sheet-backup", "sheet-sync"):
            tv = js("((document.querySelector('.st-sheet-body')||document.body).innerText.match(/(^|[^А-Яа-яё])(ТВ(?![А-Яа-яё])|[Тт]елевизор[а-я]*)/)||[])[0]"); say(not tv, f"{g[0][6:]} говорит о компьютере", str(tv or ""))
        if full: shot("nastroiki-" + g[0][6:], .4)
        key("Escape"); time.sleep(.45)
    say(not found, "в настройках нет телевизорного", json.dumps(found, ensure_ascii=False)); key("Escape"); time.sleep(.4)
def screens():
    js("1"); shot("kanaly", 3); say(js('document.documentElement.dataset.layout') == "tv", "вид телевизора"); bottom("обычное окно")
    rail("search"); shot("poisk"); click('[data-focus="sr-field"]'); typed("канал 17"); time.sleep(1.5)
    say("Канал 17" in js("T.text()"), "поиск по-русски находит"); shot("poisk-naideno"); key("Escape"); key("Escape"); time.sleep(.5)
    rail("guide"); until('!!document.querySelector(".gd-cell")', 15); shot("telegid", 2.5)
    rail("live"); time.sleep(.6); settings()
    say(bool(play("Канал 2 ")), "канал играет"); move(.5, .45); shot("pleer-knopki", 1); leave()

def loud(): return js("String(skmateMpv.sound().mute ? 0 : skmateMpv.sound().volume)")
def step(name, run):
    """Упавший шаг отмечается и повторяется один раз в заново открытой программе; следующие идут в любом случае."""
    for again in (False, True):
        try: return run()
        except (Exception, SystemExit) as e: say(False, name + (" не прошло и после перезапуска" if again else " прервалось"), repr(e))
        try: shot("oshibka")
        except Exception as e: print(e)
        for q in (app.children(recursive=True) + [app]) if app.is_running() else []:
            try: q.kill()
            except psutil.Error: pass
        time.sleep(1.5); start(state={"x": 20, "y": 30, "w": 1100, "h": 640}); until("!!T.where('.lrow')", 20); time.sleep(1)
def typing(times):
    """Кто теряет буквы: одни и те же слова клавишами русской раскладки и через `xdotool type`. Поиск каждый раз открывается заново, с пустым полем."""
    ways = {"клавиши": typed, "xdotool type": raw}; lost = dict.fromkeys(ways, 0); done = dict.fromkeys(ways, 0)
    for n in range(times):
        for name, put in ways.items():
            for _ in range(5):
                if js("!T.where('[data-focus=\"sr-field\"]') && !!T.where('.lrow')"): break
                key("Escape"); time.sleep(.5)
            for _ in range(4): # под нагрузкой окно приглашения или прошлый экран ещё закрываются
                key("ctrl+f")
                if until("!!T.where('[data-focus=\"sr-field\"]')", 5): break
            click('[data-focus="sr-field"]')
            need(until("document.activeElement.tagName === 'INPUT' && document.activeElement.value === ''", 5), "поле не пустое"); js("keys.length = 0; 1")
            put("каналл"); key("BackSpace"); put(" 25"); time.sleep(.7); log = js("keys"); got = js("document.activeElement.value"); done[name] += 1
            if got != "канал 25":
                lost[name] += 1; downs, puts = ("".join(str(e[2]) if len(str(e[2])) == 1 else f"[{e[2]}]" for e in log if e[1] == t) for t in ("keydown", "beforeinput"))
                print(f"замер {name} {n}: в поле «{got}», нажатия «{downs}», вставки «{puts}»", json.dumps(log, ensure_ascii=False), flush=True)
    for name in ways: print(f"замер {name}: потерь {lost[name]} из {done[name]}", flush=True)
    say(lost["клавиши"] == 0, "русская раскладка не теряет букв", f"потерь {lost['клавиши']} из {done['клавиши']}")
def need(ok, what):
    if not ok: raise RuntimeError(what)
    return ok

app = None
try:
    size = {"x": 40, "y": 40, "w": 1280, "h": 720}
    if part == "spisok":
        start(state={"x": 20, "y": 30, "w": 1100, "h": 640}); X = client()
        say(X[2:] == (1100, 640), "размер окна из прошлого запуска", str(X)); shot("master"); wizard(); until("!!T.where('[data-focus=\"tgw-ok\"]')", 12) and click('[data-focus="tgw-ok"]'); time.sleep(1)
        say(js('document.documentElement.dataset.layout') == "tv", "вид телевизора в маленьком окне"); shot("kanaly-malenkoe-okno", 1.5)
        for W, H in ((960, 620), (1028, 720), (1240, 560)):
            resize(W, H); time.sleep(.6); say(js('document.documentElement.dataset.layout') == "tv", f"вид телевизора {W}x{H}", str(client()[2:])); bottom(f"{W}x{H}"); shot(f"okno-{W}x{H}", .3)
            if (W, H) == (1028, 720):
                rail("guide"); until('!!document.querySelector(".gd-cell")', 15); shot("vysokoe-telegid", 2); rail("search"); shot("vysokoe-poisk", 1); rail("settings"); shot("vysokoe-nastroiki", 1); key("Escape"); time.sleep(.4); rail("live"); time.sleep(1)
                say(bool(play("Канал 2 ")), "канал играет в высоком окне"); move(.5, .4); shot("vysokoe-pleer", 1); leave(); time.sleep(1)
        resize(1100, 640); time.sleep(.5)
        p = until("T.where('.lrow', 'Канал 3 ')"); move(*p); say(js("document.activeElement.textContent.includes('Канал 3 ')"), "наведение выбирает канал")
        a = js("document.querySelector('.vlist .vinner').style.transform"); wheel(5); time.sleep(.5)
        say(a != js("document.querySelector('.vlist .vinner').style.transform"), "колесо крутит список"); wheel(-8); time.sleep(.4)
        click(".lrow", "Канал 3 ", 3); say(bool(until("!!T.where('[data-focus=\"cm-fav\"]')", 4)), "правая кнопка открывает меню канала"); shot("menu-kanala")
        click('[data-focus="cm-fav"]'); say(bool(until("Object.keys(localStorage).some((k) => /fav/i.test(k) && localStorage[k].includes('3'))", 4)), "избранное добавлено")
        def favourites():
            time.sleep(.8); click('[data-focus="live-cats"]'); time.sleep(.6); shot("kategorii"); print("окно", client()); p = need(until("T.where('.home-cats')", 3), "категории не открылись"); move(*p); wheel(-8); time.sleep(.4); shot("kategorii-verh", .1)
            need(click('[data-focus="g:~fav"]'), "в категориях нет избранного"); time.sleep(.8); shot("izbrannoe"); say(js("(() => { const r = [...document.querySelectorAll('.home-rows .lrow')]; return r.length === 1 && r[0].textContent.includes('Канал 3 '); })()"), "в избранном один канал")
        def categories():
            time.sleep(.6); js("!!T.where('[data-focus=\"g:~fav\"]')") or click('[data-focus="live-cats"]'); time.sleep(.5)
            need(click('.home-cats [data-focus^="g:"]', "Группа 5", 3), "группа не нашлась"); time.sleep(.4); shot("menu-kategorii"); key("Escape"); time.sleep(.4); need(click('.home-cats [data-focus^="g:"]', "Все каналы"), "все каналы не нашлись"); time.sleep(.6)
        def find():
            key("ctrl+f"); say(bool(until("!!T.where('[data-focus=\"sr-field\"]')", 4)), "Ctrl+F открывает поиск")
            need(click('[data-focus="sr-field"]'), "поля поиска нет"); js("keys.length = 0; 1"); typed("каналл"); key("BackSpace"); typed(" 25"); time.sleep(1.5)
            say(js("document.activeElement.value") == "канал 25", "русские буквы и Backspace в поле", str(js("document.activeElement.value"))) or print("журнал клавиш", json.dumps(js("keys"), ensure_ascii=False)); shot("poisk"); n = 0
            while n < 4 and not js("!!T.where('.lrow')"): key("BackSpace" if n else "Escape"); time.sleep(.6); n += 1
            say(bool(js("!!T.where('.lrow')")), "Backspace возвращает к каналам", f"нажатий {n}")
        def guide():
            rail("guide"); need(until('!!document.querySelector(".gd-cell")', 15), "телегид не открылся"); time.sleep(1); a = js("document.querySelector('.gd-view .gd-plane').style.transform"); move(.6, .75); wheel(4); time.sleep(.5)
            say(a != js("document.querySelector('.gd-view .gd-plane').style.transform"), "колесо крутит телегид"); button(3); time.sleep(.5)
            say(js("!!document.querySelector('[data-focus=\"gm-watch\"]')"), "правая кнопка в телегиде"); shot("telegid-menu"); key("Escape"); time.sleep(.3)
        def looks():
            """Четыре вида: переключатель мышью, в каждом колесо, правая кнопка или стрелки."""
            rail("live"); time.sleep(.8); moved = lambda sel: js(f"document.querySelector({json.dumps(sel)}).style.transform"); on = lambda: js("document.activeElement.dataset.focus || ''")
            need(click('[data-focus="look-tiles"]'), "нет переключателя видов"); need(until("!!T.where('.ltile')", 5), "плитки не открылись"); time.sleep(1); shot("vid-plitki"); bottom("плитки")
            p = until("T.where('.ltile', 'Канал 2 ')"); move(*p); say(js("document.activeElement.textContent.includes('Канал 2 ')"), "наведение выбирает плитку")
            was = on(); key("Right"); time.sleep(.3); say(on() != was and js("!!document.activeElement.closest('.ltile')"), "стрелка вправо ведёт на соседнюю плитку", f"{was} {on()}"); key("Down"); time.sleep(.3); say(js("!!document.activeElement.closest('.ltile')"), "стрелка вниз остаётся в плитках", on())
            a = moved(".vlist .vinner"); move(*p); wheel(4); time.sleep(.5); say(a != moved(".vlist .vinner"), "колесо крутит плитки"); shot("vid-plitki-koleso"); wheel(-8); time.sleep(.5)
            say(js("[...document.querySelectorAll('.ltile')].some((t) => t.textContent.includes('Первый развлекательный о путешествиях') && [...t.querySelectorAll('*')].some((e) => !e.children.length && e.textContent.includes('путешествиях') && e.getBoundingClientRect().height > 1.6 * parseFloat(getComputedStyle(e).fontSize) * (e.getBoundingClientRect().width / e.offsetWidth || 1)))"), "длинное название плитки в две строки")
            click(".ltile", "Канал 3 ", 3); say(bool(until("!!T.where('[data-focus=\"cm-fav\"]')", 4)), "правая кнопка открывает меню плитки"); key("Escape"); time.sleep(.5)
            need(click('[data-focus="look-columns"]'), "нет колонок"); need(until("!!T.where('.home-3col .lrow')", 5), "колонки не открылись"); p = until("T.where('.lrow', 'Канал 2 ')"); move(*p); time.sleep(1); shot("vid-kolonki")
            a = moved(".vlist .vinner"); wheel(4); time.sleep(.5); say(a != moved(".vlist .vinner"), "колесо крутит каналы в колонках"); wheel(-8); time.sleep(.4)
            need(click('[data-focus="look-grid"]'), "нет сетки"); need(until("!!document.querySelector('.gd-cell')", 15), "сетка не открылась"); time.sleep(1.5); shot("vid-setka"); a = moved(".gd-view .gd-plane"); move(.6, .75); wheel(4); time.sleep(.5); say(a != moved(".gd-view .gd-plane"), "колесо крутит сетку")
            key("Right"); time.sleep(.3); say(js("!!document.activeElement.closest('.gd')"), "стрелки остаются в сетке", on())
            need(click('[data-focus="look-list"]'), "нет списка"); need(until("!!T.where('.home-rows .lrow') && !document.querySelector('.home-3col')", 5), "список не вернулся"); say(True, "из сетки обратно в список"); shot("vid-spisok")
        for name, run in (("избранное", favourites), ("категории", categories), ("поиск", find), ("телегид", guide), ("виды", looks)): step(name, run)
        stop()
    elif part == "vvod": # отдельный замер, в общую проверку не входит
        start(state={"x": 20, "y": 30, "w": 1100, "h": 640}); wizard(); until("!!T.where('[data-focus=\"tgw-ok\"]')", 12) and click('[data-focus="tgw-ok"]'); time.sleep(1)
        typing(int(os.environ.get("TIMES", 60))); shot("vvod"); stop()
    elif part == "pleer":
        start(state=size | {"w": 1100, "h": 640}); seed(); opened(); say(bool(play("Канал 2 ")), "канал играет"); time.sleep(6)
        move(.5, .4); say(bool(until("!!T.where('.tb-tile')", 3)), "движение мыши показывает кнопки"); shot("pleer-knopki", .3)
        say(bool(until('T.on("mouse-still")', 6)), "курсор прячется"); move(.52, .42); say(not js('T.on("mouse-still")'), "курсор возвращается")
        wheel(4); say(loud() == "80", "колесо меняет громкость", str(loud())); shot("gromkost", .2)
        key("minus"); key("m"); say(loud() == "0", "M выключает звук"); key("m"); key("plus"); say(loud() == "80", "M и + возвращают звук", str(loud()))
        key("space"); say(bool(until('window.webapis.avplay.getState() === "PAUSED"', 3)), "пробел ставит паузу"); key("space"); say(bool(until('window.webapis.avplay.getState() === "PLAYING"', 3)), "пробел продолжает")
        need(click(".wb-key.pin"), "нет кнопки поверх окон"); time.sleep(.6); say(js("!!document.querySelector('.wb-key.pin.on')"), "кнопка держит окно поверх остальных"); shot("polosa-poverh")
        if WIN: say(bool(u.GetWindowLongW(hwnd(), -20) & 8), "Windows держит окно поверх остальных")
        click(".wb-key.pin"); time.sleep(.6); say(not js("!!document.querySelector('.wb-key.pin.on')"), "и отпускает"); small = client()
        click(".wb-key.full"); time.sleep(1.2); say(client()[2] > small[2], "кнопка полного экрана в полосе", str(client())); shot("polosa-ves"); click(".wb-key.full"); time.sleep(1.2); say(client()[2:] == small[2:], "и обратно", str(client()))
        click(".wb-key.max"); time.sleep(1); say(client()[2] > small[2], "кнопка развернуть", str(client())); shot("polosa-razvernuto"); click(".wb-key.max"); time.sleep(1); say(client()[2:] == small[2:], "и вернуть размер", str(client()))
        small = client(); key("F11"); time.sleep(1.2); say(client()[2] > small[2], "F11 на весь экран", str(client())); shot("ves-ekran"); key("alt+Return"); time.sleep(1.2); say(client()[2:] == small[2:], "Alt+Enter возвращает окно", str(client()))
        move(.5, .4); button(1, 2); time.sleep(1.2); say(client()[2] > small[2], "двойной щелчок на весь экран"); button(1, 2); time.sleep(1.2); say(client()[2:] == small[2:], "и обратно", str(client()))
        until("!T.where('.tb-tile')", 15); a = js("T.player()"); before = len(seen); key("Down"); time.sleep(1.5); say(len(seen) > before, "стрелка меняет канал")
        time.sleep(1); before = len(seen); key("1"); key("2"); time.sleep(.2); shot("cifry", .1); time.sleep(4); say(any("/12.ts" in s for s in seen[before:]), "цифры включают канал", str(seen[before:])); n = leave("BackSpace")
        say(n > 0, "Backspace выходит к списку", f"нажатий {n}"); time.sleep(3); shot("kartinka-u-spiska")
        play("Канал 10 "); time.sleep(3); move(.5, .4); until("!!T.where('.tb-tile')", 3); move(.52, .42)
        say(js("!!T.where('.tr-wrap') && !!T.where('.tb-tiles')"), "недавние каналы и кнопки видны вместе"); shot("pleer-nazad", .3)
        click('[data-focus="tb-back"]'); say(bool(until("!T.player()", 5)), "Назад в нижнем ряду выходит к списку"); stop()
    elif part == "okno":
        start(state=size | {"w": 1100, "h": 640}); seed(); js('localStorage.removeItem("skmate.tgWelcome"); localStorage.setItem("skmate.desktop.volume", \'{"volume":80,"mute":false}\'); 1'); opened()
        until("!!T.where('[data-focus=\"tgw-ok\"]')", 12) and click('[data-focus="tgw-ok"]'); key("F11"); time.sleep(1.2); wide = client(); stop()
        kept = json.load(open(os.path.join(data, "window.json"))); say(kept["fullscreen"] and (kept["w"], kept["h"]) == (1100, 640), "окно записано", json.dumps(kept))
        start(); time.sleep(1.5); say(client()[2:] == wide[2:], "второй запуск на весь экран", str(client())); key("Escape"); time.sleep(1.5); say(client()[2:] == (1100, 640), "Escape возвращает окно", str(client()))
        say(bool(until("!!T.where('.lrow')", 15)), "каналы на месте"); say(loud() == "80", "громкость сохранилась")
        time.sleep(7); say(not js("!!T.where('[data-focus=\"tgw-ok\"]')"), "приглашение в Telegram второй раз не всплывает"); shot("vtoroi-zapusk")
        minimize(); time.sleep(1); say(small(), "окно свёрнуто"); two = psutil.Popen([exe], env=os.environ | {"SKMATE_CHECK_LOG": os.path.join(out, "log2.txt")})
        try: two.wait(15); say(True, "вторая копия закрылась сама")
        except psutil.TimeoutExpired: say(False, "вторая копия закрылась сама"); [q.kill() for q in two.children(recursive=True) + [two]]
        time.sleep(1); say(app.is_running() and not small(), "вторая копия показала первое окно"); shot("povtornyi-zapusk")
        front(); key("alt"); time.sleep(.5); say(js("1+1") == 2, "после одного Alt страница отвечает"); stop()
        clean(); start(state=size | {"w": 1240, "h": 560}); shot("usloviya-shirokoe-okno", 2)
        say(bool(click('[data-focus="terms-decline"]')), "нажато «Отказаться и выйти»")
        try: app.wait(10); say(True, "отказ закрывает программу")
        except psutil.TimeoutExpired: say(False, "отказ закрывает программу"); [q.kill() for q in app.children(recursive=True) + [app]]
        clean(); clipboard("пароль"); start(state=size); end = time.time() + 40
        while time.time() < end and not js("!!T.where('[data-focus=\"sw-paste\"]')"):
            for i in ("terms-accept", "sw-go", "sw-kind-m3u", "sw-card-type", "sw-card-profile", "sw-design-skmate", "sw-next"):
                p = js(f"T.where('[data-focus=\"{i}\"]')")
                if p: move(*p); button(); time.sleep(.6); break
        time.sleep(1.5); whole("master-ves-ekran"); say(not asks(), "мастер открыт без вопроса о буфере")
        click('[data-focus="sw-paste"]'); say(bool(until(f"document.body.innerText.includes({json.dumps('В буфере обмена нет ссылки')})", 6)), "без ссылки в буфере подпись"); whole("bufer-bez-ssylki")
        clipboard(B + "/pl.m3u"); click('[data-focus="sw-paste"]'); say(bool(until(f"[...document.querySelectorAll('input')].some((e) => e.value === {json.dumps(B + '/pl.m3u')}) || document.body.innerText.includes({json.dumps(B + '/pl.m3u')})", 6)), "нажатие вставляет ссылку из буфера"); whole("bufer-ssylka"); say(not asks(), "после нажатия вопроса нет")
        time.sleep(8); js("window.clipGot = 'ждёт ответа'; navigator.clipboard.readText().then(() => { clipGot = 'прочитано'; }, () => { clipGot = 'отказ'; }); 1"); time.sleep(2.5); got = js("window.clipGot")
        say(got != "прочитано", "без нажатия буфер молча не читается", f"{got}, вопросов {len(asks())}"); whole("bufer-bez-nazhatiya")
        stop()
        start(state={"x": 9000, "y": 5000, "w": 1100, "h": 640}); X = client(); say(X[0] < 1900 and X[1] < 1000, "окно с отключённого монитора вернулось", str(X)); stop()
    elif part == "udobno":
        start(state=size | {"w": 1100, "h": 640}); seed(); opened(); small = client(); wide = lambda: client()[2] > small[2]
        lists = lambda: js("JSON.parse(Object.entries(localStorage).find(([k]) => /playlists/.test(k) && !/seq/i.test(k))[1])"); print("плейлисты", lists())
        many = lambda: js("Object.entries(localStorage).filter(([k, v]) => /playlists/.test(k) && v.includes('two.m3u')).length")
        # Клавиши плеера.
        need(play("Канал 2 "), "канал не играет"); time.sleep(4)
        key("f"); time.sleep(1.2); say(wide(), "F на весь экран"); shot("f-ves-ekran"); key("Escape"); time.sleep(1.2); say(client()[2:] == small[2:] and js("T.player()"), "Esc возвращает окно, канал играет", str(client()))
        move(.5, .4); until("!!T.where('.tb-tile')", 3); hints = {}
        for name, sel in {"весь экран": ".wb-key.full", "назад": '[data-focus="tb-back"]', "пауза": '[data-focus="tp-pause"]'}.items():
            at = js(f"T.where({json.dumps(sel)})")
            if at: move(*at); time.sleep(.2); hints[name] = js(f"document.querySelector({json.dumps(sel)}).title")
        say(hints.get("весь экран") == "На весь экран (F)" and hints.get("назад") == "Назад (Backspace)", "подсказки называют клавиши", json.dumps(hints, ensure_ascii=False)); time.sleep(1.5); whole("podskazka")
        if WIN:
            ask = lambda: subprocess.run(["powercfg", "/requests"], capture_output=True).stdout.decode("oem", "replace")
            a = ask(); print(a); say("skmate" in a.split("SYSTEM")[0].lower(), "пока идёт канал, экран не гаснет"); key("space"); time.sleep(3); say("skmate" not in ask().split("SYSTEM")[0].lower(), "на паузе экран может погаснуть"); key("space")
        else: key("m"); key("m"); time.sleep(1); say(js("skmateMpv.awake()"), "пока идёт канал, экран не гаснет"); key("space"); time.sleep(6); say(not js("skmateMpv.awake()"), "на паузе экран может погаснуть"); key("space")
        leave("BackSpace"); time.sleep(1); key("f"); time.sleep(1.2); say(wide(), "F работает и в списке"); play("Канал 3 "); time.sleep(3)
        # Панель ещё на экране: первый Esc убирает её, следующий весь экран, последний канал.
        for _ in range(2):
            if wide(): key("Escape"); time.sleep(1.5)
        say(client()[2:] == small[2:] and js("T.player()"), "весь экран со списка: Esc возвращает окно, канал играет", str(client()))
        for _ in range(2):
            if js("T.player()"): key("Escape"); time.sleep(1.5)
        say(client()[2:] == small[2:] and not js("T.player()"), "и только потом список", str(client()))
        # Плейлист из буфера и из файла.
        clipboard("просто текст"); key("ctrl+v"); time.sleep(1); say(not js("!!T.where('[data-focus=\"entry-field\"]')"), "случайный текст ничего не открывает")
        clipboard(B + "/pl-two.m3u"); key("ctrl+v"); say(bool(until("!!T.where('[data-focus=\"entry-field\"]')", 5)), "Ctrl+V спрашивает название"); whole("vstavka"); key("Escape"); time.sleep(1); say(many() == 0, "Esc ничего не добавляет")
        key("ctrl+v"); until("!!T.where('[data-focus=\"entry-field\"]')", 5); key("ctrl+a"); typed("дача"); key("Return"); time.sleep(4); say(many() == 1 and "дача" in json.dumps(lists(), ensure_ascii=False), "плейлист из буфера добавлен", json.dumps(lists(), ensure_ascii=False)); shot("vstavka-kanaly")
        if WIN:
            f = os.path.join(out, "Мой список.m3u8"); open(f, "w", encoding="utf-8").write("#EXTM3U\n#EXTINF:-1,Из файла\n" + B + "/live/77.ts\n"); dropped(f)
            say(bool(until("!!T.where('[data-focus=\"entry-field\"]')", 6)) and js("document.querySelector('[data-focus=\"entry-field\"]').value") == "Мой список", "файл можно перетащить в окно"); whole("peretaskivanie"); front(); key("Return"); time.sleep(3); say("Из файла" in js("T.text()"), "каналы из файла видны"); shot("peretaskivanie-kanaly")
        # Страница клавиш.
        rail("settings"); until('!!document.querySelector(".st-sheet:not(.out)")'); js("document.querySelector('[data-focus=\"sheet-help\"]').click()"); time.sleep(1); shot("pomoshch")
        click('[data-focus="help-keys"]'); time.sleep(.5); say(js("document.querySelectorAll('.keys kbd').length") > 15, "список клавиш в помощи"); shot("klavishi"); key("Escape"); time.sleep(.5); key("Escape"); time.sleep(.5); key("Escape"); time.sleep(.5)
        if WIN:
            # Второй запуск, когда впереди другое окно.
            other = subprocess.Popen(["notepad"]); time.sleep(2); say(u.GetForegroundWindow() != hwnd(), "впереди чужое окно"); two = subprocess.Popen([exe]); two.wait(20); time.sleep(1); say(u.GetForegroundWindow() == hwnd(), "второй запуск поднимает окно вперёд"); other.kill()
        stop()
        if WIN:
            r = w.RECT(); area = lambda: (u.SystemParametersInfoW(48, 0, ctypes.byref(r), 0), (r.right, r.bottom))[1]
            for percent in (125, 150, 175):
                got = scale(percent); print("масштаб", percent, "получился", got, "экран", area())
                if got != percent: continue
                try: os.remove(os.path.join(data, "window.json"))
                except OSError: pass
                start(); time.sleep(3); X = client(); W, H = area(); say(X[0] >= 0 and X[1] >= 0 and X[0] + X[2] <= W + 2 and X[1] + X[3] <= H + 2, f"{percent}%: окно целиком на экране", str(X)); say(js("devicePixelRatio") == percent / 100, f"{percent}%: страница знает масштаб", str(js("devicePixelRatio")))
                a, b = X[0] + X[2] + 3, X[1] + X[3] + 3; u.SetCursorPos(a, b); time.sleep(.4); u.mouse_event(2, 0, 0, 0, 0)
                for i in range(1, 21): u.SetCursorPos(a - int((X[2] - 200) * i / 20), b - int((X[3] - 200) * i / 20)); u.mouse_event(1, 0, 0, 0, 0); time.sleep(.03)
                u.mouse_event(4, 0, 0, 0, 0); time.sleep(.8); m = client(); say(400 < m[2] < X[2] and m[3] > 300, f"{percent}%: мышью окно уменьшается до своего предела", str(m)); shot(f"masshtab-{percent}-malenkoe"); time.sleep(.6)
                say(bool(play("Из файла")), f"{percent}%: щелчок попадает в канал"); time.sleep(3); move(.5, .4); shot(f"masshtab-{percent}", 1); whole(f"masshtab-{percent}-ekran"); key("Escape"); time.sleep(1); X = client(); stop()
                start(); time.sleep(1); Y = client(); say(max(abs(a - b) for a, b in zip(X, Y)) <= 2, f"{percent}%: место и размер те же после перезапуска", f"{X} {Y}"); stop()
            scale(100)
            # Файл portable рядом с программой.
            own = os.path.join(out, "perenos"); os.makedirs(own); [shutil.copy(os.path.join(os.path.dirname(exe), f), own) for f in os.listdir(os.path.dirname(exe)) if f.endswith((".exe", ".dll"))]; open(os.path.join(own, "portable.txt"), "w").close()
            p = subprocess.Popen([os.path.join(own, os.path.basename(exe))]); time.sleep(8); say(os.path.exists(os.path.join(own, "data", "web")), "с файлом portable данные рядом с программой"); [q.kill() for q in psutil.Process(p.pid).children(recursive=True) + [p]]; time.sleep(2); shutil.rmtree(own, ignore_errors=True)
    else:
        big = part.endswith("1080")
        start(state=size | ({"x": 0, "y": 0, "w": 1920, "h": 1080} if big else {})); seed(**({"design": "drm"} if part == "lite" else {})); opened()
        print("окно", client())
        if part == "lite":
            shot("lite-kanaly", 3); wheel(2); shot("lite-koleso"); key("Return"); until('T.on("video-on")', 20); shot("lite-pleer", 3)
            key("Return"); shot("lite-knopki"); key("Escape"); shot("lite-nazad"); print(js("T.text()")[:600])
        else: screens()
        stop()
except Exception as e:
    say(False, "проверка прервалась", repr(e))
    try: shot("oshibka")
    except Exception as e2: print(e2)
finally:
    for q in [] if WIN else copied: q.kill()
    if app and app.is_running():
        for q in app.children(recursive=True) + [app]:
            try: q.kill()
            except psutil.Error: pass
if bad: print("\nне прошло:", *bad, sep="\n  "); sys.exit(1)
