// https://skmate.uz -> http://skmate.uz с плейлистами: сайт подменён нашим Vite, в сеть за ним не ходим
import { msx, sleep } from "./lib.mjs"; const w = await msx();
w.on(async (e) => { if (e.method !== "Fetch.requestPaused") return; const { requestId, request } = e.params, u = new URL(request.url);
  try { const r = await fetch("http://127.0.0.1:5231" + u.pathname + u.search, { headers: { accept: request.headers.Accept ?? "*/*" } }); const b = Buffer.from(await r.arrayBuffer());
    await w.send("Fetch.fulfillRequest", { requestId, responseCode: r.status, responseHeaders: [{ name: "Content-Type", value: r.headers.get("content-type") ?? "text/plain" }], body: b.toString("base64") }); } catch { await w.send("Fetch.failRequest", { requestId, errorReason: "Failed" }); } });
await w.send("Fetch.enable", { patterns: [{ urlPattern: "*://skmate.uz/*" }] });
// что настроено на 5231, кладём на https-адрес, вместе со сводом фильмов
await w.go(); const mine = JSON.parse(await w.ev(`JSON.stringify(Object.fromEntries(Object.keys(localStorage).filter(k=>!/cache|epg|ota/.test(k)).map(k=>[k,localStorage[k]])))`));
mine["skmate.kino.v1"] ??= JSON.stringify({ v: "0", text: "x".repeat(700000) }); console.log("ключей", Object.keys(mine).length, "свод", mine["skmate.kino.v1"].length);
await w.send("Page.navigate", { url: "https://skmate.uz/version.json" }); await sleep(800);
await w.ev(`(()=>{const m=${JSON.stringify(mine)};localStorage.clear();for(const k in m)localStorage[k]=m[k];return 1})()`);
await w.send("Page.navigate", { url: "https://skmate.uz/?msx=1" }); 
for (let i = 0; i < 60 && !(await w.ev(`location.protocol==='http:' && !!document.querySelector('[data-focus^=ch-],[data-focus=terms-accept],[data-focus=sw-next]')`).catch(() => false)); i++) await sleep(500);
await sleep(1500); console.log("адрес", await w.ev("location.href.slice(0,80)"), "плейлист на месте:", await w.ev(`(localStorage['skmate.playlists.v1']||'').indexOf('k.m3u') > 0`), await w.where()); await w.shot("plain.jpg");
await w.send("Page.navigate", { url: "https://skmate.uz/?msx=1" }); await sleep(6000); console.log("второй запуск", await w.ev("location.href.slice(0,80)"), await w.ev(`(localStorage['skmate.playlists.v1']||'').indexOf('k.m3u') > 0`), await w.where()); await w.send("Fetch.disable"); w.done();
