export interface Window { first: number; last: number }

/** The rows to draw for a viewport scrolled to [top]: the visible ones plus a few either side, so the D-pad always has a neighbour to land on. */
export function visibleWindow(top: number, viewport: number, rowHeight: number, count: number, buffer = 3): Window {
  if (count <= 0) return { first: 0, last: -1 };
  const first = Math.max(0, Math.floor(top / rowHeight) - buffer);
  const last = Math.min(count - 1, Math.ceil((top + viewport) / rowHeight) + buffer);
  return { first, last };
}

/**
 * The scroll position that brings row [index] fully into view with the least movement. [room] keeps that many rows of
 * space ahead of it as well (Android's edge scroll keeps one), so the next row is already on screen.
 */
export function revealTop(top: number, index: number, rowHeight: number, viewport: number, count: number, room = 0): number {
  const ahead = Math.max(0, Math.min(room * rowHeight, (viewport - rowHeight) / 2));
  const rowTop = index * rowHeight - ahead;
  const rowBottom = (index + 1) * rowHeight + ahead;
  let next = top;
  // A move lands on whole rows: no sliver of the row above at the top edge (webOS #1869); the focused row and its
  // room stay in view, the cut row (if any) is the one past the far edge.
  if (rowTop < top) next = Math.floor(rowTop / rowHeight) * rowHeight;
  else if (rowBottom > top + viewport) next = Math.ceil((rowBottom - viewport) / rowHeight) * rowHeight;
  return Math.max(0, Math.min(next, Math.max(0, count * rowHeight - viewport)));
}

/** [top] kept inside a list that became shorter: past its end nothing is drawn, and the list stood empty. */
export const keepInside = (top: number, rowHeight: number, viewport: number, count: number): number =>
  Math.max(0, Math.min(top, Math.max(0, count * rowHeight - viewport)));

/**
 * A wheel turned by [delta] px: where it has got to ([at], kept for the next turn, so small ones add up) and the scroll
 * position to show, on a whole row: turned by 120 px over rows of 92, the list left the focused last row cut (#4499).
 */
export function wheelTop(at: number, delta: number, rowHeight: number, viewport: number, count: number): { at: number; top: number } {
  const next = keepInside(at + delta, rowHeight, viewport, count);
  return { at: next, top: keepInside(Math.round(next / rowHeight) * rowHeight, rowHeight, viewport, count) };
}

/** The scroll position that puts row [index] in the middle of the viewport (as near as the ends of the list allow). */
export function centerTop(index: number, rowHeight: number, viewport: number, count: number): number {
  const mid = index * rowHeight - (viewport - rowHeight) / 2;
  // On a whole row: the list never starts with a sliver of the row above.
  return Math.max(0, Math.min(Math.round(mid / rowHeight) * rowHeight, Math.max(0, count * rowHeight - viewport)));
}

/** A row [delta] steps away, kept inside the list. */
export function clampIndex(index: number, delta: number, count: number): number {
  return Math.max(0, Math.min(count - 1, index + delta));
}

/** Two steps closer than this are a key hammered as fast as a held one. */
export const SNAP_MS = 170;
/**
 * Whether the list follows a step at once, without its slide, which shows a part of one row more at the top and at the
 * bottom. A held key always: a TV that fell behind gave its steps further apart than [SNAP_MS], and those rows came and
 * went all the way (#5516, #5534).
 */
export const follows = (held: boolean, sinceMs: number): boolean => held || sinceMs < SNAP_MS;
