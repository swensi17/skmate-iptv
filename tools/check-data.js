// Сценарий проверки данных: Xtream, M3U по ссылке и из файла, телегид, избранное, настройка, перезапуск.
// Номер запуска (__run) ставит check-data.py, прошлое состояние лежит в самой странице.
(() => {
  const B = "http://127.0.0.1:18090", STEP = "check.step";
  const mark = (k, v = "") => window.__mark(k, typeof v === "string" ? v : JSON.stringify(v));
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const at = (id) => document.querySelector(`[data-focus="${id}"]`);
  const text = () => document.body.innerText.replace(/\s+/g, " ");
  const until = async (what, look, ms = 30000) => {
    for (const end = Date.now() + ms; Date.now() < end; await sleep(100)) { const x = look(); if (x) return x; }
    const ids = [...document.querySelectorAll("[data-focus]")].map((e) => e.dataset.focus).filter((x) => !x.startsWith("ch-")).slice(0, 40);
    throw new Error(`не дождались: ${what}; на экране: ${text().slice(0, 300)}; кнопки: ${ids.join(" ")}`);
  };
  // Строки настроек отличают щелчок мыши (detail 1) от click(), который движок шлёт вслед за Enter.
  const press = (el) => el.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true, detail: 1 }));
  const click = async (id, ms) => { press(await until(id, () => at(id), ms)); await sleep(350); };
  const shot = async (name) => { await sleep(300); mark("shot", name); await sleep(900); };
  const type = async (id, value) => {
    if ((await until(id, () => at(id))).tagName !== "INPUT") press(at(id));
    const f = await until(`поле ${id}`, () => at(id)?.tagName === "INPUT" && at(id));
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value").set.call(f, value);
    f.dispatchEvent(new Event("input", { bubbles: true })); await sleep(80);
    const e = new KeyboardEvent("keydown", { key: "Enter", code: "Enter", bubbles: true, cancelable: true });
    Object.defineProperty(e, "keyCode", { get: () => 13 }); f.dispatchEvent(e); await sleep(300);
  };
  const store = (k) => JSON.parse(localStorage.getItem(k) ?? "null");
  const lists = () => store("skmate.playlists.v1")?.list ?? [];
  const kept = () => ({ lists: lists().map((p) => p.name).join(), active: store("skmate.playlists.v1")?.activeId, favs: localStorage.getItem("skmate.favorites.v1"), numbers: store("skmate.settings.v1")?.showNumbers, profile: store("skmate.profiles.v1")?.profiles?.length });
  const must = (ok, why) => { if (!ok) mark("bad", why); };
  const esc = async (n = 1) => { for (; n > 0; n--) { const e = new KeyboardEvent("keydown", { key: "Escape", code: "Escape", bubbles: true, cancelable: true }); Object.defineProperty(e, "keyCode", { get: () => 27 }); (document.activeElement || document.body).dispatchEvent(e); await sleep(500); } };
  /** Назад до списка каналов: лишний Escape там уже закрывает программу. */
  const home = async () => { for (let i = 0; i < 8 && document.querySelector('[data-focus^="sheet-"],[data-focus^="row-"],[data-focus^="pl-"],[data-focus^="act-"]'); i++) await esc(); await click("nav-live"); };
  const sheet = async (...ids) => { await click("nav-settings"); for (const id of ids) await click(id); };
  const row = (t) => [...document.querySelectorAll('[data-focus^="ch-"]')].find((e) => e.innerText.includes(t));

  /** Мост сети: то, чего в настоящем браузере не проходит. */
  async function net() {
    const get = async (path, init) => { const r = await fetch(B + path, init); return [r.status, await r.text(), r.url]; };
    let r = await get("/echo", { headers: { "User-Agent": "Check/1", Referer: "http://from/" } });
    must(r[1] === "GET Check/1 http://from/ ", `заголовки: ${r}`);
    r = await get("/echo", { method: "POST", body: "привет" }); must(/^POST .*привет$/.test(r[1]), `post: ${r}`);
    r = await get("/go/echo"); must(r[0] === 200 && r[2] === B + "/echo", `перенаправление: ${r}`);
    r = await get("/884"); must(r[0] === 884, `статус: ${r}`);
    const e = await fetch("http://127.0.0.1:9/").then(() => null, (x) => x); must(e instanceof TypeError && e.net === "network", `обрыв: ${e}`);
    const c = new AbortController(), long = await fetch(B + "/endless", { signal: c.signal }), read = long.body.getReader();
    await read.read(); c.abort(); must(await read.read().then(() => false, (x) => x.name === "AbortError"), "отмена не дошла до страницы");
    mark("net");
  }
  async function wizard() {
    for (const id of ["terms-accept", "sw-next", "sw-next", "sw-design-skmate", "sw-card-profile", "sw-next", "sw-card-type", "sw-kind-xtream"]) await click(id);
    await type("sw-f-server", B); await type("sw-f-user", "tester"); await type("sw-f-pass", "wrong"); await click("sw-go");
    await until("отказ", () => /Сервер не отдал плейлист/.test(text())); mark("refused", text().slice(0, 160));
    await click("sw-next"); // «Попробовать ещё раз»
    if (at("sw-kind-xtream")) await click("sw-kind-xtream");
    await type("sw-f-server", B); await type("sw-f-user", "tester"); await type("sw-f-pass", "s e&c/ret"); await click("sw-go");
    await until("плейлист принят", () => /Всё готово|3.000/.test(text()) && at("sw-next") && !document.querySelector(".sw-progress")); mark("xtream", text().slice(0, 160)); await shot("xtream");
    await click("sw-next");
    await until("каналы Xtream", () => row("Икс 1"));
  }
  async function first() {
    localStorage.setItem("skmate.settings.v1", JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, metadataOn: false, preview: false, vodApart: true }));
    await net();
    await wizard();
    await until("телегид Xtream", () => /Передача \d/.test(text()), 240000); mark("guide", text().slice(0, 200)); await shot("guide");

    row("Икс 2").dispatchEvent(new MouseEvent("contextmenu", { bubbles: true, cancelable: true })); await sleep(300);
    await click("cm-fav"); await until("избранное", () => (localStorage.getItem("skmate.favorites.v1") ?? "").includes("Икс 2")); await esc();
    if (at("cm-fav")) await esc();

    await click("nav-kino"); await until("медиатека", () => at("kn-f-from") && at("kn-f-cat"), 60000); mark("kino");
    await click("nav-movies"); await until("фильмы Xtream", () => /Фильм \d|Боевики/.test(text())); mark("films", text().slice(0, 160)); await shot("films");
    await click("nav-series"); await until("сериалы Xtream", () => /Сериал \d|Драмы/.test(text())); mark("series");

    await sheet("sheet-layout", "row-vp_channel_numbers"); await until("настройка", () => store("skmate.settings.v1").showNumbers === false); await home();

    // M3U: два перенаправления, сжатие, 30 000 каналов, которые сервер отдаёт дольше 20 секунд.
    await sheet("sheet-sources", "row-tab_SOURCES", "pl-add-open", "pl-ch-type", "pl-kind-m3u");
    await type("pl-f-url", B + "/go/list.m3u"); await click("pl-go"); mark("asked");
    await until("M3U в списке", () => /30.?000/.test(text()), 90000); mark("m3u", text().slice(0, 200)); await shot("m3u");

    await click("pl-add-open"); await until("выбор файла", () => at("pl-ch-file"));
    // Настоящее окно выбора: Enter и путь вводит check-data.py, странице браузер открыть его без нажатия не даёт.
    at("pl-ch-file").focus(); mark("pick");
    const got = await until("файл через окно выбора", () => at("entry-field"), 40000).catch((e) => { mark("bad", e.message); return false; });
    const input = document.querySelector('input[type="file"]'), put = new DataTransfer();
    put.items.add(new File([`#EXTM3U\n#EXTINF:-1 group-title="Свои",Из файла 1\n${B}/live/f1.ts\n#EXTINF:-1,Из файла 2\n${B}/live/f2.ts\n`], "Мой список.m3u8"));
    if (!got) { input.files = put.files; input.dispatchEvent(new Event("change", { bubbles: true })); }
    // Программа спрашивает название, в поле уже имя файла: хватает Готово.
    const named = (await until("название плейлиста", () => at("entry-field"))).value; await click("entry-done"); mark("named", named);
    await until("файл в списке", () => lists().length === 3 && !at("pl-ch-file")); await shot("file");
    await home();
    await until("каналы из файла", () => row("Из файла 1")); mark("file", text().slice(0, 160));
  }
  const same = (was, now) => JSON.stringify(was) === JSON.stringify(now);
  /** После закрытия окна, вылета, отключения питания и потери localStorage на месте должно быть всё. */
  async function again(run, before) {
    const after = ["", "закрытия", "вылета", "отключения питания", "потери localStorage"][run];
    await until("каналы после перезапуска", () => row("Из файла 1"), 60000);
    const now = kept(); mark("kept", now); must(same(before, now), `после ${after} было ${JSON.stringify(before)}, стало ${JSON.stringify(now)}`);
    await shot(`after-${run}`); if (run === 4) return;
    if (run === 1) {
      // Прежние плейлисты открываются без сервера: их копия лежит в программе.
      await sheet("sheet-sources", "row-tab_SOURCES", `pl-${lists()[0].id}`, "act-0"); await home();
      await until("каналы Xtream из копии", () => row("Икс 1"), 60000); mark("copy");
      await sheet("sheet-sources", "row-tab_SOURCES", `pl-${lists()[2].id}`, "act-0"); await home(); await until("файл снова", () => row("Из файла 1"));
    }
    const was = store("skmate.settings.v1").showNumbers;
    await sheet("sheet-layout", "row-vp_channel_numbers"); await until("настройка", () => store("skmate.settings.v1").showNumbers === !was); await home();
    if (run === 2) {
      // Сразу после удаления пропадёт питание: плейлист вернуться не должен.
      await sheet("sheet-sources", "row-tab_SOURCES", `pl-${lists()[1].id}`); press(await until("удалить", () => document.querySelector(".st-option.danger"))); await sleep(350);
      await click("confirm-ok"); await until("плейлист удалён", () => lists().length === 2); await home();
    }
  }
  (async () => {
    while (!document.body) await sleep(15);
    setInterval(() => at("tgw-ok")?.click(), 200); // приглашение в Telegram всплывает само
    const [step, before] = (localStorage.getItem(STEP) ?? "0|").split(/\|(.*)/s); mark("step", step);
    const run = window.__run, was = before && JSON.parse(before);
    if (run === 0) await first(); else { must(+step === run, `запуск ${run}, а сохранён шаг ${step}`); await again(run, was); }
    localStorage.setItem(STEP, `${+step + 1}|${JSON.stringify(kept())}`); mark("saved", kept());
    await sleep(1000); mark("done");
  })().catch((e) => mark("error", `${e?.message ?? e} ${e?.stack ?? ""}`));
})();
