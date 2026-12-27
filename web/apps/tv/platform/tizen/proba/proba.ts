// The trial's screen: starts the service, asks it to open the page and says what came of it, step by step.
import qrcode from "qrcode-generator";
import { lanMark, lanOpen } from "../../../src/state/lanCrypto";
import { newKey } from "../../../src/state/pairCrypto";

interface State { node: string; addresses: string[]; address: string; port: number; open: boolean; error: string; seen: boolean; box: { iv: string; data: string } | null; by: string; closed: string }
interface Tizen { application: { launchAppControl(c: unknown, id: string, ok: () => void, no: (e: { name?: string; message?: string }) => void): void; getCurrentApplication(): { exit(): void } }; ApplicationControl: new (op: string) => unknown; systeminfo: { getCapability(k: string): unknown } }
const tizen = (window as unknown as { tizen?: Tizen }).tizen;
const SERVICE = "SkMateLAN1.Service", CONTROL = "http://127.0.0.1:8099/";

const say = (id: string, text: string, tone = "") => { const e = document.getElementById(id) as HTMLElement; e.textContent = text; e.className = tone; };
let key = "", pinKey = "", pin = "", asked = 0, drawn = "", launched = "";

function call(body: unknown, then: (s: State | null) => void): void {
  const x = new XMLHttpRequest();
  x.open(body ? "POST" : "GET", CONTROL, true);
  x.timeout = 3000;
  x.onload = () => { try { then(JSON.parse(x.responseText) as State); } catch { then(null); } };
  x.onerror = x.ontimeout = () => then(null);
  x.send(body ? JSON.stringify(body) : null);
}
function start(): void {
  key = newKey(); pinKey = newKey(); asked = 0; drawn = "";
  const r = new Uint32Array(1); crypto.getRandomValues(r);
  pin = String((r[0] as number) % 1000000 + 1000000).slice(1);
  say("seen", "Пока нет"); say("box", "Пока нет"); say("port", "Ждём службу");
  if (!tizen) { launched = "нет объекта tizen"; return; }
  try { tizen.application.launchAppControl(new tizen.ApplicationControl("http://tizen.org/appcontrol/operation/default"), SERVICE, () => { launched = "ok"; }, (e) => { launched = `${e.name ?? ""} ${e.message ?? ""}`; }); } catch (e) { launched = String(e); }
}
function tick(): void {
  if (!asked) {
    call({ token: lanMark(key), pin, pinToken: lanMark(pinKey), pinKey }, (s) => {
      if (s) { asked = 1; show(s); } else say("service", launched === "ok" || launched === "" ? "Запускаем, ответа пока нет…" : `Не запустилась: ${launched}`, launched === "ok" || launched === "" ? "" : "bad");
    });
  } else call(null, (s) => { if (s) show(s); else say("service", "Служба перестала отвечать", "bad"); });
}
function show(s: State): void {
  say("service", `Работает, Node ${s.node}`, "good");
  if (s.open) say("port", `Открыт: ${s.address}:${s.port}, PIN ${pin}`, "good");
  else if (s.error) say("port", s.error === "no_address" ? "У телевизора нет адреса в домашней сети" : `Не открылся: ${s.error}`, "bad");
  else if (s.closed) say("port", s.closed === "used" ? "Закрыт: плейлист принят" : `Закрыт (${s.closed})`);
  if (s.seen) say("seen", "Да, телефон подключился", "good");
  if (s.box) {
    const p = lanOpen(s.by === "pin" ? pinKey : key, s.box.iv, s.box.data);
    say("box", p ? `Да, ${p.kind === "xtream" ? "Xtream" : "ссылка"}, ключ ${s.by === "pin" ? "по PIN" : "из QR"} подошёл` : "Дошёл, но не открылся", p ? "good" : "bad");
  }
  const url = s.open ? `http://${s.address}:${s.port}/#${key}` : "";
  if (url && url !== drawn) { drawn = url; const q = qrcode(0, "M"); q.addData(url); q.make(); (document.getElementById("qr") as HTMLElement).innerHTML = q.createSvgTag({ cellSize: 4, margin: 0, scalable: true }); }
}
document.addEventListener("keydown", (e) => {
  if (e.keyCode === 13) start();
  else if (e.keyCode === 10009) tizen?.application.getCurrentApplication().exit();
});
try { say("tv", `Tizen ${String(tizen?.systeminfo.getCapability("http://tizen.org/feature/platform.version") ?? "?")}`); } catch { say("tv", navigator.userAgent); }
start();
setInterval(tick, 1000);
