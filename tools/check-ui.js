// Страница выполняет то, что просит check-ui.py, и отвечает. Мышь и клавиатура в проверке настоящие, отсюда только читают.
(async () => {
  const at = "http://127.0.0.1:18090";
  const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
  window.jsErrors = [];
  addEventListener("error", (e) => window.jsErrors.push(e.message));
  addEventListener("unhandledrejection", (e) => window.jsErrors.push(String(e.reason)));
  window.T = {
    /** Середина первого видимого подходящего элемента в долях окна. */
    where(sel, text) {
      for (const el of document.querySelectorAll(sel)) {
        const r = el.getBoundingClientRect(), x = r.left + r.width / 2, y = r.top + r.height / 2;
        if (r.width < 2 || r.height < 2 || x < 0 || y < 0 || x > innerWidth || y > innerHeight) continue;
        if (text && !el.textContent.includes(text)) continue;
        return [x / innerWidth, y / innerHeight];
      }
      return null;
    },
    text: () => document.body.innerText.replace(/\s+/g, " "),
    focus: () => document.activeElement?.dataset?.focus ?? "",
    player: () => !!document.querySelector(".player:not(.closing)"),
    on: (c) => document.documentElement.classList.contains(c),
  };
  // Журнал ввода: что пришло с клавиатуры и что после этого стояло в поле.
  window.keys = [];
  for (const type of ["keydown", "beforeinput", "input"]) addEventListener(type, (e) => {
    if (e.target instanceof HTMLInputElement) window.keys.push([Math.round(performance.now()), type, e.key ?? e.data ?? e.inputType, e.keyCode ?? "", e.target.value]);
  }, true);
  while (!document.body) await sleep(20);
  let done = 0, last = null;
  const answer = () => fetch(`${at}/ans`, { method: "POST", body: JSON.stringify(last) });
  for (;;) {
    try {
      const { n, js } = await (await fetch(`${at}/cmd?${Math.random()}`)).json();
      if (!js) { await sleep(40); continue; }
      if (n === done) { await answer(); await sleep(40); continue; } // ответ потерялся по дороге
      let v;
      try { v = await eval(js); } catch (e) { v = { bad: String(e) }; }
      done = n; last = { n, v: v ?? null };
      await answer();
    } catch { await sleep(150); }
  }
})();
