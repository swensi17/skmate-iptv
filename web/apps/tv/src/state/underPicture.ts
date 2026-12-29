import { onPictureMoved, pictureMoved } from "@skmate/player";
import { detectPlatform } from "../platform";

/*
 * An LG TV on which the picture went black each time its element moved from one screen into the next, and the channel was
 * opened anew (#5959, #6080). The channel list called up with ◀ never moves it: there it only turns small. So on such a
 * TV the element stays in one place for good, under the page, and only its box follows the screen; the page is
 * see-through over it (platform/videoPlane.ts), as it is over Samsung's own player.
 */

const KEY = "skmate.pictureUnder";
/** "1": pictures are lost on the way here. "0": they stood still even in one place, so that is not the reason. */
let mark: string | null | undefined;
const kept = (): string | null => { if (mark === undefined) { try { mark = localStorage.getItem(KEY); } catch { mark = null; } } return mark; };
const keep = (v: string) => { mark = v; try { localStorage.setItem(KEY, v); } catch { /* this run only */ } };

export const isUnder = (): boolean => kept() === "1";
/** Pictures are lost as they move: from now on they stay under the page. False when that is no way out on this TV. */
export function goUnder(): boolean {
  if (isUnder()) { keep("0"); return false; }
  if (kept() !== null || detectPlatform() !== "webos") return false;
  keep("1");
  return true;
}

/** Often enough for a window that slides; between, whoever changes the place says so. */
const FOLLOW_MS = 100;
let host: HTMLElement | null = null;
let seat: { el: HTMLVideoElement; own: HTMLVideoElement; stop: () => void } | null = null;

export const lies = (el: Node | null): boolean => el !== null && host !== null && el.parentNode === host;

function follow(): void {
  if (!seat) return;
  const { el, own } = seat;
  if (!lies(el)) { leave(); return; }
  if (!own.parentNode) return; // between two screens: where it was
  const r = own.getBoundingClientRect(), s = el.style;
  const box = { left: `${r.left}px`, top: `${r.top}px`, width: `${r.width}px`, height: `${r.height}px`, objectFit: own.style.objectFit || "contain" };
  let moved = false;
  for (const k of ["left", "top", "width", "height", "objectFit"] as const) if (s[k] !== box[k]) { s[k] = box[k]; moved = true; }
  const frame = own.parentElement, plays = !el.paused && el.readyState >= 3 && el.currentTime > 0;
  if (frame && frame.hasAttribute("data-under") !== plays) { if (plays) frame.setAttribute("data-under", "on"); else frame.removeAttribute("data-under"); }
  if (moved) pictureMoved();
}

function leave(): void {
  if (!seat) return;
  seat.stop();
  seat.own.parentElement?.removeAttribute("data-under");
  seat = null;
}

/** [el] is shown where [own] stands on the page, without being moved there. */
export function sit(el: HTMLVideoElement, own: HTMLVideoElement): void {
  leave();
  own.style.visibility = "hidden";
  const id = setInterval(follow, FOLLOW_MS);
  const off = onPictureMoved(follow);
  document.addEventListener("scroll", follow, true);
  seat = { el, own, stop: () => { clearInterval(id); off(); document.removeEventListener("scroll", follow, true); } };
  follow();
}

/** A new element under the page for [own]'s place. */
export function under(own: HTMLVideoElement): HTMLVideoElement {
  if (!host) {
    host = document.createElement("div");
    host.setAttribute("aria-hidden", "true");
    host.style.cssText = "position:fixed;left:0;top:0;width:0;height:0;z-index:-2;";
    document.body.insertBefore(host, document.body.firstChild);
  }
  const el = own.cloneNode(false) as HTMLVideoElement;
  el.className = "";
  el.removeAttribute("src");
  el.style.cssText = "position:fixed;background:#000;";
  el.muted = own.muted;
  host.appendChild(el);
  sit(el, own);
  return el;
}
/** Tests only. */
export function resetUnder(): void { leave(); host = null; mark = undefined; }
