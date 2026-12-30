// Экраны из исходников в настоящем окне программы, правка видна сразу: node tools/dev.mjs <папка web веток экранов> [номер]
// Номер открывает ещё одно окно рядом: своё имя, свои данные, свои порты.
// Rust не нужен: берётся установленная программа, её копия живёт в target/dev со своими данными и не мешает основной.
import { spawn } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { createRequire } from "node:module";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const web = resolve(process.argv[2] ?? "target/web/web");
const extra = Number(process.argv[3] ?? 0);
const from = join(process.env.LOCALAPPDATA ?? "", "SkMate IPTV");
const home = join(dirname(fileURLToPath(import.meta.url)), `../target/dev${extra || ""}`);
const [VITE, CDP] = [5199 - extra, 9333 + extra];

mkdirSync(join(home, "data"), { recursive: true });
writeFileSync(join(home, "portable"), "");
if (!existsSync(join(home, "libmpv-2.dll"))) copyFileSync(join(from, "libmpv-2.dll"), join(home, "libmpv-2.dll"));
// Вторая копия с тем же именем только показала бы окно первой, а вход для отладки снаружи не включить: параметры движка
// зашиты в программе. Обе строки меняются в копии на строки той же длины, поэтому файл остаётся целым.
const exe = readFileSync(join(from, "skmate-iptv.exe"));
const swap = (was, now) => {
  let n = 0;
  for (let i = exe.indexOf(was); i >= 0; i = exe.indexOf(was, i + 1), n++) exe.write(now.padEnd(was.length), i, "latin1");
  if (!n || now.length > was.length) throw new Error(`в программе нет строки ${was}`);
};
swap("uz.skmate.desktop", extra ? `uz.skmate.dev${String(extra).padStart(4, "0")}` : "uz.skmate.devmode");
swap("--disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection", `--remote-debugging-port=${CDP} --remote-allow-origins=*`);
// Мост тоже берётся из исходников: зашитые в программу части выключаются своей же первой строкой, она везде пояснение.
const bridge = join(home, "../../ui/bridge");
const parts = ["base", "player", "data", "window"].map((f) => readFileSync(join(bridge, `${f}.js`), "utf8"));
for (const p of parts) {
  const first = Buffer.from(p.slice(0, p.indexOf("\n")));
  const i = exe.indexOf(first);
  if (i < 0) throw new Error("первая строка моста не такая, как в установленной программе");
  exe.fill(" ", i, i + first.length);
  exe.write("return;", i, "latin1");
}
writeFileSync(join(home, "skmate-dev.exe"), exe);

const { createServer } = await import(pathToFileURL(createRequire(join(web, "package.json")).resolve("vite")).href.replace(/index\.cjs$/, "dist/node/index.js"));
const vite = await createServer({
  root: join(web, "apps/tv"), configFile: join(web, "apps/tv/vite.config.ts"),
  server: { host: "127.0.0.1", port: VITE, strictPort: true, hmr: { host: "127.0.0.1", port: VITE, protocol: "ws" } },
});
await vite.listen();

const app = spawn(join(home, "skmate-dev.exe"), [], { cwd: home, stdio: "ignore" });
const stop = () => { app.kill(); void vite.close().finally(() => process.exit(0)); };
app.on("exit", stop);
process.on("SIGINT", stop);

const page = async () => {
  for (let i = 0; i < 100; i++) {
    const all = await fetch(`http://127.0.0.1:${CDP}/json`).then((r) => r.json()).catch(() => []);
    const it = all.find((t) => t.type === "page" && t.url.includes("tauri.localhost"));
    if (it) return it;
    await new Promise((r) => setTimeout(r, 200));
  }
  throw new Error("окно не открылось");
};
const ws = new WebSocket((await page()).webSocketDebuggerUrl);
await new Promise((r) => { ws.onopen = r; });
let n = 0;
const send = (method, params = {}, sessionId) => ws.send(JSON.stringify({ id: ++n, method, params, ...(sessionId ? { sessionId } : {}) }));
const frames = `(() => {\n${readFileSync(join(bridge, "frames.js"), "utf8")}\n})();`;
ws.onmessage = async (m) => {
  const e = JSON.parse(m.data);
  if (e.method === "Target.attachedToTarget") { // кадр сайта: своё правило до его первого кода
    const id = e.params.sessionId;
    send("Page.enable", {}, id);
    send("Page.addScriptToEvaluateOnNewDocument", { source: frames, runImmediately: true }, id);
    send("Runtime.runIfWaitingForDebugger", {}, id);
    return;
  }
  if (e.method !== "Fetch.requestPaused" || e.sessionId) return;
  const { requestId, request } = e.params;
  try {
    const url = new URL(request.url);
    const r = await fetch(`http://127.0.0.1:${VITE}${url.pathname}${url.search}`, { headers: { accept: request.headers.Accept ?? "*/*", "sec-fetch-dest": request.headers["Sec-Fetch-Dest"] ?? "" } });
    const body = Buffer.from(await r.arrayBuffer()).toString("base64");
    send("Fetch.fulfillRequest", { requestId, responseCode: r.status, body, responseHeaders: [
      { name: "Content-Type", value: r.headers.get("content-type") ?? "application/octet-stream" }, { name: "Cache-Control", value: "no-store" }] });
  } catch { send("Fetch.failRequest", { requestId, errorReason: "Failed" }); }
};
send("Network.enable");
send("Network.setCacheDisabled", { cacheDisabled: true });
send("Fetch.enable", { patterns: [{ urlPattern: "http://tauri.localhost/*" }] });
send("Page.enable");
send("Target.setAutoAttach", { autoAttach: true, waitForDebuggerOnStart: true, flatten: true, filter: [{ type: "iframe" }] });
send("Page.addScriptToEvaluateOnNewDocument", { source: parts.map((p) => `(() => {\nif (window !== window.top) return;\n${p}\n})();`).join("\n") });
send("Page.reload", { ignoreCache: true });
console.log(`готово: экраны из ${web}`);
