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
  const look = async (name, what, at = box()) => { const p = await ctl("shot", { name: `${PART}-${name}`, box: at }); ok(what, p.left >= 0.7 && p.right >= 0.7 && p.fits && ![p.out_left, p.out_right, p.out_top, p.out_bottom].some((v) => v > 0.3) && (Number(at.split(",")[2]) > 0.9 || !p.square.length), p); return p; };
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
      key("PageUp"); // HLS
      ok("после ошибок канал играет", await ready(from));
      from = Date.now();
      key("PageUp");
      ok("и следующий тоже", await ready(from));
      from = Date.now();
      await back();
      ok("рядом со списком после полного экрана", await ready(from) && await till(seen, 3000));
      await sleep(800);
      for (let i = 0; i < 12; i++) { key("ArrowDown"); await sleep(60); }
      await sleep(2500); // в широком окне предпросмотр ушёл за курсором, в узком играет прежний канал
      ok("рядом со списком после прокрутки", await till(seen, 5000) && await moves());
      await look("prokrutka", "картинка после прокрутки");
      s = await ctl("state");
      ok("в конце подключение одно", s.open.length === 1 && s.overlap <= 120, s);
    },

    // Страница над картинкой нарисована целиком: видны скруглённые верхние углы и значок эфира.
    async ugly() {
      must("предпросмотр открылся", await beside());
      for (const n of [1, 2, 3]) { await sleep(1200); await look(`srazu-${n}`, `углы, снимок ${n}`); }
      document.documentElement.style.opacity = "0.999"; await sleep(800);
      await look("pererisovka", "углы после полной перерисовки страницы");
      document.documentElement.style.opacity = ""; await sleep(800);
      await look("posle", "углы ещё раз");
      await ctl("size", { w: 1300, h: 740 }); await sleep(1200);
      await look("razmer", "углы после смены размера");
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
      for (const [w, h] of [[1100, 640], [1600, 540], [1500, 800], [1280, 720]]) /* 1600×540: ниже окно не бывает */ {
        await ctl("size", { w, h }); await sleep(1300);
        await look(`ryadom-${w}`, `рядом со списком при окне ${w}×${h}`);
      }
      // Другой раздел не раздвигает окно: слой картинки места не просит.
      await ctl("size", { w: 1200, h: 700 }); await sleep(1000);
      for (const to of ["guide", "live"]) {
        document.querySelector(`[data-focus="nav-${to}"]`)?.click(); await sleep(2500);
        const real = (await ctl("window")).size;
        ok(`размер окна в разделе ${to}`, innerWidth === 1200 && innerHeight === 700 && Math.abs(real[0] - 1200) < 3 && Math.abs(real[1] - 700) < 3, `страница ${innerWidth}×${innerHeight}, окно ${real.join("×")}`);
        await ctl("shot", { name: `obryv-razdel-${to}` });
      }
      await ctl("size", { w: 1280, h: 720 }); await sleep(1000);
      if (!seen()) must("картинка вернулась после телегида", await beside());

      from = Date.now();
      enter();
      must("канал во весь экран", await ready(from));
      await sleep(1200);
      await ctl("reset");
      for (const [w, h] of [[1000, 700], [1500, 640], [1280, 720]]) {
        await ctl("size", { w, h }); await sleep(1300);
        await look(`okno-${w}`, `во всё окно ${w}×${h}`);
      }
      // Слой картинки не должен держать окно большим: и после полного экрана, и когда окно потом уменьшают.
      for (const [w, h] of [[1280, 720], [1000, 700]]) {
        await ctl("size", { w, h }); await sleep(1000);
        for (const on of [true, false]) {
          await window.skmateDesktop.toggleFullScreen(); await sleep(1300);
          const real = (await ctl("window")).size;
          const right = on ? Math.abs(innerWidth - screen.width) < 3 && Math.abs(innerHeight - screen.height) < 3 : innerWidth === w && innerHeight === h && Math.abs(real[0] - w) < 3 && Math.abs(real[1] - h) < 3;
          ok(`${on ? "на весь экран из" : "обратно в"} ${w}×${h}`, right, `страница ${innerWidth}×${innerHeight}, окно ${real.join("×")}`);
          await look(`ves-${w}-${on}`, `картинка ${on ? "на весь экран" : "после полного экрана"}`);
        }
        await ctl("size", { w: 960, h: 640 }); await sleep(1000);
        ok("после полного экрана окно уменьшается", innerWidth === 960 && innerHeight === 640, `${innerWidth}×${innerHeight}`);
        await look(`menshe-${w}`, "картинка в уменьшенном окне");
      }
      await ctl("size", { w: 1280, h: 720 }); await sleep(1000);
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

    // Через мост, без экранов: перемотка, дорожки, конец, запись без конца в списке.
    async zapis() {
      const av = webapis.avplay;
      // Экраны здесь ни при чём: прячем их, чтобы картинка была видна на снимке.
      document.head.append(Object.assign(document.createElement("style"), { textContent: "html, body, #app { background: transparent !important; clip-path: none !important } body * { visibility: hidden !important }" }));
      const whole = () => { av.setDisplayRect(0, 0, 1920, 1080); return `0,0,1,${9 / 16}`; };
      const seekDone = (from, sec) => till(() => events.find((e) => e.is === "time" && e.t >= from && Math.abs(e.at - sec) < 1.5), 4000);
      const open = async (path, live) => {
        const from = Date.now();
        av.stop(); av.close(); av.open(BASE + path); av.setSource({ live }); av.setMuted(false);
        let over = 0;
        av.setListener({ onstreamcompleted: () => { over++; }, onerror: (e) => mark("bad", "onerror " + e) });
        const good = await new Promise((yes) => av.prepareAsync(() => yes(true), (e) => { mark("bad", path + " " + e); yes(false); }));
        av.play();
        return { good, took: Date.now() - from, over: () => over };
      };
      const near = (sec, slack = 3) => till(() => { const at = av.getCurrentTime() / 1000; return at >= sec - 0.6 && at <= sec + slack; }, 4000);
      const chosen = (type) => av.getCurrentStreamInfo().find((t) => t.type === type)?.index ?? null;
      const film = await open("/film.mkv", false);
      must("фильм открылся", film.good);
      await till(() => av.getDuration() > 0, 2000);
      ok("длина фильма", Math.abs(av.getDuration() - 40000) < 1500, String(av.getDuration()));
      const all = av.getTotalTrackInfo();
      ok("две дорожки звука и субтитры", all.filter((t) => t.type === "AUDIO").length === 2 && all.filter((t) => t.type === "TEXT").length === 1, all);
      ok("субтитры сами не включаются", chosen("TEXT") === null);
      av.setSelectTrack("AUDIO", 2);
      ok("вторая дорожка звука", await till(() => chosen("AUDIO") === 2, 3000));
      av.setSelectTrack("TEXT", 1);
      ok("субтитры включились", await till(() => chosen("TEXT") === 1, 3000));
      let from = Date.now();
      av.seekTo(20000);
      let there = await seekDone(from, 20);
      ok("перемотка на 20-ю секунду", there, there ? `плеер там через ${there.t - from} мс` : "");
      const at = whole();
      await sleep(1200);
      await look("subtitry", "картинка фильма с субтитрами", at);
      ok("после перемотки идёт", await moves());
      from = Date.now();
      for (const to of [25000, 30000, 10000, 12000]) av.seekTo(to);
      there = await seekDone(from, 12);
      ok("четыре перемотки подряд", there && await near(12, 5), String(av.getCurrentTime()));
      av.setSelectTrack("TEXT", -1);
      ok("субтитры выключились", await till(() => chosen("TEXT") === null, 3000));
      av.pause(); await sleep(400);
      const still = av.getCurrentTime(); await sleep(1200);
      ok("пауза", av.getState() === "PAUSED" && Math.abs(av.getCurrentTime() - still) < 100);
      av.play(); await sleep(200);
      ok("после паузы идёт", await moves());
      av.seekTo(38000);
      ok("конец фильма назван один раз", await till(film.over, 6000) && (await sleep(500), film.over() === 1), String(film.over()));
      from = Date.now();
      av.seekTo(5000);
      ok("с конца можно отмотать назад", await seekDone(from, 5) && await moves(), String(av.getCurrentTime()));
      await look("nazad", "картинка после возврата с конца", at);

      const kept = await open("/event/list.m3u8", false);
      ok("запись, которая ещё идёт, с начала", kept.good && await near(0), `${av.getCurrentTime()} мс`);
      const next = await open("/film.mkv", false);
      ok("выбор дорожек прошлого потока не остался", next.good && await till(() => chosen("AUDIO") === 1, 2000) && chosen("TEXT") === null);
      av.stop(); av.close();
    },
  };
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
