import { isCompact } from "@skmate/ui";
import { detectPlatform } from "../platform";

/** The keyboard of a TV lies over the page from somewhat above its middle down (a Samsung of 2017: from 45%), and the page is not told. */
const CLEAR = 0.4, EDGE = 24;

/** By how much a window goes up so that a field at [top]..[bottom] of a screen [height] high is over the keyboard; the field's top stays on the screen. */
export const liftBy = (top: number, bottom: number, height: number): number => Math.max(0, Math.min(bottom - height * CLEAR, top - EDGE));

/** Raises the window [el] is typed in over the TV's keyboard (#6562). Returns what puts it back. */
export function liftField(el: HTMLElement, tv: boolean = detectPlatform() !== "browser"): () => void {
  const box = tv && !isCompact() ? el.closest<HTMLElement>("[data-modal], .st-sheet, .setup-wizard") : null;
  if (!box) return () => undefined;
  const at = el.getBoundingClientRect(), by = liftBy(at.top, at.bottom, window.innerHeight);
  if (by < 1) return () => undefined;
  // The stage is drawn scaled: a pixel of the screen is not a pixel of the page.
  const scale = box.offsetHeight > 0 ? box.getBoundingClientRect().height / box.offsetHeight : 1, up = Math.round(by / (scale || 1));
  // The layer fills the screen by its edges: both move, its size stays. A window in the middle of its dimmed layer goes
  // up as the layer grows over the upper edge: the dimming stays whole.
  const { top, bottom } = box.style, middle = /(^| )scrim( |$)/.test(box.className);
  box.style.top = `${middle ? -2 * up : -up}px`;
  if (!middle) box.style.bottom = `${up}px`;
  return () => { box.style.top = top; box.style.bottom = bottom; };
}
