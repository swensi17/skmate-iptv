import { type Direction, logoGate, nextFocus } from "@skmate/ui";

const ARROWS = [37, 38, 39, 40], WAY: Record<number, Direction> = { 37: "left", 38: "up", 39: "right", 40: "down" };
/** Asks an emptied row (KinoView.tsx Row) for its cards. */
export const MAKE = "kn-make";
/** The card of [list] that lies [way] from [on]. */
function cardOf(list: HTMLElement[], on: HTMLElement, way: Direction): HTMLElement | undefined {
  const box = (el: HTMLElement, id: string) => { const r = el.getBoundingClientRect(); return { id, x: r.left, y: r.top, w: r.width, h: r.height }; };
  const id = nextFocus(list.filter((x) => x !== on).map((x) => box(x, String(list.indexOf(x)))).concat(box(on, "on")), "on", way);
  return id === null ? undefined : list[Number(id)];
}
const cardsOf = (row: HTMLElement): HTMLElement[] => Array.from(row.querySelectorAll<HTMLElement>(".kn-card"));
/**
 * The next card by an arrow, looked for in its own row or in the one beside it and nowhere else. By geometry over the
 * whole page ▲ went to the search field every other time: the row above stands behind the top edge, and the field, which
 * stays in its place, was as near. False: there is no such row or card, the arrow leaves the rows as before.
 */
function toCard(e: KeyboardEvent): boolean {
  const on = (e.target as HTMLElement | null)?.closest?.<HTMLElement>(".kn-card"), row = on?.closest<HTMLElement>(".kn-row"), way = WAY[e.keyCode];
  if (!on || !row || !way) return false;
  if (way === "left" || way === "right") { const to = cardOf(cardsOf(row), on, way); to?.focus(); return !!to; }
  const to = (way === "up" ? row.previousElementSibling : row.nextElementSibling) as HTMLElement | null;
  if (!to || !to.classList.contains("kn-row")) return false;
  const go = () => { const card = cardOf(cardsOf(to), on, way); card?.focus(); return !!card; };
  if (go()) return true;
  // Emptied, and come to before it was made again: the press waits for its cards instead of being lost.
  to.dispatchEvent(new Event(MAKE));
  setTimeout(() => { if (document.activeElement === on) go(); }, 0);
  return true;
}
/** A row stands this far under the top edge: with it a card, 63 px lower, is clear of the margin it is scrolled into view with (72, kino.css), and the browser moves the page no further. */
export const ROW_AIR = 12;
/*
 * The page and the frame come to their place at once. A move of the page by 36 px and a growing frame, both by transform,
 * cost 133 ms of processor for a row stepped ▲ against 26 with none, the frame alone 48: the picture is painted anew on
 * every frame of them (Chrome without a graphics card, December 2026).
 */
/**
 * The remote and the wheel in the library. While an arrow is held or the wheel turns no picture starts loading: they
 * come once the page stands, as the logos of the lists do. A single press holds nothing back.
 *
 * ▲ ▼ put the row they come to under the top edge, each at the same place. Left to the browser the page went by as
 * much as the next card lacked: 40 px once, 400 the next time. Only an arrow does it, and only from row to row: the
 * mouse, a finger, ◀ ▶ and what is focused on the way back leave the page where it stands. [flat]: the phone's layout.
 */
export function kinoKeys(page: () => HTMLElement | null, flat: () => boolean): { onKeyDown: (e: KeyboardEvent) => void; onWheel: () => void; onFocusIn: (e: FocusEvent) => void } {
  let step = false, row: HTMLElement | null = null;
  return {
    onKeyDown: (e) => {
      if (ARROWS.indexOf(e.keyCode) < 0) return;
      if (e.repeat) logoGate.busy();
      // The focus moves inside this very press; one moved later is not the arrow's.
      if (e.keyCode === 38 || e.keyCode === 40) step = true;
      if (!flat() && toCard(e)) { e.preventDefault(); e.stopPropagation(); }
      if (step) setTimeout(() => { step = false; }, 0);
    },
    onWheel: () => logoGate.busy(),
    onFocusIn: (e) => {
      const to = (e.target as HTMLElement).closest<HTMLElement>(".kn-row"), other = to !== row, el = page();
      row = to;
      if (!to || !other || !step || !el || flat()) return;
      // Both are measured from the same box: the page is not positioned, so a row's place counts what stands over the page.
      el.scrollTop = Math.max(0, to.offsetTop - el.offsetTop - ROW_AIR);
    },
  };
}
