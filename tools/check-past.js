// Возврат к прошлому выпуску теми же окнами, что видит человек. Отметки читает check-past.py.
(async () => {
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  const at = (id) => document.querySelector(`[data-focus="${id}"]`);
  const until = async (look, what, sec = 30) => {
    for (let i = 0; i < sec * 5; i++) { const v = look(); if (v) return v; await sleep(200); }
    throw new Error(`не дождались: ${what}`);
  };
  // Строки настроек слушают щелчок мыши (detail 1), а не click() из кода.
  const press = (e) => e.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true, detail: 1 }));
  const shown = async (name) => { await sleep(900); window.__mark("shot", name); await sleep(1500); };
  try {
    await until(() => document.querySelector(".lrow, .ltile"), "каналы", 60);
    await sleep(3000); at("tgw-ok")?.click(); await sleep(800);
    window.__mark("program", window.skmateDesktop.version);
    at("nav-settings").click();
    const about = await until(() => at("sheet-about"), "настройки"), app = at("sheet-app"); // под открытым разделом у строк списка нет имён
    press(about); await sleep(800);
    window.__mark("about", document.querySelector(".set-versions")?.textContent ?? "нет");
    document.querySelector(".set-versions")?.scrollIntoView({ block: "center" }); await shown("o-programme");
    press(app);
    press(await until(() => at("row-check_updates"), "строка обновлений"));
    await until(() => at("upd-versions"), "окно обновления"); await shown("okno-obnovleniya");
    window.__mark("update", document.querySelector(".set-update-text, .set-update-version")?.textContent ?? "нет");
    press(at("upd-versions"));
    const rows = await until(() => { const r = [...document.querySelectorAll('[data-focus^="set-back-"]')]; return r.length > 5 && r; }, "список выпусков");
    window.__mark("list", JSON.stringify(rows.map((r) => r.textContent))); await shown("drugie-versii");
    rows[rows.length - 1].scrollIntoView(); await shown("drugie-versii-konets");
    const to = rows.find((r) => r.textContent.includes(window.BACK_TO));
    if (!to) throw new Error("нужного выпуска в списке нет");
    localStorage.setItem("skmate.check.past", "на месте");
    press(to); await sleep(700); window.__mark("shot", "zagruzka");
    for (let i = 0; i < 600; i++) {
      await sleep(500); const e = document.querySelector(".set-update-text.error");
      if (e) throw new Error(e.textContent);
    }
  } catch (e) { window.__mark("fail", String(e.message ?? e)); }
})();
