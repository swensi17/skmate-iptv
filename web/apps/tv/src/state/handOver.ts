import { pictureMoved, type PlayerEngine } from "@skmate/player";
import { note } from "./journal";
import { goUnder, lies, sit } from "./underPicture";

/**
 * The picture that plays goes over from the full screen into the preview's window, and from there to the full screen
 * (#5696): its element and its player move, the stream is not opened again (#5543). It was closed and asked for anew: black for seconds, one more viewing to the provider.
 * The player gives it only when the very screen that takes its place wants this address; otherwise it is closed at once.
 */
export interface HandedOver { url: string; el: HTMLVideoElement; engine: PlayerEngine; close: () => void }

/** Longest a picture is kept between the two screens; they change in one go, so it is taken within a frame or two. */
const KEEP_MS = 4_000;
let running: string | null = null;
let wanted: string | null = null;
let kept: (HandedOver & { timer: ReturnType<typeof setTimeout>; holder: HTMLElement }) | null = null;
/** A TV that lets the picture go when its element moves: from then on each screen opens its own. */
let off = false;
/** Pictures lost on the way, one after another. */
let lost = 0;
/** One stream that ran dry as it moved is not the TV's way: after a single one every screen opened anew for the evening. */
const LOST_MOST = 2;

/** The address that plays on a screen and may be handed over; null when it stopped. */
export function runs(url: string | null): void { running = url; }
/** True when [url] can be taken over: it plays now, or lies between the screens. */
export const canTake = (url: string): boolean => !off && (running === url || kept?.url === url);
/** Said while the next screen is drawn: it takes [url] if it plays. */
export function want(url: string): void {
  if (off) return;
  wanted = url;
  void Promise.resolve().then(() => { if (wanted === url) wanted = null; });
}

function drop(): void {
  const k = kept;
  if (!k) return;
  kept = null;
  clearTimeout(k.timer);
  k.close();
  k.holder.parentNode?.removeChild(k.holder);
  if (lies(k.el)) k.el.parentNode?.removeChild(k.el);
}

/** The screen it played on goes: [h] is kept if the one coming wants it, else closed. */
export function give(h: HandedOver): void {
  running = null;
  drop();
  if (off) { h.close(); return; }
  const holder = document.createElement("div");
  holder.setAttribute("aria-hidden", "true");
  holder.style.cssText = "position:fixed;left:0;top:0;width:0;height:0;overflow:hidden;visibility:hidden;";
  document.body.appendChild(holder);
  if (!lies(h.el)) put(h, () => holder.appendChild(h.el));
  kept = { ...h, holder, timer: setTimeout(drop, KEEP_MS) };
  // The screens change in one go, the old one first or last: once it is done the answer is known.
  if (wanted !== h.url) { const mine = kept; void Promise.resolve().then(() => { if (kept === mine && wanted !== h.url) drop(); }); }
}

/** The picture kept for [url], set in [own]'s place; null when there is none, or [fits] refuses its player. */
export function take(url: string, own: HTMLVideoElement, fits: (engineId: string) => boolean): HandedOver | null {
  const k = kept;
  if (!k) return null;
  if (k.url !== url || !own.parentNode || !fits(k.engine.id)) { drop(); return null; }
  kept = null;
  clearTimeout(k.timer);
  if (lies(k.el)) {
    dress(k.el, own);
    k.holder.parentNode?.removeChild(k.holder);
    sit(k.el, own);
    return k;
  }
  dress(k.el, own);
  put(k, () => own.parentNode?.insertBefore(k.el, own));
  own.style.display = "none"; // stays where it is: the page's own tree is counted by it
  k.holder.parentNode?.removeChild(k.holder);
  pictureMoved(); // the page opens over the new place with the very draw that brings the screen
  return k;
}

/** [el] looks and sounds as [own] does; what Samsung's player set on it (hidden) stays. */
export function dress(el: HTMLVideoElement, own: HTMLVideoElement): void {
  if (el.muted !== own.muted) el.muted = own.muted;
  if (lies(el)) return; // its box follows [own] by itself
  if (el.className !== own.className) el.className = own.className;
  const s = el.style;
  s.objectFit = own.style.objectFit;
  for (const k of ["transform", "left", "top", "width", "height"] as const) { const v = own.style[k] || ""; if (s[k] !== v) s[k] = v; }
}

/** The browser pauses an element that is moved: it plays on at once. */
function put(h: HandedOver, move: () => void): void {
  move();
  h.engine.moved?.();
  if (h.engine.id !== "avplay") void h.el.play()?.catch?.(() => undefined);
}

/** Where the last one was lost: into the window, or out of it. One way may do on a TV where the other never does. */
let lostSmall = false;

/** The picture did not go on after it moved: a TV that does so twice in a row opens each screen's own stream from then on. */
export function lostOnTheWay(url: string, engine: string, small = false): void {
  lostSmall = small;
  const most = ++lost >= LOST_MOST, stays = most && goUnder();
  if (stays) lost = 0;
  off = most && !stays;
  note("player", `${url} stood still after it moved into the window on ${engine}: opened again${stays ? ", it stays in one place from now on" : off ? ", no more moves" : ""}`);
}
/** The picture went on after it moved. */
export function cameThrough(small = lostSmall): void { if (small === lostSmall) lost = 0; }
/** Tests only. */
export function resetHandOver(): void { drop(); off = false; lost = 0; running = wanted = null; }
