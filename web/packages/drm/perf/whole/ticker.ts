import { el, flag } from "./dom";

const WAIT_MS = 1800;
const END_MS = 1800;

/** Moves [e] by one style write, the way between is the browser's: no script runs while the words go. */
export function slide(e: HTMLElement, x: number, y: number, seconds: number): void {
  const s = e.style as CSSStyleDeclaration & { webkitTransform: string; webkitTransition: string };
  s.transition = s.webkitTransition = seconds > 0 ? `all ${seconds}s linear` : "none";
  s.transform = s.webkitTransform = x || y ? `translate(${x}px,${y}px)` : "none";
}

/**
 * One line that is longer than its box goes past like a news line: it stands, runs to its last letter, stands and
 * begins again. A line that fits never moves. What is in [inner] is written by the caller, then told by [run].
 * [pace]: heights of the line a second.
 */
export function makeTicker(box: HTMLElement, pace = 2.2) {
  const inner = el("d-tick", box, "i");
  let timer: ReturnType<typeof setTimeout> | null = null, said = "";
  const stop = (): void => {
    if (timer !== null) clearTimeout(timer);
    timer = null; said = "";
    if (box.classList.contains("roll")) { flag(box, "roll", false); slide(inner, 0, 0, 0); }
  };
  const go = (): void => {
    timer = null;
    const room = box.clientWidth;
    if (!room) { said = ""; return; }
    flag(box, "roll", true);
    const far = inner.offsetWidth - room;
    if (far <= 1) { flag(box, "roll", false); return; }
    const seconds = Math.max(1, Math.round((far / Math.max(1, pace * inner.offsetHeight)) * 10) / 10);
    slide(inner, getComputedStyle(box).direction === "rtl" ? far : -far, 0, seconds);
    timer = setTimeout(() => { const words = said; stop(); said = words; timer = setTimeout(go, WAIT_MS); }, seconds * 1000 + END_MS);
  };
  return {
    inner, stop,
    /** [words]: what the line says now; the same words go on from where they are. */
    run(words: string): void {
      if (words === said) return;
      stop();
      said = words;
      if (words) timer = setTimeout(go, WAIT_MS);
    },
  };
}
export type Ticker = ReturnType<typeof makeTicker>;
