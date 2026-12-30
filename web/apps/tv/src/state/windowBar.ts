import { useEffect, useState } from "preact/hooks";
import { desktop } from "./desktop";

/** What is on the whole screen now: its name for the bar of the window, the way out, and whether its own buttons show. */
export interface Watched { name: string; leave: () => void; shown: boolean }

let now: Watched | null = null;
const listeners = new Set<(w: Watched | null) => void>();
const tell = (w: Watched | null) => { now = w; listeners.forEach((l) => l(w)); };

/** The player tells the bar of the window about itself, while it is open. Nothing on a TV. */
export function useWatchedInBar(name: string, shown: boolean, leave: () => void): void {
  useEffect(() => { if (desktop()) tell({ name, shown, leave }); }, [name, shown, leave]);
  useEffect(() => () => tell(null), []);
}

export function useWatched(): Watched | null {
  const [w, setW] = useState(now);
  useEffect(() => { listeners.add(setW); setW(now); return () => { listeners.delete(setW); }; }, []);
  return w;
}

/** A mouse left alone this long has been put down: moving it again is a wish to see the buttons. */
export const REST_MS = 10_000;

/** The keys of a screenshot and those that do nothing alone: no screen of ours is to answer them. */
export function systemKey(e: Pick<KeyboardEvent, "key" | "metaKey" | "shiftKey">): boolean {
  return ["Shift", "Control", "Alt", "AltGraph", "Meta", "OS", "PrintScreen", "CapsLock", "NumLock"].indexOf(e.key) >= 0 || (e.metaKey && e.shiftKey);
}
/** The window has just been left or come back to (a screenshot, another window): the mouse passes over the picture, it asks for nothing. */
export const PASSING_MS = 2_500;
let turned = -Infinity;
/** Before every other listener of keys. */
export function installSystemKeys(w: Window = window): void {
  w.addEventListener("keydown", (e) => { if (systemKey(e)) e.stopImmediatePropagation(); }, true);
  const turn = (e: Event) => { if (e.target === w) turned = Date.now(); };
  w.addEventListener("blur", turn);
  w.addEventListener("focus", turn);
}

/**
 * The mouse over a picture. The buttons it brought are put away by a click, and a hand that only shakes must not bring
 * them back: after a click they wait for the next one, or for a mouse that has rested for [REST_MS].
 */
export class PictureMouse {
  private quiet = false;
  private last = 0;
  constructor(private clock: () => number = () => Date.now(), private left: () => number = () => turned) {}
  /** A click: did it put the buttons away? */
  clicked(away: boolean): void { this.quiet = away; this.last = this.clock(); }
  /** A move: may it bring the buttons? */
  moved(): boolean {
    const at = this.clock();
    if (at - this.left() < PASSING_MS) return false;
    if (at - this.last >= REST_MS) this.quiet = false;
    this.last = at;
    return !this.quiet;
  }
}
