// Сценарий проверки: плейлист, прокрутка, канал во весь экран и в окне у списка. Отметки читает check.py.
(() => {
  const S = (k, v) => localStorage.setItem(k, typeof v === "string" ? v : JSON.stringify(v));
  // Первый запуск идёт через мастер, как у человека. Второй раз программа открывается с тем, что сохранила сама.
  const kept = !!localStorage.getItem("skmate.playlists.v1");
  if (!kept) S("skmate.settings.v1", { language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, metadataOn: false, preview: true });
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const raf = () => new Promise((r) => requestAnimationFrame(r));
  const KEYS = { ArrowDown: 40, ArrowUp: 38, ArrowLeft: 37, ArrowRight: 39, Enter: 13, Escape: 27 };
  const key = (k, repeat = false) => { for (const t of ["keydown", "keyup"]) { if (t === "keyup" && repeat) continue; const e = new KeyboardEvent(t, { key: k, code: k, bubbles: true, cancelable: true, repeat }); Object.defineProperty(e, "keyCode", { get: () => KEYS[k] }); (document.activeElement || document.body).dispatchEvent(e); } };
  const stat = (d) => { d.sort((a, b) => a - b); const q = (p) => d[Math.floor((d.length - 1) * p)].toFixed(1); return `n=${d.length} p50=${q(.5)} p95=${q(.95)} p99=${q(.99)} max=${q(1)} >25мс=${d.filter((x) => x > 25).length}`; };
  const hold = async (ms, everyMs) => { const d = []; let last = await raf(), sent = 0; const end = last + ms; while (last < end) { if (last - sent >= everyMs) { sent = last; key("ArrowDown", true); } const t = await raf(); d.push(t - last); last = t; } return stat(d); };
  const at = (id) => document.querySelector(`[data-focus="${id}"]`);
  const firstRun = async () => {
    const url = "http://127.0.0.1:18080/pl.m3u";
    let typed = false, last = "";
    for (let i = 0; i < 150; i++) {
      await sleep(300);
      if (document.querySelector(".sw-progress")) continue;
      const field = at("sw-f-url");
      if (field && !typed) {
        if (field.tagName !== "INPUT") { field.click(); continue; }
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(field, url);
        field.dispatchEvent(new Event("input", { bubbles: true })); await sleep(100); key("Enter"); typed = true; continue;
      }
      const id = ["terms-accept", "sw-go", "sw-kind-m3u", "sw-card-type", "sw-card-profile", "sw-design-skmate", "sw-next", "tgw-ok"].find(at);
      if (!id) { if (/Канал \d/.test(document.body.innerText)) return window.__mark("added", localStorage.getItem("skmate.playlists.v1")); continue; }
      if (id !== last) window.__mark("step", id + " " + document.body.innerText.replace(/\s+/g, " ").slice(0, 60));
      last = id; at(id).click();
    }
    window.__mark("error", "мастер не дошёл до каналов: " + document.body.innerText.replace(/\s+/g, " ").slice(0, 200));
  };
  (async () => {
    while (!document.body) await sleep(15);
    if (!kept) await firstRun();
    // Приглашение в Telegram всплывает само через несколько секунд и забирает ввод: закрыть, как закрыл бы человек.
    setInterval(() => { const ok = at("tgw-ok"); if (ok) { window.__mark("telegram"); ok.click(); } }, 200);
    while (!document.body || !/Канал \d/.test(document.body.innerText)) await sleep(15);
    await raf(); await raf();
    window.__mark("list", document.body.innerText.slice(0, 80).replace(/\s+/g, " "));
    await sleep(3000);
    window.__mark("idle", "focus=" + (document.activeElement && document.activeElement.className));
    await sleep(3000);
    window.__mark("scroll33", await hold(5000, 33));
    window.__mark("scroll0", await hold(5000, 0));
    window.__mark("focus", document.activeElement && document.activeElement.innerText.replace(/\s+/g, " ").slice(0, 90));
    await sleep(500);
    if (!document.activeElement?.classList.contains("lrow")) window.__mark("error", "курсор не в списке каналов: " + document.activeElement?.className);
    key("Enter"); await sleep(3000);
    await sleep(4000); window.__mark("full", document.documentElement.className); await sleep(4000);
    // Один Escape возвращает к списку, картинка в окне рядом с ним открывается заново с задержкой.
    const on = () => document.documentElement.classList.contains("video-on");
    key("Escape"); await sleep(1000);
    for (let i = 0; i < 80 && !on(); i++) await sleep(100);
    await sleep(2000); window.__mark("mini", on() + " " + document.documentElement.style.getPropertyValue("--video-hole")); await sleep(4000);
    let shown = 0, all = 0; const watch = setInterval(() => { all++; shown += on(); }, 50);
    const got = await hold(5000, 33); clearInterval(watch);
    window.__mark("scrollvideo", got + ` с картинкой ${Math.round(100 * shown / all)}% времени`);
    window.__mark("done"); 
  })().catch((e) => window.__mark("error", e.stack));
})();
