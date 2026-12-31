import type { ComponentChildren } from "preact";
import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import type { RefObject } from "preact";
import { seenRows } from "../state/seenRows";

/** How many cards stand beside each other and how high a row is, by the look and the width of the page. */
const sizes = new Map<string, { cols: number; row: number }>();
const FIRST = 48;

/**
 * Cards in rows, of which only those near the window are made: a channel of three thousand videos is as light as one
 * of fifty, and its scroll has its whole length from the start.
 */
export function KinoGrid<T>(p: { items: readonly T[]; wide: boolean; page: RefObject<HTMLDivElement>; /** Where the page is about to stand, before it does. */ top: number; card: (it: T) => ComponentChildren }) {
  const box = useRef<HTMLDivElement>(null), head = useRef<HTMLDivElement>(null);
  const name = () => `${p.wide ? "w" : "v"}${document.documentElement.dataset.layout ?? ""}${p.page.current?.clientWidth ?? 0}`;
  const [size, setSize] = useState<{ cols: number; row: number } | null>(() => sizes.get(name()) ?? null);
  /** Where the page stands. The cards are drawn anew only when other rows are to be made, not at every step of the scroll. */
  const at = useRef(p.top), made = useRef<{ from: number; to: number } | null>(null), [, draw] = useState(0);
  const measure = () => {
    const cards = box.current ? Array.from(box.current.children) as HTMLElement[] : [], first = cards[0];
    if (!first) return;
    const next = cards.findIndex((x) => x.offsetTop > first.offsetTop + 4);
    if (next < 1) return;
    const now = { cols: next, row: (cards[next] as HTMLElement).offsetTop - first.offsetTop };
    sizes.set(name(), now);
    setSize((was) => (was && was.cols === now.cols && Math.abs(was.row - now.row) < 1 ? was : now));
  };
  useLayoutEffect(measure);
  useEffect(() => {
    const el = p.page.current;
    if (!el) return;
    const look = () => { at.current = el.scrollTop; const x = view.current(); if (x && (x.from !== made.current?.from || x.to !== made.current?.to)) draw((n) => n + 1); }, wide = () => { setSize(sizes.get(name()) ?? null); setTimeout(measure, 0); };
    look();
    el.addEventListener("scroll", look, { passive: true });
    window.addEventListener("resize", wide);
    return () => { el.removeEventListener("scroll", look); window.removeEventListener("resize", wide); };
  }, []);
  const view = useRef<() => ReturnType<typeof seenRows> | null>(() => null);
  view.current = () => (size ? seenRows(at.current - (head.current?.offsetTop ?? 0), p.page.current?.clientHeight || 900, size.row, Math.ceil(p.items.length / size.cols)) : null);
  const now = view.current();
  made.current = now;
  const from = now && size ? now.from * size.cols : 0, to = now && size ? now.to * size.cols : FIRST;
  return (
    <>
      <div ref={head} style={{ height: now && size ? now.from * size.row : 0 }} />
      <div class={`kn-grid${p.wide ? " wide" : ""}`} ref={box}>{p.items.slice(from, to).map(p.card)}</div>
      <div style={{ height: now && size ? Math.max(0, now.all - now.to) * size.row : 0 }} />
    </>
  );
}
