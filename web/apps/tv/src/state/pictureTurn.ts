import { type LogoGate, logoGate } from "@skmate/ui";
import { createContext } from "preact";

/**
 * Where a picture asks for its turn to load (gatedImage.ts). A row of the library gives its cards a turn of its own:
 * while the row is far from the window its pictures that have not begun wait here, out of the common queue. The rows stay
 * made, and a held arrow passed sixteen of them by with no picture loaded: those queued up, and were still loading, four
 * at a time, when the viewer was long at other rows, ahead of the pictures he looked at.
 */
export interface PictureTurn extends Pick<LogoGate, "request"> { /** The row came near the window, or left it. */ set(open: boolean): void }
export const PictureTurnContext = createContext<Pick<LogoGate, "request">>(logoGate);

export function createPictureTurn(gate: Pick<LogoGate, "request"> = logoGate): PictureTurn {
  interface Ask { src: string; go: () => void; stall: (() => void) | undefined; begun: boolean; cancel: (() => void) | null }
  const asks = new Set<Ask>();
  let open = true;
  const pass = (a: Ask) => { a.cancel = gate.request(a.src, () => { a.begun = true; asks.delete(a); a.go(); }, a.stall); };
  return {
    request(src, go, stall) {
      const a: Ask = { src, go, stall, begun: false, cancel: null };
      asks.add(a);
      if (open) pass(a);
      return () => { asks.delete(a); a.cancel?.(); };
    },
    set(on) {
      if (on === open) return;
      open = on;
      Array.from(asks).forEach((a) => { if (on) pass(a); else { a.cancel?.(); a.cancel = null; } });
    },
  };
}
