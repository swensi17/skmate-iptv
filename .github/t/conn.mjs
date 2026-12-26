// Подключения к провайдеру: смена дизайна, перезагрузка, 200 переключений. node conn.mjs <new|was> <browser|webos|tizen|old> <ts|hls>
import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "./tv.mjs"; import fs from "node:fs"; fs.mkdirSync("out", { recursive: true });
const [B, K, S] = process.argv.slice(2); const TV = await provider(120, S); let bad = 0; const t0 = Date.now();
const UA = { tizen: "Mozilla/5.0 (SMART-TV; LINUX; Tizen 4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/4.0 TV Safari/538.1", webos: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/53.0.2785.34 Safari/537.36 WebAppManager" }[K] ?? "";
const DIST = B === "was" ? { old: "base/old" }[K] ?? "base/dist" : { tizen: "pk/wgt", webos: "web/release/webos", old: "pk/wgt" }[K] ?? "web/apps/tv/dist";
const a = await open({ dist: DIST, ua: UA, seed: seed(TV.url, { design: "drm" }, K === "old" && B !== "was" ? `S("skmate.shell.old","1");` : ""), args: ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"] });
const CODE = { yellow: 405, red: 403 }; const press = async (...k) => { for (const x of k) { if (CODE[x]) for (const type of ["rawKeyDown", "keyUp"]) await a.send("Input.dispatchKeyEvent", { type, key: "Unidentified", windowsVirtualKeyCode: CODE[x] }); else await a.key(x); await sleep(180); } };
const text = (c) => a.ev(`[].slice.call(document.querySelectorAll(${JSON.stringify(c)})).filter(e=>e.offsetParent!==null).map(e=>e.textContent).join("|")`);
const until = async (what, f, ms = 20000) => { const t = Date.now(); while (Date.now() - t < ms) { if (await f()) return true; await sleep(150); } bad++; console.log("  FAIL", what, (await a.ev("document.body.innerText")).slice(0, 200)); await a.shot(`out/FAIL-${what}.jpg`); return false; };
const foc = () => a.ev(`(document.activeElement.textContent||"").slice(0,80)`), design = () => a.ev(`JSON.parse(localStorage.getItem("skmate.settings.v1")).design||"skmate"`);
const plays = () => a.ev(`[].some.call(document.querySelectorAll("video"),function(v){return v.currentTime>0.3&&!v.paused&&v.videoWidth>0})`);
const videos = () => a.ev(`document.querySelectorAll("video").length`);
let mark = 0; const tell = async (what) => { const l = S === "ts" ? TV.conns.slice(mark) : TV.seen.slice(mark); const most = S === "ts" ? Math.max(0, ...l.map((x) => x.n)) : "-"; const r = { what, opened: S === "ts" ? l.filter((x) => x.w === "+").length : l.length, most, now: S === "ts" ? TV.now() : "-", videos: await videos(), plays: await plays() }; mark = (S === "ts" ? TV.conns : TV.seen).length; console.log(JSON.stringify(r), S === "ts" ? l.map((x) => `${((x.t - t0) / 1000).toFixed(1)}${x.w}${x.u.replace("/live/", "").replace(/\?.*/, "a")}`).join(" ") : ""); if (S === "ts" && (r.now > 1 || most > 1)) { bad++; console.log("  FAIL подключений больше одного"); } return r; };
console.log("##", B, K, S);
await until("список", async () => /Все каналы/.test(await text(".d-title"))); await press("ArrowDown", "ArrowDown", "ArrowDown", "Enter"); await until("играет", plays); await sleep(4000); await tell("канал открыт в Lite");
const toFull = async (r) => {
  await press("yellow"); await until("меню", async () => /Меню/.test(await text(".d-title"))); for (let i = 0; i < 20 && !/Обычная версия/.test(await text(".pick")); i++) await press("ArrowDown"); await press("Enter"); await until("обычная", async () => (await design()) === "skmate"); await until("играет в обычной", plays); await sleep(5000); await tell(`Lite > обычная ${r}`); await a.shot(`out/${r}-full.jpg`);
};
const toLite = async (r) => {
  for (let i = 0; i < 6 && !(await a.ev(`!!document.querySelector(".tb-rail")`)); i++) { await press("Escape"); await sleep(700); } await sleep(1500); await tell(`обычная, из плеера в список ${r}`);
  for (let i = 0; i < 6 && !(await a.ev(`!!document.activeElement.closest(".tb-rail")`)); i++) await press("ArrowLeft"); for (let i = 0; i < 16 && !/settings/.test(await a.ev(`document.activeElement.getAttribute("data-focus")||""`)); i++) await press("ArrowDown");
  await press("Enter"); await sleep(1500); for (let i = 0; i < 25 && !/Вид экрана/.test(await foc()); i++) await press("ArrowDown"); await press("Enter"); await sleep(700); for (let i = 0; i < 30 && !/^Дизайн/.test(await foc()); i++) await press("ArrowDown"); await press("Enter"); await sleep(700); await press("ArrowDown", "Enter");
  await until("Lite", async () => (await design()) === "drm" && await a.ev(`!!document.querySelector(".drm")`)); await sleep(6000); await tell(`обычная > Lite ${r}`); await a.shot(`out/${r}-lite.jpg`);
};
for (let r = 1; r <= 3; r++) { await toFull(r); await toLite(r);
  if (await a.ev(`document.querySelector(".d-panel").getClientRects().length>0`)) await press("Enter"); await until("играет в Lite", plays); await sleep(3000); await tell(`канал в Lite ${r}`);
}
// Запись архива переходит вместе с местом
await press("red"); await until("программа", async () => /Программа/.test(await text(".d-title"))); await sleep(800); await press("ArrowUp", "ArrowUp", "Enter"); await until("архив играет", async () => /utc=/.test(TV.seen[TV.seen.length - 1]) && await plays()); await sleep(3000); await tell("архив в Lite"); await toFull("архив"); await toLite("архив"); if (await a.ev(`document.querySelector(".d-panel").getClientRects().length>0`)) await press("Enter"); await until("играет в Lite", plays); await sleep(2000); await tell("после архива");
for (let r = 1; r <= 5; r++) { await a.reload(); await sleep(7000); await tell(`перезагрузка ${r}`); }
await until("играет после перезагрузки", plays); await tell("перед переключениями");
const n0 = TV.seen.length; for (let i = 0; i < 200; i++) { await a.key(i % 7 ? "ArrowUp" : "ArrowDown"); await sleep(60); } await until("играет после 200", plays); await sleep(4000); const s = await tell("200 быстрых переключений"); console.log("  запросов каналов за 200 нажатий", TV.seen.length - n0);
await press("red"); await until("программа", async () => /Программа/.test(await text(".d-title"))); await press("Escape"); await sleep(500); await until("играет", plays);
for (let i = 0; i < 20; i++) { await press("Enter"); await sleep(250); await press("PageDown", "ArrowDown", "Escape"); await sleep(200); } await sleep(1500); await tell("20 раз список открыт и закрыт");
console.log("  ошибок", a.errors.length, a.errors.slice(0, 3)); if (a.errors.length) bad++; await a.close(); TV.close(); fs.writeFileSync("out/conn.json", JSON.stringify(TV.conns)); console.log("bad", bad); process.exit(bad ? 1 : 0);
