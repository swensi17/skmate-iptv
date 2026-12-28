import { detectPlatform } from "./index";
import { PLANE_ATTR } from "@skmate/player";

const NUDGE = "0.999";

/**
 * Makes a Samsung TV draw the picture it already plays. On Tizen the video goes to a hardware plane under the page;
 * after a channel starts, the plane sometimes stays blank (sound only) until something above it is drawn again — a
 * press of OK that shows the controls made the picture appear (Tizen 4, #1730), and the preview in the channel panel
 * kept only its sound (#1694). A tiny change of the element's opacity over two frames makes the page composite the
 * video's box again. Elsewhere nothing is done.
 * [stands]: the picture is on the screen already. Then only something over it is drawn, as those controls were: a
 * picture that is not quite opaque leaves its plane for these two frames, and the window blinked (#5881).
 */
export function repaintVideo(el: HTMLElement, platform = detectPlatform(), stands = false): void {
  if (platform !== "tizen") return;
  if (stands) { drawOver(el); return; }
  // Hidden while Samsung's own player draws: its object is what stands over the plane.
  if (el.style.visibility === "hidden") el = document.querySelector<HTMLElement>(`object[${PLANE_ATTR}]`) ?? el;
  const raf = typeof requestAnimationFrame === "function" ? requestAnimationFrame : (fn: () => void) => setTimeout(fn, 16);
  if (el.style.opacity === NUDGE) return; // being drawn already: taken for its own opacity, the nudge would stay on
  const before = el.style.opacity;
  el.style.opacity = NUDGE;
  raf(() => raf(() => { el.style.opacity = before; }));
}

let sheet: HTMLElement | null = null;
/** A sheet nobody can see (one step of 255) over the picture's box, for two frames. */
function drawOver(el: HTMLElement): void {
  if (sheet || !document.body) return; // being drawn already
  const r = el.getBoundingClientRect();
  if (r.width < 1 || r.height < 1) return;
  const d = sheet = document.createElement("div");
  d.setAttribute("aria-hidden", "true");
  d.style.cssText = `position:fixed;left:${r.left}px;top:${r.top}px;width:${r.width}px;height:${r.height}px;z-index:2147483000;pointer-events:none;background:rgba(0,0,0,0.004);`;
  document.body.appendChild(d);
  const off = () => { sheet = null; d.parentNode?.removeChild(d); };
  if (typeof requestAnimationFrame === "function") requestAnimationFrame(() => requestAnimationFrame(off)); else setTimeout(off, 32);
}

/**
 * When the picture is nudged after it started to play, ms. The plane may be ready a second or more after the sound, and
 * then waits for the next thing drawn over it: the bar's step each second used to be that, every five seconds since
 * 2.9.17, and the picture came 1-3 s late (Tizen 4, #4398).
 */
export const REPAINT_AT = [0, 200, 400, 700, 1000, 1400, 1800, 2400, 3000, 4000] as const;

/** Up to here the picture is only coming, and is nudged itself; later it stands, and is drawn over. */
const COMING_MS = 200;

/** [repaintVideo] over the first seconds of a picture; the answer calls the rest off. [stands]: it was on the screen before. */
export function repaintOpening(el: HTMLVideoElement, platform = detectPlatform(), stands = false): () => void {
  if (platform !== "tizen") return () => undefined;
  const timers = REPAINT_AT.map((ms) => setTimeout(() => repaintVideo(el, platform, stands || ms > COMING_MS), ms));
  return () => timers.forEach((id) => clearTimeout(id));
}
