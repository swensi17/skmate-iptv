import { detectPlatform } from "./index";

/**
 * Makes a Samsung TV draw the picture it already plays. On Tizen the video goes to a hardware plane under the page;
 * after a channel starts, the plane sometimes stays blank (sound only) until something above it is drawn again — a
 * press of OK that shows the controls made the picture appear (Tizen 4, #1730), and the preview in the channel panel
 * kept only its sound (#1694). A tiny change of the element's opacity over two frames makes the page composite the
 * video's box again. Elsewhere nothing is done.
 */
export function repaintVideo(el: HTMLVideoElement, platform = detectPlatform()): void {
  if (platform !== "tizen") return;
  const raf = typeof requestAnimationFrame === "function" ? requestAnimationFrame : (fn: () => void) => setTimeout(fn, 16);
  const before = el.style.opacity;
  el.style.opacity = "0.999";
  raf(() => raf(() => { el.style.opacity = before; }));
}
