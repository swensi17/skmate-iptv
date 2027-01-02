"""Возврат к прошлому выпуску: check-past.py <папка для снимков> <папка данных> <выпуск> <версия программы в нём> <команда...>
Команда запускает сборку --features check на месте поставленной. Выбранный выпуск должен скачаться с GitHub, встать на место
программы и открыться сам, данные остаются. Нужен интернет."""
import json, os, re, subprocess, sys, time, psutil
sys.stdout.reconfigure(encoding="utf-8")
out, data, release, program = os.path.abspath(sys.argv[1]), *sys.argv[2:5]; cmd = sys.argv[5:]; os.makedirs(out, exist_ok=True)
WIN = os.name == "nt"; log, js, journal = os.path.join(out, "vozvrat.log"), os.path.join(out, "vozvrat.js"), os.path.join(data, "journal.log")
here = os.path.dirname(os.path.abspath(__file__))
screens = re.search(r'const screens = "([^"]+)"', open(os.path.join(here, "../ui/build.mjs"), encoding="utf-8").read())[1]
open(js, "w", encoding="utf-8").write(f"window.BACK_TO = {json.dumps(release)};\n" + open(os.path.join(here, "check-past.js"), encoding="utf-8").read())
def shot(name):
    f = os.path.join(out, f"vozvrat-{name}.png")
    if WIN:
        from PIL import ImageGrab  # весь экран: только на машине GitHub
        ImageGrab.grab().save(f)
    else: subprocess.run(["import", "-window", "root", f], timeout=60)
def text(f): return open(f, encoding="utf-8", errors="replace").read() if os.path.exists(f) else ""
def ours(): return [q for q in psutil.process_iter(["name", "status"]) if "skmate-iptv" in (q.info["name"] or "") and q.info["status"] != psutil.STATUS_ZOMBIE]
def turn():
    if os.path.exists(log): os.remove(log)
    before = len(text(journal)); err = open(os.path.join(out, "vozvrat-err.txt"), "ab")
    p = subprocess.Popen(cmd, env=os.environ | {"SKMATE_CHECK_LOG": log, "SKMATE_CHECK_JS": js}, stdout=err, stderr=err)
    done, end = 0, time.time() + 420
    while time.time() < end:
        marks = [l.split("\t", 2) for l in text(log).splitlines() if l.count("\t") == 2]
        for _, name, value in marks[done:]:
            print(name, value, flush=True)
            if name == "shot": shot(value)
            if name == "fail": return p, value, marks
        done = len(marks)
        if f"start {program} " in text(journal)[before:]: return p, None, marks
        time.sleep(.2)
    return p, "новая копия не открылась", marks
for again in range(3):
    p, fault, marks = turn()
    if not fault: break
    print("не вышло:", fault, flush=True); shot(f"sboi{again}")
    for q in ours(): q.kill()
    time.sleep(45)  # у GitHub предел запросов с одного адреса, а машины проверки его делят
time.sleep(12); shot("prezhnyaya-versiya")
bad = [fault] if fault else []; got = {n: v for _, n, v in marks}
if not fault:
    if not ours(): bad.append("прежняя версия закрылась")
    own = json.loads(got["list"])
    if not any("2.9.23" in x and "нет" in x for x in own): bad.append("выпуск без файла не помечен")
    if screens not in got["about"] or got["program"] not in got["about"]: bad.append(f"О программе: {got['about']}")
    if "на месте" not in text(os.path.join(data, "keep.log")): bad.append("правка хранилища перед возвратом потерялась")
print("журнал:", text(journal)[-900:])
for q in ours(): q.kill()
time.sleep(3)
if bad: print("не прошло:", *bad, sep="\n  "); sys.exit(1)
print("возврат к", release, "прошёл")
