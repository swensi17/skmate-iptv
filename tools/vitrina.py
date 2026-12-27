"""Снимки программы для страницы проекта: vitrina.py <программа> <папка> <vse|knopka> <папка роликов>. Мышь и окно берутся из check-ui.py."""
import os, re, subprocess, sys, time
here = os.path.dirname(os.path.abspath(__file__)); mode, clips = sys.argv[3], os.path.abspath(sys.argv[4])
src = open(os.path.join(here, "check-ui.py"), encoding="utf-8").read().split("\napp = None\ntry:")[0]
sys.argv[4] = os.path.join(clips, "1.ts"); sys.argv[0] = os.path.join(here, "check-ui.py"); __file__ = sys.argv[0]
exec(compile(src.replace(r"/Канал \\d/", "/Горизонт HD/"), "check-ui.py", "exec")); app = None
demo = os.path.join(clips, "demo"); subprocess.run([sys.executable, os.path.join(here, "demo.py"), B, demo], check=True)
pl, guide = (open(os.path.join(demo, f), "rb").read() for f in ("pl.m3u", "epg.xml"))
old = H.do_GET
def do_GET(self):
    global clip
    m = re.match(r"/logo/(\d+)\.png", self.path)
    if m: return self.send(open(os.path.join(demo, "logo", m[1] + ".png"), "rb").read())
    m = re.match(r"/live/(\d+)\.ts", self.path)
    if m: clip = os.path.join(clips, {"2": "drakon", "1": "ruiny"}.get(m[1], "dyuny") + ".ts")
    old(self)
H.do_GET = do_GET
def frame():
    """Окно вместе с рамкой системы: левый, верхний, правый, нижний край."""
    X, Y, W, Hh = client()
    if WIN:
        q = w.RECT(); ctypes.WinDLL("dwmapi").DwmGetWindowAttribute(w.HWND(hwnd()), 9, ctypes.byref(q), 16); a = (q.left, q.top, q.right, q.bottom)
    else:
        s = subprocess.run(["xprop", "-id", hwnd(), "_NET_FRAME_EXTENTS"], capture_output=True, text=True).stdout
        l, r, t, b = [int(n) for n in re.findall(r"\d+", s.split("=")[-1])] if "=" in s else (0,) * 4; a = (X - l, Y - t, X + W + r, Y + Hh + b)
    return max(0, a[0]), max(0, a[1]), min(1920, a[2]), min(1080, a[3])
def screen(name, wait=1.5, times=1):
    for i in range(times):
        time.sleep(wait if not i else 1.1); f = os.path.join(out, f"{name}{i or ''}.png")
        if WIN:
            from PIL import ImageGrab
            ImageGrab.grab().save(f)
        else: subprocess.run(["import", "-window", "root", f], timeout=40)
        from PIL import Image
        im = Image.open(f).convert("RGB"); im.load(); im.crop(frame()).save(f)
    print("снято", name, frame(), flush=True)
def look(light):
    """Рамка окна той же темы, что и программа; ровный фон без значков."""
    if WIN:
        key_ = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize"
        for n in ("AppsUseLightTheme", "SystemUsesLightTheme"): subprocess.run(["reg", "add", key_, "/v", n, "/t", "REG_DWORD", "/d", str(int(light)), "/f"], capture_output=True)
        u.SystemParametersInfoW(20, 0, "", 3); c = ctypes.c_int(1); v = ctypes.c_uint(0xE6E0DC if light else 0x3D352F); u.SetSysColors(1, ctypes.byref(c), ctypes.byref(v))
        u.FindWindowExW.restype = w.HWND; p = u.FindWindowW("Progman", None)
        if p: u.ShowWindow(p, 0)
    else:
        subprocess.run(["xfconf-query", "-c", "xfwm4", "-p", "/general/theme", "-n", "-t", "string", "-s", "Greybird" if light else "Greybird-dark"])
        subprocess.run(["xsetroot", "-solid", "#dce0e6" if light else "#2f353d"])
def begin(light=False):
    look(light); clean(); start(state={"x": 160, "y": 70, "w": 1600, "h": 900})
    seed(theme="light" if light else "dark"); opened(); until("[...document.images].filter((i) => i.complete && i.naturalWidth).length > 5", 15); time.sleep(4); refuse()
    if WIN and os.environ.get("GITHUB_ACTIONS"):
        kids = {q.pid for q in app.children(recursive=True)}
        for h, p, r in others():
            if p not in kids: u.ShowWindow(h, 0) # окно задания GitHub просвечивает у края рамки
    front()
    print("окно", client(), js("T.text()")[:400], flush=True)
