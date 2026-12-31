import type { ComponentChildren } from "preact";
import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import { logoGate } from "./logoGate";
import { runGate } from "./runGate";
import { supportsPreventScroll } from "./legacy";
import { createPager, getChNavConfig, pagingDirection } from "./chNav";
import { flingStep } from "./touch";
import { centerTop, clampIndex, follows, keepInside, pastEnd, revealTop, visibleWindow, wheelTop } from "./virtual";

/** A list that has stood still for so long gives its layer back. */
const LAYER_REST_MS = 1000;

export interface VirtualListProps<T> {
  items: readonly T[];
  rowHeight: number;
  height: number;
  /** Stable key and `data-focus` id of a row. */
  idOf: (item: T, index: number) => string;
  renderRow: (item: T, index: number) => ComponentChildren;
  /** Row to show first (and to focus when [autofocus] is set). */
  initialIndex?: number;
  autofocus?: boolean;
  /** Not used any more: CH+/CH- and rewind/forward page by Settings > Remote buttons (chNav.ts), as on Android. */
  pageSize?: number;
  /** A row with nothing to focus (a heading): Up and Down step over it. */
  skip?: (item: T) => boolean;
  /** The whole [height] is shown, the last row cut at the bottom edge (it says there is more below); else whole rows only. */
  peek?: boolean;
  /** false: the paging keys do nothing here (Android's player channel panel is not wired to them). Default true. */
  paging?: boolean;
  /** false: a held paging key pages like a short press instead of jumping to the first / last row (the "All" list). */
  endJump?: boolean;
  /** ▼ on the last row lands on the first, ▲ on the first on the last (a single press; a held key stops at the end). */
  wrap?: boolean;
  /** Buttons stand over the list: ▲ on the first row leaves it for them, and only a held ▲ goes round (see pastEnd). */
  above?: boolean;
  /** Rows of room kept ahead of the focused row while scrolling (Android's edgeScrollSpec keeps 1). Default 0. */
  room?: number;
  /** Rows of several items (a grid): ▲ ▼ land on the same column of the next row, the nearest when it is shorter. */
  columns?: boolean;
  /** A phone or tablet: past a screen and a half down, a round "to the top" button (its label) glides the list back up. */
  toTop?: string;
}

/**
 * A list of thousands of rows drawn as a handful. The rows themselves slide (never one huge layer: a TV's GPU cannot hold a 260 000 px tall texture). Focus moves between the rendered rows by the global
 * D-pad handler; this component scrolls to keep the focused row in view and pages by [pageSize].
 */
