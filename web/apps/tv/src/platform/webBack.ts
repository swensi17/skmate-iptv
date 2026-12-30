/**
 * A phone's own Back (the system gesture or button) in the browser: instead of leaving the page it becomes the app's
 * Back, as on Android: a panel closes, the player returns to the list. One history entry stands between the app and the
 * page before it; it is put there on a touch (browsers skip entries made without one) and put back while something is
 * still open. At the top of the app the next Back leaves as usual. TVs and the Android shell have their own Back.
 *
 * Opened from Media Station X the remote's Back reaches the page as a step back in history, and with no entry to step
 * back to MSX closed the whole app from any panel or the player. There the entry is put back on any other key while something is open; a Back key the page saw itself
 * just before is not run a second time. What a key opens is on the page only a moment after it (a film's page, the player,
 * a section): it is looked for then as well, or Back straight after OK closed MSX.
 */
import { detectPlatform, leaveAskedAt } from "./index";
import { backKey, capacitorApp } from "./android";
import { inMsx } from "../state/settings";

const MARK = "skmateBack";
/** What Back still has to close; `data-back` on <html> is said by App.tsx: a section, a channel's column, the side menu. */
const OPEN = "[data-modal], .st-sheet:not(.out), .player:not(.closing), .home-cats.open, .home-on .gs, html[data-back]";
/** After a key the page is looked at so many times more: a slow TV draws a film's page late, a screen may still be loading. */
const LOOKS_MS = [350, 1500];
/** A history step this soon after a Back key is that same press, already handled. */
const SAME_PRESS_MS = 400;
/** The note "press Back again" stands this long (App.tsx EXIT_BACK_MS). */
const EXIT_MS = 2200;
/** Asked to leave so lately, the app is not guarded again. */
const LEFT_MS = 1000;
const BACK_KEYS = new Set(["Escape", "Backspace", "GoBack", "BrowserBack", "XF86Back"]);
const BACK_CODES = new Set([8, 27, 461, 10009]);

export function installWebBack(w: Window = window, platform = detectPlatform(), msx = inMsx()): () => void {
  const doc = w.document;
  if (platform !== "browser" || capacitorApp(w)) return () => {};
  const arm = () => {
    try {
      if ((w.history.state as { [MARK]?: boolean } | null)?.[MARK]) return;
      w.history.pushState({ [MARK]: true }, "");
    } catch { /* a sandboxed frame without history: Back stays the browser's */ }
  };
  // MSX: a key while something is open puts the entry back, so the next Back closes it; at the top Back leaves as usual.
  // A finger that held a row (its menu opens without a click) counts too.
  const lift = (e: Event) => { if (!msx) e.target?.addEventListener("touchend", () => setTimeout(arm, 0), { once: true, passive: true }); };
  const touch = () => { if (msx ? doc.querySelector(OPEN) : doc.documentElement.getAttribute("data-input") === "touch") arm(); };
  let lastKey = -Infinity, looking = 0;
  /** Looks again in a moment; keys that come one after another put it off, so a held arrow costs nothing. */
  const look = (n = 0) => {
    w.clearTimeout(looking);
    if (n < LOOKS_MS.length) looking = w.setTimeout(() => { touch(); look(n + 1); }, (LOOKS_MS[n] as number) - (LOOKS_MS[n - 1] ?? 0));
  };
  const key = (e: KeyboardEvent) => {
    if (BACK_KEYS.has(e.key) || BACK_CODES.has(e.keyCode)) { if (e.isTrusted) { lastKey = Date.now(); if (msx) w.clearTimeout(looking); } } else if (msx) { touch(); look(); }
  };
  const click = () => { touch(); if (msx) look(); };
  let timer = 0;
  const pop = () => {
    if (msx) {
      if (Date.now() - lastKey > SAME_PRESS_MS) backKey(doc);
    } else if (doc.documentElement.getAttribute("data-input") !== "touch" || !backKey(doc)) {
      return;
    }
    w.clearTimeout(timer);
    w.clearTimeout(looking);
    // After the panel has had its moment to go: the entry returns only while there is still something to close.
    // On a phone it returns at once: only a second Back while the note about leaving stands goes to the page before.
    timer = w.setTimeout(() => {
      // The app has asked to leave and there was no page before it: the next Back is MSX's own and closes it.
      if (msx && Date.now() - leaveAskedAt() < LEFT_MS) return;
      if (doc.querySelector(OPEN) || (!msx && !doc.querySelector(".home-exit-toast"))) arm();
      else if (!msx) timer = w.setTimeout(arm, EXIT_MS);
    }, msx ? 350 : 120);
  };
  doc.addEventListener("click", click, true);
  doc.addEventListener("touchstart", lift, { capture: true, passive: true });
  w.addEventListener("keydown", key, true);
  w.addEventListener("popstate", pop);
  return () => {
    doc.removeEventListener("click", click, true);
    doc.removeEventListener("touchstart", lift, true);
    w.removeEventListener("keydown", key, true);
    w.removeEventListener("popstate", pop);
    w.clearTimeout(timer);
    w.clearTimeout(looking);
  };
}
