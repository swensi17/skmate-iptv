import type { ComponentChildren } from "preact";
import { useEffect, useState } from "preact/hooks";
import { backKey } from "../platform/android";
import { t } from "../i18n";
import { desktop, useFullScreen } from "../state/desktop";
import { useWatched } from "../state/windowBar";
import { PIN } from "./pinMark";
import "./windowBar.css";

/** The height of the bar in a window, in the page's own pixels: the stage starts under it (main.tsx). */
export const BAR_H = 36;
/** Near enough to the top edge of a full-screen picture to ask for the bar. */
const NEAR = 64;

const WORDS = {
  ru: { pin: "Поверх всех окон", unpin: "Не держать поверх окон", min: "Свернуть", max: "Развернуть", restore: "Вернуть размер", close: "Закрыть" },
  en: { pin: "Keep on top", unpin: "Stop keeping on top", min: "Minimize", max: "Maximize", restore: "Restore", close: "Close" },
};
const words = () => (document.documentElement.lang === "ru" ? WORDS.ru : WORDS.en);

const Mark = ({ children }: { children: ComponentChildren }) => (
  <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">{children}</svg>
);

/**
 * The bar of the window on a computer, in place of the system's: keep on top and full screen stand next to Minimize. In a
 * window it is always there. On the whole screen it lies over the page: always over the lists, and over a picture only
 * while the mouse is near the top or the player's own buttons show.
 */
export function WindowBar() {
  const win = desktop()?.window;
  const full = useFullScreen();
  const watched = useWatched();
  const [is, setIs] = useState({ pinned: false, maximized: false });
  const [near, setNear] = useState(false);
  useEffect(() => win?.watch(setIs), []);
  // The side button of a mouse is Back, as in a browser; the page itself has no history to go through.
  useEffect(() => {
    if (!win) return;
    const side = (e: MouseEvent) => { if (e.button !== 3 && e.button !== 4) return; e.preventDefault(); if (e.type === "mouseup" && e.button === 3) backKey(); };
    addEventListener("mousedown", side, true); addEventListener("mouseup", side, true);
    return () => { removeEventListener("mousedown", side, true); removeEventListener("mouseup", side, true); };
  }, []);
  const over = !!full?.on;
  useEffect(() => {
    if (document.documentElement.classList.contains("win-full") !== over) { document.documentElement.classList.toggle("win-full", over); dispatchEvent(new Event("resize")); } // the stage takes the bar's place
    if (!over) { setNear(false); return; }
    const onMove = (e: MouseEvent) => setNear(e.clientY < NEAR);
    const gone = () => setNear(false);
    document.addEventListener("mousemove", onMove, true);
    document.documentElement.addEventListener("mouseleave", gone);
    return () => { document.removeEventListener("mousemove", onMove, true); document.documentElement.removeEventListener("mouseleave", gone); };
  }, [over]);
  if (!win || !full) return null;
  const w = words();
  const key = (cls: string, label: string, run: () => void, mark: ComponentChildren, on?: boolean) => (
    // Not a stop for the arrows (no data-focus), and a press leaves the focus where it was on the page.
    <button class={`wb-key ${cls}${on ? " on" : ""}`} type="button" tabIndex={-1} title={label} aria-label={label} aria-pressed={on} onClick={run}><Mark>{mark}</Mark></button>
  );
  const hidden = over && !!watched && !near && !watched.shown;
  return (
    <div class={`wb${over ? " over" : ""}${watched ? " watching" : ""}${hidden ? " hidden" : ""}`} onMouseDown={(e) => e.preventDefault()}>
      {watched ? (
        <button class="wb-back" type="button" tabIndex={-1} onClick={() => watched.leave()}><Mark><path d="M9.8 3.2 5 8l4.8 4.8" /></Mark>{t("wzBack")}</button>
      ) : null}
      <div class="wb-name" onMouseDown={(e) => { if (e.button !== 0 || over) return; if (e.detail === 2) win.maximize(); else win.drag(); }}>
        {watched ? watched.name : over ? "" : "SkMate IPTV"}
      </div>
      <div class="wb-keys">
        {key("pin", is.pinned ? w.unpin : w.pin, win.pin, <path d={PIN} fill={is.pinned ? "currentColor" : "none"} />, is.pinned)}
        {key("full", t(over ? "fullScreenExit" : "fullScreen"), full.toggle,
          over ? <path d="M6.2 2.6v3.6H2.6M9.8 2.6v3.6h3.6M6.2 13.4V9.8H2.6M9.8 13.4V9.8h3.6" /> : <path d="M2.6 6V2.6H6M10 2.6h3.4V6M13.4 10v3.4H10M6 13.4H2.6V10" />)}
        <i class="wb-line" />
        {key("min", w.min, win.minimize, <path d="M3 8h10" />)}
        {over ? null : key("max", is.maximized ? w.restore : w.max, win.maximize,
          is.maximized ? <path d="M5.4 5.2V3.2h7.4v7.4h-2M3.2 5.4h7.4v7.4H3.2z" /> : <rect x="3.2" y="3.2" width="9.6" height="9.6" rx="1" />)}
        {key("close", w.close, win.close, <path d="m3.6 3.6 8.8 8.8M12.4 3.6l-8.8 8.8" />)}
      </div>
    </div>
  );
}
