/**
 * A phone's own Back (the system gesture or button) in the browser: instead of leaving the page it becomes the app's
 * Back, as on Android: a panel closes, the player returns to the list. One history entry stands between the app and the
 * page before it; it is put there on a touch (browsers skip entries made without one) and put back while something is
 * still open. At the top of the app the next Back leaves as usual. TVs and the Android shell have their own Back.
 *
 * Opened from Media Station X the remote's Back reaches the page as a step back in history, and with no entry to step
 * back to MSX closed the whole app from any panel or the player. There the entry is put back on any other key while something is open; a Back key the page saw itself
 * just before is not run a second time.
 */
import { detectPlatform } from "./index";
import { backKey, capacitorApp } from "./android";
import { inMsx } from "../state/settings";

const MARK = "skmateBack";
/** What Back still has to close. */
const OPEN = "[data-modal], .st-sheet:not(.out), .player:not(.closing), .home-cats.open";
/** A history step this soon after a Back key is that same press, already handled. */
const SAME_PRESS_MS = 400;
/** The note "press Back again" stands this long (App.tsx EXIT_BACK_MS). */
const EXIT_MS = 2200;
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
  let lastKey = -Infinity;
  const key = (e: KeyboardEvent) => {
    if (BACK_KEYS.has(e.key) || BACK_CODES.has(e.keyCode)) { if (e.isTrusted) lastKey = Date.now(); } else if (msx) touch();
  };
  let timer = 0;
  const pop = () => {
    if (msx) {
      if (Date.now() - lastKey > SAME_PRESS_MS) backKey(doc);
    } else if (doc.documentElement.getAttribute("data-input") !== "touch" || !backKey(doc)) {
      return;
    }
    w.clearTimeout(timer);
    // After the panel has had its moment to go: the entry returns only while there is still something to close.
    // On a phone it returns at once: only a second Back while the note about leaving stands goes to the page before.
    timer = w.setTimeout(() => {
      if (doc.querySelector(OPEN) || (!msx && !doc.querySelector(".home-exit-toast"))) arm();
      else if (!msx) timer = w.setTimeout(arm, EXIT_MS);
    }, msx ? 350 : 120);
  };
  doc.addEventListener("click", touch, true);
  doc.addEventListener("touchstart", lift, { capture: true, passive: true });
  w.addEventListener("keydown", key, true);
  w.addEventListener("popstate", pop);
  return () => {
    doc.removeEventListener("click", touch, true);
    doc.removeEventListener("touchstart", lift, true);
    w.removeEventListener("keydown", key, true);
    w.removeEventListener("popstate", pop);
    w.clearTimeout(timer);
  };
}
