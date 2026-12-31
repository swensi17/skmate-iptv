import { trimNow } from "./edges";
import { isCompact } from "./layout";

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

/** How much of the list a row takes, down to the next one; [grows]: it may be made taller (a heading may not). */
export interface Pitch { h: number; grows: boolean }

/**
 * At the end of a list the last row stands at the bottom edge and the first one in sight is whole: what whole rows leave
 * of [room] is shared among them, a few pixels each, instead of an empty stripe under the last row or a hole over the
 * first. Every row of the list grows the same, so none looks different. Returns the pixels to add to each of [rows].
 */
export function shares(rows: readonly Pitch[], room: number): number[] {
  const add = rows.map(() => 0);
  let first = rows.length, sum = 0;
  while (first > 0 && sum + (rows[first - 1] as Pitch).h <= room + 0.5) { first--; sum += (rows[first] as Pitch).h; }
  if (first === 0) return add; // all in sight
  let n = 0;
  for (let i = first; i < rows.length; i++) if ((rows[i] as Pitch).grows) n++;
  const lack = Math.round(room - sum);
  if (n === 0 || lack <= 0) return add;
  const each = Math.floor(lack / n);
  let rest = lack - each * n;
  for (let i = rows.length - 1; i >= 0; i--) {
    if (!(rows[i] as Pitch).grows) continue;
    add[i] = each + (i >= first && rest-- > 0 ? 1 : 0);
  }
  return add;
}

/** Rows measured in whole pixels are off by less than one each. */
const ROUNDING = 6;
const FIT = "data-fit", FAT = "data-fat";
const topIn = (box: HTMLElement, n: HTMLElement): number => {
  let top = 0, x: HTMLElement | null = n;
  for (; x && x !== box; x = x.offsetParent as HTMLElement | null) top += x.offsetTop;
  // A list that is not positioned is not on the way up: its own place comes off.
  if (!x) for (x = box; x; x = x.offsetParent as HTMLElement | null) top -= x.offsetTop;
  return top;
};

/** Makes the rows of [box] as tall as [shares] says; measured again only when the box or what is in it has changed. */
export function fitRows(box: HTMLElement, marks = ".caption,.hlp-topic"): void {
  if (isCompact()) return;
  const all = box.querySelectorAll<HTMLElement>(`[data-focus],${marks}`);
  const key = () => `${box.clientHeight}|${all.length}|${box.scrollHeight}`;
  if (all.length === 0 || box.clientHeight < 8 || box.getAttribute(FIT) === key()) return;
  const undo = () => { const l = box.querySelectorAll<HTMLElement>(`[${FAT}]`); for (let i = 0; i < l.length; i++) { l[i]!.style.minHeight = ""; l[i]!.removeAttribute(FAT); } };
  undo();
  const view = box.clientHeight, full = box.scrollHeight;
  if (full > view) {
    const lines: Array<{ el: HTMLElement; top: number; h: number }> = [];
    for (let i = 0; i < all.length; i++) {
      const el = all[i] as HTMLElement, h = el.offsetHeight, prev = lines[lines.length - 1];
      if (h === 0) continue;
      const top = topIn(box, el);
      if (!prev || top >= prev.top + prev.h - 1) lines.push({ el, top, h });
    }
    const end = full - (parseFloat(getComputedStyle(box).paddingBottom) || 0);
    const add = shares(lines.map((l, i) => ({ h: (lines[i + 1]?.top ?? end) - l.top, grows: l.el.hasAttribute("data-focus") })), view - (full - end));
    let sum = 0;
    add.forEach((n, i) => { if (n <= 0) return; const l = lines[i]!; l.el.style.minHeight = `${l.h + n}px`; l.el.setAttribute(FAT, ""); sum += n; });
    // A row held by something of a fixed height did not take it: the list stays as it was.
    if (sum > 0 && Math.abs(box.scrollHeight - full - sum) > add.length) undo();
  }
  box.setAttribute(FIT, key());
}

let pressed = false;
/** A mouse button or a finger is down. */
export const holdRows = (on: boolean): void => { pressed = on; };

/** Brings the focused [el] of [box] into view by [startOf]. [marks]: what begins a line besides what takes the focus (headings). */
export function keepRowsWhole(box: HTMLElement, el: HTMLElement, marks = ".caption,.hlp-topic"): void {
  // The press itself gives the focus: a list moved now would take the row from under the finger, and the press would be lost.
  if (pressed) return;
  fitRows(box, marks);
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
    const top = topIn(box, n);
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
  // The end of the list has no more to scroll. The rows share what is left over (fitRows), so only roundings remain here;
  // where they could not, room under the last row lets the top stay whole.
  const lack = to - (box.scrollHeight - view);
  if (lack > ROUNDING) {
    const own = box.getAttribute("data-pad") ?? String(parseFloat(getComputedStyle(box).paddingBottom) || 0);
    box.setAttribute("data-pad", own);
    box.style.paddingBottom = `${(parseFloat(box.style.paddingBottom) || Number(own)) + lack}px`;
  }
  box.scrollTop = to;
}
