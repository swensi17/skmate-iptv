// Сценарий проверки плеера: управляет экранами клавишами, как человек. Сервером и окном заведует check-player.py.
(() => {
  const S = (k, v) => localStorage.setItem(k, typeof v === "string" ? v : JSON.stringify(v));
  S("skmate.settings.v1", { language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, metadataOn: false, preview: true, previewAudio: PART === "obryv", previewAudioSet: true });
  // Нажатия здесь ненастоящие, а звук предпросмотра страница включает после первого настоящего.
  Object.defineProperty(navigator, "userActivation", { value: { hasBeenActive: true, isActive: true } });
  const events = [];
  const hear = window.skmateMpv.hear;
  window.skmateMpv.hear = (e) => { events.push({ ...e, t: Date.now() }); hear(e); };
  const mark = window.__mark;
  const ok = (what, good, more = "") => mark(good ? "ok" : "bad", `${what} ${typeof more === "string" ? more : JSON.stringify(more)}`);
  /** Без этого дальше проверять нечего. */
  const must = (what, good) => { if (!good) throw new Error(what); ok(what, true); };
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const till = async (test, ms, step = 50) => { const end = Date.now() + ms; for (;;) { const v = await test(); if (v) return v; if (Date.now() > end) return null; await sleep(step); } };
  const ctl = (what, q = {}) => fetch(`${BASE}/ctl/${what}?${new URLSearchParams(q)}`).then((r) => r.json());
  const KEYS = { ArrowDown: 40, ArrowUp: 38, Enter: 13, Escape: 27, PageUp: 33, PageDown: 34 };
  const key = (k) => { for (const t of ["keydown", "keyup"]) { const e = new KeyboardEvent(t, { key: k, code: k, bubbles: true, cancelable: true }); Object.defineProperty(e, "keyCode", { get: () => KEYS[k] ?? k.charCodeAt(0) }); (document.activeElement || document.body).dispatchEvent(e); } };
  const ready = (from, ms = 8000) => till(() => events.find((e) => e.is === "ready" && e.t >= from), ms);
  /** Часы идут: картинка не стоит. */
  const moves = async () => { const a = webapis.avplay.getCurrentTime(); await sleep(1500); return webapis.avplay.getCurrentTime() > a; };
  const seen = () => document.documentElement.classList.contains("video-on");
  const box = () => { const v = document.querySelector("video[data-plane]"); if (!v) return "0,0,0,0"; const r = v.getBoundingClientRect(); return [r.left, r.top, r.width, r.height].map((n) => n / innerWidth).join(","); };
  const look = async (name, what) => { const p = await ctl("shot", { name: `${PART}-${name}`, box: box() }); ok(what, p.left >= 0.7 && p.right >= 0.7 && !(p.out_left > 0.3) && !(p.out_right > 0.3), p); return p; };
  const report = async () => Object.fromEntries((await ctl("report")).split(" ").map((x) => x.split("=")));
  const tune = async (n) => { for (const d of String(n)) { key(d); await sleep(60); } key("Enter"); };
  const errorText = () => document.querySelector(".pv-error-title")?.innerText ?? "";

  const enter = () => { if (!inList()) document.querySelector(".lrow")?.focus(); key("Enter"); };
  /** Картинка рядом со списком. В узком окне она появляется только после первого выбранного канала. */
  const beside = async () => {
    const began = Date.now() - 3000;
    if (await ready(began, 2500)) return true;
    let from = Date.now();
    key("Enter");
    if (!await ready(from)) return false;
    await sleep(500);
    from = Date.now();
    await back();
    return ready(from);
  };
  const inList = () => document.activeElement?.classList.contains("lrow");
  // В узком окне курсор после возврата нигде: ставим его на канал сами.
  const back = async () => { key("Escape"); await sleep(500); if (!document.querySelector(".lrow")) { key("Escape"); await sleep(300); } if (!inList()) document.querySelector(".lrow")?.focus(); };

  const parts = {
    async efir() {
      let from;
      must("предпросмотр без звука открылся", await beside());
      await sleep(1200);
      ok("предпросмотр видно", seen());
      await look("ryadom", "картинка рядом со списком на месте, звук выключен");
      window.skmateMpv.setVolume(70);
      await sleep(300);
      let r = await report();
      ok("предпросмотр молчит, громкость 70", r.mute === "yes" && Number(r.volume) === 70, r);

      from = Date.now();
      enter();
      must("канал во весь экран", await ready(from));
      await sleep(1500);
      window.skmateMpv.setVolume(80);
      await sleep(300);
      r = await report();
      ok("со звуком", r.mute === "no" && r.aid === "1" && Number(r.volume) === 80, r);
      window.skmateMpv.setMute(true); await sleep(200);
      ok("без звука", (await report()).mute === "yes");
      window.skmateMpv.setMute(false); await sleep(200);
      ok("звук вернулся", (await report()).mute === "no");
      ok("часы идут", await moves());
      await look("ves", "картинка во весь экран");

      await ctl("reset");
      from = Date.now();
      for (let i = 0; i < 20; i++) { key("PageUp"); await sleep(450); }
      ok("двадцать каналов подряд: последний играет", await ready(Date.now() - 400) && await moves());
      let s = await ctl("state");
      ok("подключение одно", s.open.length === 1 && s.overlap <= 120, s);

      await ctl("reset");
      const took = [];
      for (let i = 0; i < 10; i++) { from = Date.now(); key("PageDown"); const e = await ready(from); if (e) took.push(e.t - from); await sleep(750); }
      s = await ctl("state");
      took.sort((a, b) => a - b);
      ok("десять каналов с картинкой", took.length === 10 && s.open.length === 1 && s.overlap <= 120, `мс: ${took.join(" ")} пересечение ${s.overlap}`);

      from = Date.now();
      await tune(46);
      ok("HLS открылся", await ready(from));
      ok("HLS идёт", await moves());
      await look("hls", "картинка HLS");

      // С экрана ошибки номер не набрать, а кнопка следующего канала работает.
      for (const [n, want] of [[41, "404"], [42, "403"], [43, "Нет связи"], [44, "Нет связи"], [45, "повреждён"]]) {
        from = Date.now();
        if (n === 41) await tune(n); else key("PageUp");
        await sleep(100);
        const right = await till(() => errorText().includes(want), 14000);
        ok(`ошибка канала ${n}`, right, `«${errorText()}» через ${Date.now() - from} мс`);
        if (n === 42) await ctl("shot", { name: "efir-oshibka" });
        await sleep(800);
      }
      s = await ctl("state");
      ok("после ошибок лишних подключений нет", s.open.length === 0, s);
      from = Date.now();
      key("PageUp");
      ok("после ошибок канал играет", await ready(from));
      from = Date.now();
      await back();
      ok("рядом со списком после полного экрана", await ready(from) && await till(seen, 3000));
      await sleep(800);
      for (let i = 0; i < 12; i++) { key("ArrowDown"); await sleep(60); }
      from = Date.now();
      ok("рядом со списком после прокрутки", await ready(from - 200) && await till(seen, 3000));
      await sleep(800);
      await look("prokrutka", "картинка после прокрутки");
      s = await ctl("state");
      ok("в конце подключение одно", s.open.length === 1 && s.overlap <= 120, s);
    },

    async obryv() {
      let from;
      must("предпросмотр со звуком открылся", await beside());
      await sleep(1000);
      window.skmateMpv.setVolume(90); await sleep(300);
      let r = await report();
      ok("предпросмотр со звуком", r.mute === "no", r);
      await look("ryadom", "картинка рядом со списком на месте, звук включён");
      let s;
      for (const [w, h] of [[1100, 640], [1500, 800], [1280, 720]]) {
        await ctl("size", { w, h }); await sleep(1300);
        await look(`ryadom-${w}`, `рядом со списком при окне ${w}×${h}`);
      }

      from = Date.now();
      enter();
      must("канал во весь экран", await ready(from));
      await sleep(1200);
      await ctl("reset");
      for (const [w, h] of [[1000, 700], [1500, 640], [1280, 720]]) {
        await ctl("size", { w, h }); await sleep(1300);
        await look(`okno-${w}`, `во всё окно ${w}×${h}`);
      }
      for (const on of [true, false]) { await window.skmateDesktop.toggleFullScreen(); await sleep(1300); mark("window", `${on} ${innerWidth}x${innerHeight}`); if (PLATFORM_SHOT) await look(`ves-${on}`, on ? "на весь экран" : "обратно в окно"); }
      s = await ctl("state");
      ok("смена размера не открывает поток заново", s.total === 1 && s.open.length === 1, s);

      from = Date.now();
      await ctl("drop");
      let e = await ready(from, 12000);
      ok("сервер закрыл поток: канал вернулся", e && await moves(), e ? `через ${e.t - from} мс` : "");
      from = Date.now();
      await ctl("net", { on: 0 });
      await sleep(9000);
      const text = errorText();
      const back = Date.now();
      await ctl("net", { on: 1 });
      e = await ready(back, 25000);
      ok("сеть пропала на 9 секунд: канал вернулся", e && await moves(), e ? `через ${e.t - back} мс после сети, на экране было «${text}»` : "");
      s = await ctl("state");
      ok("подключение одно", s.open.length === 1 && s.overlap <= 120, s);
      ok("ошибок на экране нет", !errorText());
      await look("posle", "картинка после обрывов");
    },
  };
  const PLATFORM_SHOT = /Windows/.test(navigator.userAgent);
  (async () => {
    while (!document.body) await sleep(15);
    // Мастер первого запуска: плейлист добавляется, как у человека.
    const at = (id) => document.querySelector(`[data-focus="${id}"]`);
    let typed = false;
    const list = await till(() => {
      if (document.querySelector(".sw-progress")) return false;
      const field = at("sw-f-url");
      if (field && !typed) {
        if (field.tagName !== "INPUT") { field.click(); return false; }
        Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(field, BASE + "/pl.m3u");
        field.dispatchEvent(new Event("input", { bubbles: true }));
        typed = true;
        setTimeout(() => key("Enter"), 100);
        return false;
      }
      const id = ["terms-accept", "sw-go", "sw-kind-m3u", "sw-card-type", "sw-card-profile", "sw-next", "tgw-ok"].find(at);
      if (id) at(id).click();
      return !id && /Канал \d/.test(document.body.innerText);
    }, 40000, 300);
    mark("list", !!list);
    if (!list) throw new Error("нет списка каналов");
    setInterval(() => at("tgw-ok")?.click(), 200);
    // Курсор на первом канале: предпросмотр открывается сам.
    await till(() => document.activeElement?.classList.contains("lrow"), 5000);
    key("ArrowDown"); await sleep(300);
    await parts[PART]();
    mark("done");
  })().catch(async (e) => { await ctl("shot", { name: PART + "-stop" }); mark("error", String(e) + " " + document.body.innerText.replace(/\s+/g, " ").slice(0, 160)); mark("done"); });
})();
