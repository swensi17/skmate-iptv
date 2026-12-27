// Готовый плейлист и сценарий замера внутри настоящего интерфейса.
(() => {
  const S = (k, v) => localStorage.setItem(k, typeof v === "string" ? v : JSON.stringify(v));
  localStorage.clear();
  S("skmate.playlists.v1", { list: [{ id: "1", name: "Проба", url: "http://127.0.0.1:18080/pl.m3u" }], activeId: "1" });
  S("skmate.settings.v1", { language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, metadataOn: false, engine: "avplay", preview: true });
  S("skmate.termsAccepted", "99"); S("skmate.tgWelcome", String(Date.now()));
  S("skmate.profiles.v1", { profiles: [{ id: "main", name: "A" }], activeId: "main" });
  addEventListener("DOMContentLoaded", () => { const s = document.createElement("style"); s.textContent = "object[type=\"application/avplayer\"]{opacity:0}"; document.head.appendChild(s); });
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const raf = () => new Promise((r) => requestAnimationFrame(r));
  const KEYS = { ArrowDown: 40, ArrowUp: 38, ArrowLeft: 37, ArrowRight: 39, Enter: 13, Escape: 27 };
  const key = (k, repeat = false) => { for (const t of ["keydown", "keyup"]) { if (t === "keyup" && repeat) continue; const e = new KeyboardEvent(t, { key: k, code: k, bubbles: true, cancelable: true, repeat }); Object.defineProperty(e, "keyCode", { get: () => KEYS[k] }); (document.activeElement || document.body).dispatchEvent(e); } };
  const stat = (d) => { d.sort((a, b) => a - b); const q = (p) => d[Math.floor((d.length - 1) * p)].toFixed(1); return `n=${d.length} p50=${q(.5)} p95=${q(.95)} p99=${q(.99)} max=${q(1)} >25мс=${d.filter((x) => x > 25).length}`; };
  const hold = async (ms, everyMs) => { const d = []; let last = await raf(), sent = 0; const end = last + ms; while (last < end) { if (last - sent >= everyMs) { sent = last; key("ArrowDown", true); } const t = await raf(); d.push(t - last); last = t; } return stat(d); };
  (async () => {
    while (!document.body || !/Канал \d/.test(document.body.innerText)) await sleep(15);
    await raf(); await raf();
    __mark("list", document.body.innerText.slice(0, 80).replace(/\s+/g, " "));
    await sleep(8000);
    __mark("idle", "focus=" + (document.activeElement && document.activeElement.className));
    await sleep(3000);
    __mark("scroll33", await hold(5000, 33));
    __mark("scroll0", await hold(5000, 0));
    __mark("focus", document.activeElement && document.activeElement.innerText.replace(/\s+/g, " ").slice(0, 90));
    await sleep(500); key("Enter"); await sleep(3000); 
    await sleep(10000); __mark("full", document.documentElement.className); await sleep(4000);
    key("Escape"); await sleep(700); if (!document.querySelector(".hp-pane")) key("Escape"); await sleep(5300); __mark("mini", document.documentElement.className + " " + document.documentElement.style.getPropertyValue("--video-hole")); await sleep(4000);
    __mark("scrollvideo", await hold(5000, 33));
    __mark("done"); 
  })().catch((e) => __mark("error", e.stack));
  addEventListener("error", (e) => __mark("jserror", e.message));
})();
