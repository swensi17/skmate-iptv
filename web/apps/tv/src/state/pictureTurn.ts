import { logoGate, runGate } from "@skmate/ui";
import { createContext } from "preact";

type Gate = Pick<typeof logoGate, "request">;
/**
 * Where a picture asks for its turn to load (gatedImage.ts). A row of the library gives its cards a turn of its own:
 * while the row is far from the window its pictures that have not begun wait here, out of the common queue. The rows stay
 * made, and a held arrow passed sixteen of them by with no picture loaded: those queued up, and were still loading, four
 * at a time, when the viewer was long at other rows, ahead of the pictures he looked at.
 *
 * What waits is loaded while the page stands (createIdlePictures), the row nearest to the window first, and so is there
 * when the viewer comes back to it.
 */
export interface PictureTurn extends Gate {
  /** The row came near the window, or left it. */
  set(open: boolean): void;
  /** Lets what waits in a far row into the queue, or takes back what has not begun. */
  lend(on: boolean): void;
  /** Something waits in a far row. */
  waits(): boolean;
}
export const PictureTurnContext = createContext<Gate>(logoGate);

export function createPictureTurn(gate: Gate = logoGate, asked: () => void = () => undefined): PictureTurn {
  interface Ask { src: string; go: () => void; stall: (() => void) | undefined; cancel: (() => void) | null }
  const asks = new Set<Ask>();
  let open = true, lent = false;
  const pass = (a: Ask) => { a.cancel = gate.request(a.src, () => { asks.delete(a); a.go(); }, a.stall); };
  const turn = (on: boolean, loan: boolean) => {
    const was = open || lent;
    open = on; lent = loan;
    if (was !== (on || loan)) Array.from(asks).forEach((a) => { if (!was) pass(a); else { a.cancel?.(); a.cancel = null; } });
    if (!on && !loan && asks.size > 0) asked();
  };
  return {
    request(src, go, stall) {
      const a: Ask = { src, go, stall, cancel: null };
      asks.add(a);
      if (open || lent) pass(a); else asked();
      return () => { asks.delete(a); a.cancel?.(); };
    },
    set: (on) => { if (on !== open) turn(on, false); },
    lend: (on) => { if (!open && on !== lent) turn(false, on); },
    waits: () => !open && asks.size > 0,
  };
}

/** The page has stood this long before the pictures of far rows are asked for. */
export const IDLE_MS = 300;
const TICK_MS = 100;

/** Lends far rows their turn, one row at a time, while the page stands and no arrow is held. */
export function createIdlePictures(held: () => boolean = runGate.isRunning): { add(el: HTMLElement, page: HTMLElement, turn: PictureTurn): () => void; asked(): void } {
  const rows = new Map<HTMLElement, { page: HTMLElement; turn: PictureTurn }>();
  let timer: ReturnType<typeof setTimeout> | undefined, at = -1, stood = 0, lent: PictureTurn | null = null;
  const again = () => { if (timer === undefined) timer = setTimeout(tick, TICK_MS); };
  const back = () => { const x = lent; lent = null; x?.lend(false); };
  function tick() {
    timer = undefined;
    const wait = Array.from(rows).filter(([, x]) => x.turn.waits());
    if (wait.length === 0) { lent = null; at = -1; return; }
    const page = wait[0]![1].page, now = page.scrollTop;
    stood = held() || now !== at ? 0 : stood + TICK_MS;
    at = now;
    again();
    if (stood < IDLE_MS) { back(); return; }
    if (lent?.waits()) return;
    const w = page.getBoundingClientRect();
    if (w.bottom <= w.top) { back(); clearTimeout(timer); timer = undefined; at = -1; return; } // the library is not on the screen
    let best = Infinity, next: PictureTurn | null = null;
    wait.forEach(([el, x]) => { const r = el.getBoundingClientRect(), off = Math.max(w.top - r.bottom, r.top - w.bottom); if (off < best) { best = off; next = x.turn; } });
    lent = next;
    (lent as PictureTurn | null)?.lend(true);
  }
  return {
    add(el, page, turn) { rows.set(el, { page, turn }); if (turn.waits()) again(); return () => { rows.delete(el); if (lent === turn) back(); }; },
    asked: again,
  };
}
