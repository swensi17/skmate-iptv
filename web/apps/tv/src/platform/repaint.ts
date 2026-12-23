import { detectPlatform } from "./index";

const NUDGE = "0.999";

/**
 * Makes a Samsung TV draw the picture it already plays. On Tizen the video goes to a hardware plane under the page;
 * after a channel starts, the plane sometimes stays blank (sound only) until something above it is drawn again — a
 * press of OK that shows the controls made the picture appear (Tizen 4, #1730), and the preview in the channel panel
 * kept only its sound (#1694). A tiny change of the element's opacity over two frames makes the page composite the
 * video's box again. Elsewhere nothing is done.
 */
export function repaintVideo(el: HTMLElement, platform = detectPlatform()): void {
  if (platform !== "tizen") return;
  // Hidden while Samsung's own player draws: its object, just before the video, is what stands over the plane.
  const own = el.style.visibility === "hidden" ? el.previousElementSibling as HTMLElement | null : null;
  if (own && own.tagName === "OBJECT") el = own;
  const raf = typeof requestAnimationFrame === "function" ? requestAnimationFrame : (fn: () => void) => setTimeout(fn, 16);
  if (el.style.opacity === NUDGE) return; // being drawn already: taken for its own opacity, the nudge would stay on
  const before = el.style.opacity;
  el.style.opacity = NUDGE;
  raf(() => raf(() => { el.style.opacity = before; }));
}

/**
 * When the picture is nudged after it started to play, ms. The plane may be ready a second or more after the sound, and
 * then waits for the next thing drawn over it: the bar's step each second used to be that, every five seconds since
 * 2.9.17, and the picture came 1-3 s late (Tizen 4, #4398).
 */
export const REPAINT_AT = [0, 200, 400, 700, 1000, 1400, 1800, 2400, 3000, 4000] as const;

/** [repaintVideo] over the first seconds of a picture; the answer calls the rest off. */
export function repaintOpening(el: HTMLVideoElement, platform = detectPlatform()): () => void {
  if (platform !== "tizen") return () => undefined;
  const timers = REPAINT_AT.map((ms) => setTimeout(() => repaintVideo(el, platform), ms));
  return () => timers.forEach((id) => clearTimeout(id));
}
