/**
 * A phone's own Back (the system gesture or button) in the browser: instead of leaving the page it becomes the app's
 * Back, as on Android: a panel closes, the player returns to the list. One history entry stands between the app and the
 * page before it; it is put there on a touch (browsers skip entries made without one) and put back while something is
 * still open. At the top of the app the next Back leaves as usual. TVs and the Android shell have their own Back.
 */
import { detectPlatform } from "./index";
import { backKey, capacitorApp } from "./android";

const MARK = "skmateBack";
/** What Back still has to close. */
const OPEN = "[data-modal], .st-sheet:not(.out), .player:not(.closing), .home-cats.open";

export function installWebBack(w: Window = window, platform = detectPlatform()): () => void {
  const doc = w.document;
  if (platform !== "browser" || capacitorApp(w)) return () => {};
  const arm = () => {
    try {
      if ((w.history.state as { [MARK]?: boolean } | null)?.[MARK]) return;
      w.history.pushState({ [MARK]: true }, "");
    } catch { /* a sandboxed frame without history: Back stays the browser's */ }
  };
  const touch = () => { if (doc.documentElement.getAttribute("data-input") === "touch") arm(); };
  let timer = 0;
  const pop = () => {
    if (doc.documentElement.getAttribute("data-input") !== "touch" || !backKey(doc)) return;
    w.clearTimeout(timer);
    // After the panel has had its moment to go: the entry returns only while there is still something to close.
    timer = w.setTimeout(() => { if (doc.querySelector(OPEN)) arm(); }, 350);
  };
  doc.addEventListener("click", touch, true);
  w.addEventListener("popstate", pop);
  return () => { doc.removeEventListener("click", touch, true); w.removeEventListener("popstate", pop); w.clearTimeout(timer); };
}
