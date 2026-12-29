import type { ComponentChildren, RefObject } from "preact";
import { useLayoutEffect, useRef, useState } from "preact/hooks";

/** Rows drawn past each edge of the window: their posters are here before they come into view. */
const AHEAD = 4;
/** Room kept over and under the row in focus. */
const AIR = 28;

/**
 * The rows of posters of a page that scrolls as a whole (the library on a computer): the heading, the search and
 * "Continue watching" go up with them. Thousands of films are drawn as the few rows around the window. ▲ ▼ keep the column.
 */
export function PosterPage<T>(p: {
  rows: readonly T[];
  rowHeight: number;
  /** What scrolls: the screen itself. */
  page: RefObject<HTMLElement>;
  initialIndex: number;
  /** Back to that row: it is shown even when much stands over the first one, and waits drawn for the focus. */
  back?: boolean;
  idOf: (row: T) => string;
  renderRow: (row: T) => ComponentChildren;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [win, setWin] = useState({ first: p.initialIndex - AHEAD, last: p.initialIndex + AHEAD });
  const focused = useRef<number | null>(p.back ? p.initialIndex : null);
  const wanted = useRef<{ row: number; column: number } | null>(null);
  const look = () => {
    const page = p.page.current, el = box.current;
    if (!page || !el) return;
    const top = page.scrollTop - el.offsetTop;
    const first = Math.floor(top / p.rowHeight) - AHEAD, last = Math.ceil((top + page.clientHeight) / p.rowHeight) + AHEAD;
    setWin((w) => (w.first === first && w.last === last ? w : { first, last }));
  };
  useLayoutEffect(() => {
    const page = p.page.current, el = box.current;
    if (!page || !el) return;
    page.scrollTop = p.back || p.initialIndex > 0 ? el.offsetTop + p.initialIndex * p.rowHeight - (page.clientHeight - p.rowHeight) / 2 : 0;
    look();
    const size = new ResizeObserver(look);
    size.observe(page);
    page.addEventListener("scroll", look, { passive: true });
    return () => { size.disconnect(); page.removeEventListener("scroll", look); };
  }, []);

  // What stands over the rows came or went: another part of them is in the window.
  useLayoutEffect(look);

  const cells = (row: number): HTMLElement[] => Array.from(box.current?.querySelectorAll<HTMLElement>(`[data-index="${row}"] [data-focus]`) ?? []);
  const land = (): void => {
    const to = wanted.current, all = to ? cells(to.row) : [];
    if (!to || all.length === 0) return;
    wanted.current = null;
    all[Math.min(to.column, all.length - 1)]?.focus({ preventScroll: true });
  };
  useLayoutEffect(land);
  const show = (row: number, fast: boolean) => {
    const page = p.page.current, el = box.current;
    if (!page || !el) return;
    const top = el.offsetTop + row * p.rowHeight, from = page.scrollTop;
    const to = top - AIR < from ? top - AIR : top + p.rowHeight + AIR > from + page.clientHeight ? top + p.rowHeight + AIR - page.clientHeight : from;
    if (to !== from) page.scrollTo({ top: to, behavior: fast || document.documentElement.dataset.motion === "off" ? "auto" : "smooth" });
  };
  const onKeyDown = (e: KeyboardEvent) => {
    const step = e.key === "ArrowDown" ? 1 : e.key === "ArrowUp" ? -1 : 0;
    const on = (e.target as HTMLElement).closest<HTMLElement>("[data-focus]"), row = Number(on?.closest<HTMLElement>("[data-index]")?.dataset.index ?? -1);
    if (!step || !on || row < 0 || row + step < 0) return; // up from the first row: to what stands over it
    e.preventDefault();
    e.stopPropagation();
    if (row + step >= p.rows.length) return;
    wanted.current = { row: row + step, column: Math.max(0, cells(row).indexOf(on)) };
    show(row + step, e.repeat);
    if (cells(row + step).length > 0) land();
    else setWin({ first: row + step - AHEAD, last: row + step + AHEAD });
  };

  const drawn: number[] = [];
  for (let i = Math.max(0, win.first); i <= Math.min(p.rows.length - 1, win.last); i++) drawn.push(i);
  // The row with the focus stays, however far a wheel has gone: the next key goes on from it.
  const kept = focused.current;
  if (kept !== null && kept < p.rows.length && drawn.indexOf(kept) < 0) drawn.push(kept);
  return (
    <div class="poster-page" ref={box} style={{ height: `${p.rows.length * p.rowHeight}px` }} onKeyDown={onKeyDown}
      onFocusIn={(e) => { focused.current = Number((e.target as HTMLElement).closest<HTMLElement>("[data-index]")?.dataset.index ?? 0); }}
      onFocusOut={() => { focused.current = null; }}>
      {drawn.map((i) => (
        <div class="vrow" key={p.idOf(p.rows[i] as T)} data-index={i} style={{ top: `${i * p.rowHeight}px`, height: `${p.rowHeight}px` }}>{p.renderRow(p.rows[i] as T)}</div>
      ))}
    </div>
  );
}