def fit():
    """Окно прежнего размера: на Linux картинка может его раздвинуть."""
    time.sleep(1.5)
    for _ in range(6):
        if client()[2:] == (1600, 900): break
        resize(1600, 900); time.sleep(1)
    print("размер", client()[2:], flush=True)
def others():
    """Видимые чужие окна: (окно, процесс, место)."""
    found = []
    @ctypes.WINFUNCTYPE(w.BOOL, w.HWND, w.LPARAM)
    def each(h, _):
        q = w.DWORD(); u.GetWindowThreadProcessId(h, ctypes.byref(q)); r = w.RECT(); u.GetWindowRect(h, ctypes.byref(r))
        if u.IsWindowVisible(h) and q.value != app.pid and r.right - r.left > 40: found.append((h, q.value, (r.left, r.top, r.right, r.bottom)))
        return True
    u.EnumWindows(each, 0); return found
def refuse():
    """Windows спрашивает, можно ли читать буфер обмена: ответить «Block», как это сделал бы человек."""
    if not WIN: return
    for n in range(4):
        X, Y, W, Hh = client(); kids = {q.pid for q in app.children(recursive=True)}
        ask = [r for _, p, r in others() if p in kids and r[2] - r[0] < 600 and r[3] - r[1] < 400]
        print("вопрос о буфере", ask, flush=True)
        if not ask: return
        l, t, r, b = ask[0]; u.SetCursorPos(int(l + (r - l) * .64), int(t + (b - t) * .82)); time.sleep(.3); button(); time.sleep(1.2)
def beside(name): click(".lrow", name); print("рядом играет", bool(until('T.on("video-on")', 25)), flush=True)
def end():
    close()
    try: app.wait(10)
    except psutil.TimeoutExpired: [q.kill() for q in app.children(recursive=True) + [app]]
try:
    if mode == "knopka":
        begin(); beside("Кинозал"); screen("knopka-spisok", 4); click('[data-focus="live-cats"]'); screen("knopka-otkryta"); end()
    else:
        begin(); beside("Кинозал"); screen("spisok", 4, 3)
        rail("guide"); until('!!document.querySelector(".gd-cell")', 15); time.sleep(3); fit(); screen("telegid", 3, 3)
        for i, q in enumerate(("гор", "кино", "синтел")):
            rail("search"); click('[data-focus="sr-field"]'); key("ctrl+a"); clipboard(q); key("ctrl+v"); time.sleep(2); fit(); key("Down"); time.sleep(.3); key("Down"); time.sleep(.5); print("выбрано", js("(document.activeElement.dataset.focus||'')+' '+document.activeElement.textContent.slice(0,60)"), until('T.on("video-on")', 12), flush=True); screen(f"poisk-{i}", 3, 2); key("Escape"); time.sleep(.4); key("Escape"); time.sleep(.6)
        rail("live"); time.sleep(1.5); fit(); js("document.querySelector('[data-focus=\"nav-settings\"]').click()"); time.sleep(1); fit()
        js("document.querySelector('[data-focus=\"sheet-appearance\"]').click()"); screen("nastroiki", 1.5, 2)
        end(); time.sleep(2); begin(True); beside("Горизонт HD"); screen("svetlaya", 4, 3)
        end(); time.sleep(2); begin(); key("F11"); time.sleep(2); print("весь экран", client(), flush=True); beside("Кинозал"); time.sleep(.5); click(".lrow", "Кинозал"); print("плеер", bool(ready()), flush=True); time.sleep(1)
        move(.5, .4); print("кнопки", bool(until("!!T.where('.tb-tile')", 4)), flush=True)
        for i in range(4): move(.5 + i * .004, .4); screen(f"pleer-{i}", .5)
        end()
except BaseException as e:
    print("прервалось", repr(e), flush=True)
    try: screen("oshibka")
    except BaseException as e2: print(e2)
finally:
    if app and app.is_running():
        for q in app.children(recursive=True) + [app]:
            try: q.kill()
            except psutil.Error: pass