export function VirtualList<T>(p: VirtualListProps<T>) {
  // Whole rows only: a row cut by the bottom edge (or a sliver of one at the top) never shows, whatever room the screen gives.
  const viewH = p.peek ? Math.max(p.rowHeight, p.height) : Math.max(p.rowHeight, Math.floor(p.height / p.rowHeight + 1e-6) * p.rowHeight);
  // A pixel less where there is more below: on a scaled stage the edge falls between pixels, and a line of the next row showed.
  const shownH = !p.peek && p.items.length * p.rowHeight > viewH ? viewH - 1 : viewH;
  const [rawTop, setTop] = useState(() => centerTop(p.initialIndex ?? 0, p.rowHeight, viewH, p.items.length));
  const top = keepInside(rawTop, p.rowHeight, viewH, p.items.length);
  useEffect(() => { if (rawTop !== top && p.items.length > 0) setTop(top); }, [rawTop, top]);
  const [wanted, setWanted] = useState<number | null>(p.autofocus ? p.initialIndex ?? 0 : null);
  const box = useRef<HTMLDivElement>(null);
  const inner = useRef<HTMLDivElement>(null);
  /** The row a page jump is heading to: a second press before the first lands continues from there. */
  const heading = useRef<number | null>(null);
  /** The row that has the focus. Drawn even when a wheel has slid it away: with it gone, the next key began from the top. */
  const focused = useRef<number | null>(null);
  /** The column ▲ ▼ keep in a grid. */
  const column = useRef(0);
  const topRef = useRef(top);
  topRef.current = top;
  /** Steps that come faster than the slide takes (a held key) snap: a slide restarted every 45 ms makes the rows wobble. */
  const lastStep = useRef(0);
  const snap = useRef(false);
  const stepped = (held = false) => { const t = Date.now(); snap.current = follows(held, t - lastStep.current); lastStep.current = t; };
  const win = visibleWindow(top, viewH, p.rowHeight, p.items.length);
  const pager = useRef(createPager());

  /** Focuses row [index] if it is drawn; false when it is not (yet). */
  const focusRow = (index: number): boolean => {
    const el = box.current?.querySelector<HTMLElement>(`[data-index="${index}"]`);
    if (!el) return false;
    const items = el.querySelectorAll<HTMLElement>("[data-focus]");
    const target = p.columns ? items[Math.min(column.current, items.length - 1)] : items[0];
    // The list places the row itself (its slide): the browser need not work out a scroll of its own for the focus.
    // An engine without the option focuses as before.
    if (target) { if (supportsPreventScroll()) target.focus({ preventScroll: true }); else target.focus(); }
    return target !== undefined && document.activeElement === target;
  };

  // A page jump asks for a row that may not be drawn yet: scroll first, focus once it exists.
  useEffect(() => {
    if (wanted === null) return;
    const item = p.items[wanted];
    if (item === undefined) { heading.current = null; setWanted(null); return; }
    if (box.current?.querySelector(`[data-index="${wanted}"]`)) {
      focusRow(wanted);
      setWanted(null); if (heading.current === wanted) heading.current = null;
    }
    else setTop((t) => revealTop(t, wanted, p.rowHeight, viewH, p.items.length, p.room));
  }, [wanted, win.first, win.last, p.items]);

  const onFocusIn = (e: FocusEvent) => {
    const row = (e.target as HTMLElement).closest<HTMLElement>("[data-index]");
    if (!row) return;
    logoGate.busy();
    if (heading.current === null) stepped(); // a focus the keys caused was counted with the key
    const index = Number(row.dataset.index);
    focused.current = index;
    setTop((t) => revealTop(t, index, p.rowHeight, viewH, p.items.length, p.room));
  };

  const onKeyDown = (e: KeyboardEvent) => {
    const step = e.key === "ArrowDown" ? 1 : e.key === "ArrowUp" ? -1 : 0;
    // CH+/CH- and rewind/fast-forward: swallowed here, the page happens when the key comes up (ChNavPaging.kt).
    if (step === 0) {
      if (p.paging !== false && pagingDirection(e) !== 0 && getChNavConfig().enabled && pager.current.down(e)) { e.preventDefault(); e.stopPropagation(); }
      return;
    }
    const current = (document.activeElement as HTMLElement | null)?.closest<HTMLElement>("[data-index]");
    if (!current) return;
    const from = heading.current ?? Number(current.dataset.index);
    if (p.columns && heading.current === null) {
      const own = Array.from(current.querySelectorAll<HTMLElement>("[data-focus]"));
      const at = own.indexOf((document.activeElement as HTMLElement).closest<HTMLElement>("[data-focus]") as HTMLElement);
      if (at >= 0) column.current = at;
    }
    // Up and Down walk this list row by row, however fast they come: the row to land on may not be drawn yet, and the
    // geometry of the screen would then pick something beside the list. Only past the first or last row do they leave it.
    const past = from + step < 0 || from + step > p.items.length - 1;
    const end = past ? pastEnd(from, step, p.items.length, { held: e.repeat, wrap: !!p.wrap, above: !!p.above, chosen: true }) : null;
    if (end === "leave") return;
    e.preventDefault();
    e.stopPropagation();
    if (end === "stay") return;
    let to = end !== null ? end : clampIndex(from, step, p.items.length);
    // A heading is stepped over; one at the very end of the list leaves the focus where it was.
    while (p.skip && p.items[to] !== undefined && p.skip(p.items[to] as T)) {
      const next = to + step;
      if (next < 0 || next > p.items.length - 1) return;
      to = next;
    }
    heading.current = to;
    logoGate.busy();
    stepped(e.repeat);
    // Hammered as fast as a held key (a held one is seen in dpad.ts): the logos of the rows coming into view wait too.
    if (snap.current) runGate.step();
    // The next row is nearly always drawn already (rows of room around the screen): it gets the focus in this very
    // task and the list draws once, for its scroll. Before, the press drew the list, waited a frame, focused, and drew
    // it again: two renders and a frame per step, the most of a step's time on an old TV.
    if (focusRow(to)) { heading.current = null; return; }
    setWanted(to);
  };
  const onKeyUp = (e: KeyboardEvent) => {
    if (p.paging === false || pagingDirection(e) === 0) return;
    const current = (document.activeElement as HTMLElement | null)?.closest<HTMLElement>("[data-index]");
    const from = heading.current ?? (current ? Number(current.dataset.index) : -1);
    const r = pager.current.up(e, from, p.items.length - 1, p.endJump !== false);
    if (!r.handled) return;
    e.preventDefault();
    e.stopPropagation();
    if (r.to !== null && from >= 0) { heading.current = r.to; setWanted(r.to); }
  };

  // A wheel (or a touchpad) slides the list under the pointer; focus stays where it was until the pointer moves.
  const wheel = useRef({ at: 0, top: 0 });
  const onWheel = (e: WheelEvent) => {
    e.preventDefault();
    logoGate.busy();
    const w = wheel.current;
    const next = wheelTop(w.top === topRef.current ? w.at : topRef.current, e.deltaY, p.rowHeight, viewH, p.items.length);
    wheel.current = next;
    topRef.current = next.top;
    setTop(next.top);
  };


  // A finger drags the list and lets it glide on (touch-action: pan-x in ui.css leaves vertical moves to us). Only `top`
  // changes, so the rows just slide; the click that ends a drag is swallowed so a scroll does not open a channel.
  const drag = useRef({ on: false, moved: false, y: 0, startY: 0, t: 0, v: 0, frame: 0, quiet: 0 });
  const maxTop = () => Math.max(0, p.items.length * p.rowHeight - viewH);
  const stopFling = () => { if (drag.current.frame) { cancelAnimationFrame(drag.current.frame); drag.current.frame = 0; box.current?.classList.remove("drag"); } };
  const onTouchStart = (e: TouchEvent) => {
    stopFling();
    const d = drag.current, y = e.touches[0]?.clientY ?? 0;
    d.on = e.touches.length === 1; d.moved = false; d.y = y; d.startY = y; d.t = Date.now(); d.v = 0;
  };
  const onTouchMove = (e: TouchEvent) => {
    const d = drag.current;
    if (!d.on) return;
    const y = e.touches[0]?.clientY ?? d.y, now = Date.now();
    if (!d.moved) {
      if (Math.abs(y - d.startY) < 8) return;
      d.moved = true;
      box.current?.classList.add("drag");
    }
    logoGate.busy();
    const dt = Math.max(1, now - d.t);
    const dy = d.y - y; // positive: the finger goes up, the list moves up
    d.v = d.v * 0.6 + (dy / dt) * 0.4; // px/ms, smoothed
    d.y = y; d.t = now;
    const next = Math.max(0, Math.min(topRef.current + dy, maxTop()));
    topRef.current = next; setTop(next);
  };
  const onTouchEnd = () => {
    const d = drag.current;
    if (!d.on) return;
    d.on = false;
    if (!d.moved) return;
    d.quiet = Date.now() + 350;
    let last = Date.now();
    const glide = () => {
      const now = Date.now(), step = flingStep(d.v, now - last);
      last = now; d.v = step.v;
      const next = Math.max(0, Math.min(topRef.current + step.dist, maxTop()));
      logoGate.busy();
      const stuck = next === topRef.current;
      topRef.current = next; setTop(next);
      d.frame = Math.abs(d.v) > 0.02 && !stuck ? requestAnimationFrame(glide) : 0;
      if (!d.frame) box.current?.classList.remove("drag");
    };
    d.frame = requestAnimationFrame(glide);
  };
  const onClickCapture = (e: MouseEvent) => {
    if (Date.now() < drag.current.quiet) { e.preventDefault(); e.stopPropagation(); }
  };
  useEffect(() => stopFling, []);
  // "To the top": a jump to a screen and a half above the start, then a short ease-out glide (≈ 260 ms), so the rows in
  // between are never drawn and the tap answers at once; the first row then has the focus.
  const glideTop = () => {
    stopFling();
    upRef.current = { last: 0, up: 0, gliding: true };
    setShowTop(false);
    const from = Math.min(topRef.current, Math.round(viewH * 1.5)), start = Date.now(), ms = 260;
    const step = () => {
      const k = Math.min(1, (Date.now() - start) / ms), ease = 1 - Math.pow(1 - k, 3);
      const next = Math.round(from * (1 - ease));
      topRef.current = next; setTop(next); logoGate.busy();
      if (k < 1) drag.current.frame = requestAnimationFrame(step);
      else {
        drag.current.frame = 0; upRef.current.gliding = false; box.current?.classList.remove("drag");
        setTimeout(() => box.current?.querySelector<HTMLElement>('[data-index="0"] [data-focus]')?.focus({ preventScroll: true }), 0);
      }
    };
    box.current?.classList.add("drag");
    drag.current.frame = requestAnimationFrame(step);
  };
  // The button shows only on the way back up: a pull of 40 px towards the start (far enough from it) brings it in, any
  // move down or the first screens hide it, as in phone apps.
  const [showTop, setShowTop] = useState(false);
  const upRef = useRef({ last: top, up: 0, gliding: false });
  useEffect(() => {
    if (!p.toTop) return;
    const u = upRef.current, dy = top - u.last;
    u.last = top;
    if (u.gliding) return;
    if (top < viewH) { u.up = 0; setShowTop(false); return; }
    if (dy > 0) { u.up = 0; setShowTop(false); }
    else if (dy < 0) { u.up -= dy; if (u.up >= 40) setShowTop(true); }
  }, [top]);

  // A layer of its own only while the list moves, and a moment longer: made and dropped at each step, it would be painted twice.
  const still = useRef(true);
  useLayoutEffect(() => {
    const el = inner.current;
    if (still.current) { still.current = false; return; } // just drawn, not moved
    if (!el) return;
    el.style.willChange = "transform";
    const id = setTimeout(() => { el.style.willChange = ""; }, LAYER_REST_MS);
    return () => clearTimeout(id);
  }, [top]);

  const rows: ComponentChildren[] = [];
  const drawn: number[] = [];
  for (let i = win.first; i <= win.last; i++) drawn.push(i);
  const kept = focused.current;
  if (kept !== null && kept < p.items.length) { if (kept < win.first) drawn.unshift(kept); else if (kept > win.last) drawn.push(kept); }
  for (const i of drawn) {
    const item = p.items[i] as T;
    rows.push(
      <div class="vrow" key={p.idOf(item, i)} data-index={i} style={{ height: `${p.rowHeight}px`, transform: `translateY(${i * p.rowHeight}px)` }}>
        {p.renderRow(item, i)}
      </div>,
    );
  }

  return (
    <div class="vlist" ref={box} style={{ height: `${shownH}px` }} onFocusIn={onFocusIn} onFocusOut={() => { focused.current = null; }} onKeyDown={onKeyDown} onKeyUp={onKeyUp} onWheel={onWheel}
      onTouchStart={onTouchStart} onTouchMove={onTouchMove} onTouchEnd={onTouchEnd} onTouchCancel={onTouchEnd} onClickCapture={onClickCapture}>
      <div class="vinner" ref={inner} style={{ transform: `translateY(${-top}px)`, ...(snap.current ? { transition: "none" } : {}) }}>{rows}</div>
      {p.toTop ? (
        <button type="button" class={`vlist-top${showTop ? " on" : ""}`} aria-label={p.toTop} tabIndex={-1} onClick={glideTop}>
          <svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="M12 5l-7 7 1.4 1.4L11 8.8V20h2V8.8l4.6 4.6L19 12z" fill="currentColor" /></svg>
        </button>
      ) : null}
    </div>
  );
}
