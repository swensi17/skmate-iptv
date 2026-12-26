import { trimNow } from "./edges";

/**
 * A list of rows of any heights starts on a whole row wherever it is scrolled to. Scrolled by what the focused row
 * needed, it stopped in the middle of the row at the top; that one is not drawn (edges.ts), and the hole in its place,
 * a different one at every press, looked like the list sliding down and coming back (#5012, #5028).
 */
export interface Span { top: number; bottom: number }

/**
 * Where to scroll for [rows] (top to bottom, only those around the view matter) with the focus on [at]: the row before
 * and the row after it are whole in sight, and the view begins with a row.
 */
export function startOf(rows: readonly Span[], at: number, scroll: number, view: number): number {
  const el = rows[at];
  if (!el) return scroll;
  const before = rows[at - 1] ?? { top: 0, bottom: 0 }, after = rows[at + 1] ?? el;
  const fits = (s: Span): boolean => Math.max(el.bottom, s.bottom) - Math.min(el.top, s.top) <= view;
  const low = fits(after) ? after.bottom : el.bottom;
  const high = fits(before) ? before.top : el.top;
  if (at === 0) return 0;
  if (high < scroll) {
    // Up: the first row that shows is the one before the focused.
    return low - high <= view ? high : el.top;
  }
  let from = scroll;
  if (low > scroll + view) from = low - view;
  // The row the edge would cut goes out whole, but never the focused one.
  for (let i = at - 1; i >= 0; i--) {
    const r = rows[i] as Span;
    if (r.bottom <= from + 1) break;
    if (r.top < from - 1) return Math.min(el.top, (rows[i + 1] as Span).top);
  }
  return from;
}

/** Brings the focused [el] of [box] into view by [startOf]. [marks]: what begins a line besides what takes the focus (headings). */
export function keepRowsWhole(box: HTMLElement, el: HTMLElement, marks = ".caption"): void {
  moveTo(box, el, marks);
  // In the same step, before anything is painted: left for the next frame (and under a held arrow for the moment it is
  // let go), a row hidden at the bottom edge went up the list still hidden, a hole among the others (#5460).
  trimNow(box);
}

function moveTo(box: HTMLElement, el: HTMLElement, marks: string): void {
  const all = box.querySelectorAll<HTMLElement>(`[data-focus],${marks}`);
  const at = Array.prototype.indexOf.call(all, el) as number;
  if (at < 0) return;
  const view = box.clientHeight, now = box.scrollTop;
  const span = (n: HTMLElement): Span => {
    let top = 0;
    for (let x: HTMLElement | null = n; x && x !== box; x = x.offsetParent as HTMLElement | null) top += x.offsetTop;
    return { top, bottom: top + n.offsetHeight };
  };
  const mine = span(el);
  const rows: Span[] = [mine];
  let first = true;
  for (let i = at - 1; i >= 0; i--) {
    const s = span(all[i] as HTMLElement), next = rows[0] as Span;
    if (s.top >= next.top - 1) continue; // beside it, on the same line
    s.bottom = Math.min(s.bottom, next.top);
    rows.unshift(s);
    first = i === 0;
    if (s.bottom < Math.min(now, mine.top - view)) { first = false; break; }
  }
  const index = rows.length - 1;
  for (let i = at + 1; i < all.length; i++) {
    const s = span(all[i] as HTMLElement);
    if (s.top < mine.bottom - 1) continue;
    rows.push(s);
    // A heading alone says nothing: the row under it comes along.
    if ((all[i] as HTMLElement).hasAttribute("data-focus")) { if (rows.length > index + 2) rows.splice(index + 1, 1); break; }
  }
  const to = Math.round(index === 0 && !first && at > 0 ? now : startOf(rows, index, now, view));
  if (Math.abs(to - now) < 1) return;
  // The end of the list has no more to scroll: a row's worth of room under it lets the top stay whole there too.
  const lack = to - (box.scrollHeight - view);
  if (lack > 0) {
    const own = box.getAttribute("data-pad") ?? String(parseFloat(getComputedStyle(box).paddingBottom) || 0);
    box.setAttribute("data-pad", own);
    box.style.paddingBottom = `${(parseFloat(box.style.paddingBottom) || Number(own)) + lack}px`;
  }
  box.scrollTop = to;
}
