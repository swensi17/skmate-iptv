// подключение к окну разработки
export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
export async function win() {
  const t = (await (await fetch(`http://127.0.0.1:${process.env.CDP ?? 9334}/json`)).json()).find((x) => x.type === "page" && x.url.includes(process.env.AT ?? "tauri.localhost"));
  const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise((r) => { ws.onopen = r; });
  let n = 0; const wait = new Map(); ws.onmessage = (m) => { const e = JSON.parse(m.data); if (e.id) { wait.get(e.id)?.(e); wait.delete(e.id); } else hear.forEach((f) => f(e)); }; const hear = [];
  const send = (method, params = {}) => new Promise((r) => { wait.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })); });
  const ev = async (expression) => { const r = await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true }); if (r.result?.exceptionDetails) throw new Error(JSON.stringify(r.result.exceptionDetails).slice(0, 500)); return r.result?.result?.value; };
  const codes = { ArrowUp: 38, ArrowDown: 40, ArrowLeft: 37, ArrowRight: 39, Enter: 13, Escape: 27 };
  const key = async (k) => { const p = { key: k, code: k, windowsVirtualKeyCode: codes[k] }; await send("Input.dispatchKeyEvent", { type: "keyDown", ...p, ...(k === "Enter" ? { text: "\r" } : {}) }); await send("Input.dispatchKeyEvent", { type: "keyUp", ...p }); await sleep(350); };
  const at = () => ev(`(document.activeElement?.dataset?.focus)||document.activeElement?.tagName`);
  const ids = () => ev(`[...document.querySelectorAll('[data-focus]')].filter(e=>e.getClientRects().length).map(e=>e.dataset.focus+':'+e.textContent.slice(0,22))`);
  const click = async (id, ms = 900) => { const r = await ev(`(()=>{const e=[...document.querySelectorAll('[data-focus]')].find(e=>e.dataset.focus===${JSON.stringify(id)});e&&e.focus();e&&e.click();return !!e})()`); if (!r) console.log("нет", id); await sleep(ms); return r; };
  const by = async (rx, ms = 900) => { const r = await ev(`(()=>{const e=[...document.querySelectorAll('[data-focus]')].filter(e=>e.getClientRects().length&&${rx}.test(e.textContent)).pop();if(e){e.focus();e.click()}return e&&e.dataset.focus})()`); if (!r) console.log("нет", String(rx)); await sleep(ms); return r; };
  const { writeFileSync } = await import("node:fs");
  const shot = async (f) => { const r = await send("Page.captureScreenshot", { format: "jpeg", quality: 80 }); writeFileSync(f, Buffer.from(r.result.data, "base64")); };
  return { on: (f) => hear.push(f), send, ev, key, at, ids, click, by, shot, done: () => ws.close() };
}
