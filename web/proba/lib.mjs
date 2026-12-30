process.env.CDP ??= "9561"; process.env.AT = "";
const { win, sleep } = await import("./c.mjs");
export { sleep };
export async function msx({ tv = true, q = "?msx=1&layout=tv" } = {}) {
  const w = await win();
  await w.send("Page.enable"); await w.send("Network.enable");
  await w.send("Emulation.setDeviceMetricsOverride", tv ? { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false } : { width: 390, height: 844, deviceScaleFactor: 2, mobile: true });
  if (!tv) await w.send("Emulation.setTouchEmulationEnabled", { enabled: true, maxTouchPoints: 5 });
  const back = async (ms = 700) => { const h = (await w.send("Page.getNavigationHistory")).result; if (h.currentIndex < 1) return "нет"; await w.send("Page.navigateToHistoryEntry", { entryId: h.entries[h.currentIndex - 1].id }); await sleep(ms); return (await w.ev("location.href")).indexOf("/menu") > 0 ? "ВЫШЛИ" : "остались"; };
  const where = () => w.ev(`(()=>{const q=(s)=>!!document.querySelector(s);return [q('.kino')?'медиатека:'+(document.querySelector('.kino h2')?.textContent):'',q('.film')?'фильм':'',q('.vod-player')?'плеер фильма'+(q('.vod-player .tb-hud:not(.out)')?'+панель':''):q('.player')?'плеер':'',q('.home-on')?'каналы':'',q('.tb-rail.open')?'меню':'',q('.home-exit-toast')?'ещё раз':'','на '+(document.activeElement?.dataset?.focus??document.activeElement?.tagName),history.state?'запись':''].filter(Boolean).join(', ')})()`);
  const until = async (js, n = 40) => { for (let i = 0; i < n; i++) { if (await w.ev(js)) return true; await sleep(250); } return false; };
  const go = async (more = "") => { await w.send("Page.navigate", { url: "http://127.0.0.1:5232/menu" }); await sleep(400); await w.send("Page.navigate", { url: "http://127.0.0.1:5231/" + q + more }); await until(`!!document.querySelector('[data-focus=nav-kino]') && !!document.querySelector('[data-focus^=ch-]')`, 80); await sleep(1500); };
  const key = async (k, n = 1, ms = 0) => { for (let i = 0; i < n; i++) await w.key(k); if (ms) await sleep(ms); };
  /** До пункта меню слева одними стрелками. */
  const nav = async (id) => { for (let i = 0; i < 6 && !(await w.ev(`!!document.activeElement?.closest('.tb-rail')`)); i++) await key("ArrowLeft"); for (const d of ["ArrowDown", "ArrowUp"]) for (let i = 0; i < 8 && (await w.at()) !== id; i++) await key(d); const ok = (await w.at()) === id; await key("Enter", 1, 800); return ok; };
  return { ...w, back, where, until, go, key, nav };
}
