import { logoGate } from "@skmate/ui";

const ARROWS = [37, 38, 39, 40];

/**
 * The remote and the wheel in the library. While an arrow is held or the wheel turns no picture starts loading: they
 * come once the page stands, as the logos of the lists do. A single press holds nothing back.
 */
export function kinoKeys(): { onKeyDown: (e: KeyboardEvent) => void; onWheel: () => void } {
  return {
    onKeyDown: (e) => { if (e.repeat && ARROWS.indexOf(e.keyCode) >= 0) logoGate.busy(); },
    onWheel: () => logoGate.busy(),
  };
}
