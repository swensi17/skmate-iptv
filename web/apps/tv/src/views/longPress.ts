/**
 * A finger held on a row (compact layout): the same "menu" the remote's held OK or the Menu key opens. The WebView's own
 * `contextmenu` on a long press is not relied on: this timer works the same everywhere. One finger at a time, so the
 * state is the module's, not a component's.
 */
import { haptic } from "@skmate/ui";

const HOLD_MS = 550;
const SLOP = 10;

let timer: ReturnType<typeof setTimeout> | undefined;
let startX = 0;
let startY = 0;
let firedAt = 0;

const cancel = (): void => { clearTimeout(timer); timer = undefined; };

/** Touch and mouse handlers to spread on a button: [onHold] fires after a still, long press of either. */
export function holdProps(onHold: () => void): {
  onTouchStart: (e: TouchEvent) => void; onTouchMove: (e: TouchEvent) => void; onTouchEnd: () => void; onTouchCancel: () => void;
  onMouseDown: (e: MouseEvent) => void; onMouseMove: (e: MouseEvent) => void; onMouseLeave: () => void;
} {
  return {
    onTouchStart: (e) => {
      cancel();
      const t = e.touches[0];
      if (!t || e.touches.length > 1) return;
      // The menu is open under the finger by the time it leaves: without this it presses the line that came up there.
      // Listened to on what was touched itself: a running title is drawn anew meanwhile, and its touch no longer reaches the row.
      e.target?.addEventListener("touchend", (end) => {
        if (firedAt !== 0 && end.cancelable) { end.preventDefault(); firedAt = 0; }
      }, { once: true, passive: false });
      startX = t.clientX; startY = t.clientY; firedAt = 0;
      timer = setTimeout(() => { timer = undefined; firedAt = Date.now(); haptic("press"); onHold(); }, HOLD_MS);
    },
    onTouchMove: (e) => {
      const t = e.touches[0];
      if (t && Math.abs(t.clientX - startX) + Math.abs(t.clientY - startY) > SLOP) cancel();
    },
    onTouchEnd: cancel,
    onTouchCancel: cancel,
    // The left button of a mouse (or the OK of a pointer remote) held: the same menu, and the release presses nothing.
    onMouseDown: (e) => {
      if (e.button !== 0) return;
      cancel();
      startX = e.clientX; startY = e.clientY; firedAt = 0;
      let done = false;
      window.addEventListener("mouseup", () => {
        cancel();
        if (!done) return;
        const eat = (c: Event) => { c.stopPropagation(); c.preventDefault(); };
        window.addEventListener("click", eat, { capture: true, once: true });
        setTimeout(() => { window.removeEventListener("click", eat, true); firedAt = 0; }, 0);
      }, { capture: true, once: true });
      timer = setTimeout(() => { timer = undefined; done = true; firedAt = Date.now(); onHold(); }, HOLD_MS);
    },
    onMouseMove: (e) => { if (timer !== undefined && Math.abs(e.clientX - startX) + Math.abs(e.clientY - startY) > SLOP) cancel(); },
    onMouseLeave: cancel,
  };
}

/** True (once) when the click that follows a finger's hold must be ignored: the hold already did its work. */
export function holdSpent(): boolean {
  if (firedAt !== 0 && Date.now() - firedAt < 1500) { firedAt = 0; return true; }
  return false;
}
