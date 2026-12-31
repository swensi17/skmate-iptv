import { runGate } from "@skmate/ui";

/**
 * The rows of the library stay made after they are left, so going back over them costs what it cost to pass them by.
 * Up to 2.9.32 a row was emptied as soon as it was 1600 px behind, under the held arrow itself: each way back made its
 * cards and decoded its pictures anew, twice the work of 2.9.31, which let nothing go.
 *
 * What is made is counted instead. Over [keep] rows the furthest from the window go, one at a time, and only once the
 * page has stood still: no arrow is held and it has not moved for [REST_MS].
 */
export const REST_MS = 800;
const NEXT_MS = 40;
/** A row nearer to the window than this is never let go, however many there are. */
export const AIR = 1600;

export interface RowKeeper {
  /** [el] of [page] is made; [free] empties it and tells whether it did. Returns the call for a row that is gone by itself. */
  add(el: HTMLElement, page: HTMLElement, free: () => boolean): () => void;
}

export function createRowKeeper(keep: () => number, held: () => boolean = runGate.isRunning): RowKeeper {
  const made = new Map<HTMLElement, { page: HTMLElement; free: () => boolean }>();
  let timer: ReturnType<typeof setTimeout> | undefined, stood = -1;
  const again = (ms: number) => { if (timer === undefined) timer = setTimeout(tidy, ms); };
  function tidy() {
    timer = undefined;
    const page = made.size > keep() ? made.values().next().value!.page : null;
    if (!page) { stood = -1; return; }
    const at = page.scrollTop;
    if (held() || at !== stood) { stood = at; again(REST_MS); return; }
    const w = page.getBoundingClientRect();
    if (w.bottom <= w.top) { stood = -1; return; } // the library is not on the screen
    const far: Array<{ el: HTMLElement; off: number }> = [];
    made.forEach((_, el) => { const r = el.getBoundingClientRect(), off = Math.max(w.top - r.bottom, r.top - w.bottom); if (off > AIR) far.push({ el, off }); });
    far.sort((a, b) => b.off - a.off);
    for (const x of far) if (made.get(x.el)!.free()) { made.delete(x.el); if (made.size > keep()) again(NEXT_MS); return; }
  }
  return {
    add(el, page, free) {
      made.set(el, { page, free });
      if (made.size > keep()) again(REST_MS);
      return () => { made.delete(el); };
    },
  };
}
