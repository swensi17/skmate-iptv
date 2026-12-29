import { nameAndYear } from "../state/filmFacts";
import { RunName } from "./RunName";
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "preact/hooks";
import type { ComponentChildren } from "preact";
import type { Movie, Show } from "@skmate/core";
import { Icon, runGate } from "@skmate/ui";
import { betweenFrames, catalogOf, collectionsOf, knownPoster, matched, type Collection, type Known } from "../state/collections";
import type { ArtKind, ArtSettings } from "../state/tmdb";
import { desktop } from "../state/desktop";
import { t } from "../i18n";
import { Poster } from "./VodView";

type Item = Movie | Show;
export interface Picks { rows: Collection[]; known: ReadonlyMap<Item, Known>; /** The first poster found in each category; null: in any. */ art: ReadonlyMap<string | null, string> }
const NONE: Picks = { rows: [], known: new Map(), art: new Map() };
/** Worked out once with the rows: thousands of films gone through at every opening took a slow TV a tenth of a second. */
function artOf(known: ReadonlyMap<Item, Known>): Map<string | null, string> {
  const by = new Map<string | null, string>();
  known.forEach((k, it) => {
    if (by.has(it.category)) return;
    const art = knownPoster(k);
    if (!art) return;
    by.set(it.category, art);
    if (!by.has(null)) by.set(null, art);
  });
  return by;
}
/** The rows of the libraries shown last, films and series: they stand at once when one is opened again. */
const last: Partial<Record<ArtKind, { of: readonly Item[]; lang: string; picks: Picks }>> = {};
/** A TV draws the posters first; the collections are worked out once it has. */
const SETTLE_MS = 1_200;

/** The poster of a film the playlist gives none for, once the library was looked through. */
export const foundPoster = (it: Item): string | undefined => knownPoster(last.movie?.picks.known.get(it) ?? last.tv?.picks.known.get(it));

/** The rows [items] give; [steady]: the viewer is already among the posters below, which must not jump. */
export function useFilmPicks(items: readonly Item[] | null, type: ArtKind, s: Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage"> & { filmPicks: boolean }, on: boolean, steady: () => boolean): Picks {
  const [made, setMade] = useState(0);
  const lang = `${s.metadataOn}|${s.tmdbLanguage}|${s.tmdbKey ? 1 : 0}|${document.documentElement.lang}`;
  const want = on && s.filmPicks && items !== null && items.length > 0;
  // Read as the list is drawn, not after it: a list that comes back to its place counts the rows over it.
  const picks = useMemo(() => {
    const had = last[type];
    return want && had && had.of === items && had.lang === lang ? had.picks : NONE;
  }, [items, type, lang, want, made]);
  useEffect(() => {
    const had = last[type];
    if (!want || !items || (had && had.of === items && had.lang === lang)) return;
    let live = true, waits: (() => void) | null = null;
    void (async () => {
      if (!desktop()) {
        await new Promise((r) => setTimeout(r, SETTLE_MS));
        if (runGate.isRunning()) await betweenFrames();
        if (!live) return;
      }
      const cat = await catalogOf(type, s);
      if (!live) return;
      const years = new Map<Item, number>();
      const known = await matched(items, cat ?? { at: 0, genres: {}, films: [] }, undefined, years);
      if (!live) return;
      await betweenFrames();
      if (!live) return;
      const rows = collectionsOf(items, known, cat?.genres ?? {}, { now: t("picksNow"), fresh: t("picksNew"), best: t("picksBest"), added: t("picksAdded") }, Date.now(), years);
      last[type] = { of: items, lang, picks: { rows, known, art: artOf(known) } };
      if (!steady()) { setMade((n) => n + 1); return; }
      if (desktop()) return;
      // The viewer is among the posters: the rows come once the focus is back at the tools over them.
      waits = () => { if (steady() || !waits) return; document.removeEventListener("focusin", waits); waits = null; setMade((n) => n + 1); };
      document.addEventListener("focusin", waits);
    })();
    return () => { live = false; if (waits) document.removeEventListener("focusin", waits); };
  }, [items, type, lang, want]);
  return picks;
}

/** One film of a collection, as everywhere else in the library. */
function PickCard(p: { row: Collection; it: Item; known: ReadonlyMap<Item, Known>; onOpen: (it: Item, id: string) => void; seen?: boolean; left?: string }) {
  const it = p.it, id = `vod-in-${p.row.id}-${it.id}`, k = p.known.get(it), n = nameAndYear(it.name, it.year ?? k?.year), seen = p.seen !== false;
  return (
    <button class="poster" data-focus={seen ? id : undefined} disabled={!seen} style={p.left ? { left: p.left } : undefined}
      onClick={() => p.onOpen(it.poster || !k?.poster ? it : { ...it, poster: knownPoster(k) }, id)}>
      <span class="poster-frame">
        <Poster src={it.poster ?? knownPoster(k)} name={it.name} logo={(it as { logo?: boolean }).logo} />
      </span>
      <RunName class="poster-name" text={n.name} />
      {n.year ? <span class="poster-meta">{n.year}</span> : null}
    </button>
  );
}

/** Posters across the screen (VodView's PER_ROW). */
const ACROSS = 8;
/** Where each strip stands: a film opened from it is there again on the way back. */
const stood = new Map<string, number>();

/**
 * One row of more posters than fit, on a TV: only those on the screen and one past each end are drawn, and ▶ ◀ at an end
 * bring in the next. A row of the page's own list, so ▲ ▼ keep the column. Nothing scrolls: the strip slides by itself.
 */
export function TvStrip<T>(p: { id: string; name: string; items: readonly T[]; draw: (it: T, seen: boolean, left: string) => ComponentChildren }) {
  const most = Math.max(0, p.items.length - ACROSS);
  const [at, setAt] = useState(Math.min(most, stood.get(p.id) ?? 0));
  const from = Math.min(most, at);
  const box = useRef<HTMLDivElement>(null), moved = useRef(false);
  /** The place across the screen the focus is to stand on after the strip has moved. */
  const wanted = useRef<number | null>(null);
  const cells = () => Array.from(box.current?.querySelectorAll<HTMLElement>("[data-focus]") ?? []);
  const move = (to: number) => { const next = Math.max(0, Math.min(most, to)); stood.set(p.id, next); moved.current = true; setAt(next); };
  useLayoutEffect(() => {
    if (wanted.current === null) return;
    const el = cells()[wanted.current];
    wanted.current = null;
    el?.focus({ preventScroll: true });
  }, [from]);
  const onKeyDown = (e: KeyboardEvent) => {
    const step = e.key === "ArrowRight" ? 1 : e.key === "ArrowLeft" ? -1 : 0;
    if (!step) return;
    const all = cells(), on = all.indexOf((e.target as HTMLElement).closest<HTMLElement>("[data-focus]") as HTMLElement);
    if (on !== (step > 0 ? all.length - 1 : 0) || from + step < 0 || from + step > most) return;
    e.preventDefault();
    e.stopPropagation();
    wanted.current = on;
    move(from + step);
  };
  // The cards past the ends are for the slide: a strip nobody has moved yet does without.
  const beyond = moved.current ? 1 : 0;
  const drawn: number[] = [];
  for (let i = Math.max(0, from - beyond); i <= Math.min(p.items.length - 1, from + ACROSS - 1 + beyond); i++) drawn.push(i);
  return (
    <div class="tv-strip" ref={box} onKeyDown={onKeyDown}>
      <div class="setting-title">{p.name}</div>
      <div class="tv-strip-box">
        <div class="tv-strip-in" style={{ transform: `translateX(${-12.5 * from}%) translateX(${-from}px)` }}>
          {drawn.map((i) => p.draw(p.items[i] as T, i >= from && i < from + ACROSS, `calc(${12.5 * i}% + ${i}px)`))}
        </div>
      </div>
      {/* For a pointer: a remote's ▶ goes on by itself. */}
      {from > 0 ? <button type="button" class="vod-turn left" tabIndex={-1} aria-label={p.name} onClick={() => move(from - ACROSS)}><Icon name="chevron" size={28} /></button> : null}
      {from < most ? <button type="button" class="vod-turn right" tabIndex={-1} aria-label={p.name} onClick={() => move(from + ACROSS)}><Icon name="chevron" size={28} /></button> : null}
    </div>
  );
}

/** A collection as a row of the TV's list. */
export const TvPickRow = (p: { kind: string; row: Collection; known: ReadonlyMap<Item, Known>; onOpen: (it: Item, id: string) => void }) => (
  <TvStrip id={`${p.kind}|${p.row.id}`} name={p.row.name} items={p.row.items}
    draw={(it, seen, left) => <PickCard key={it.id} row={p.row} it={it} known={p.known} onOpen={p.onOpen} seen={seen} left={left} />} />
);

/** One row of posters: ◀ ▶ go along it, the mouse has a key at each end. Its posters are drawn once it is near the window. */
export function PickRow(p: { row: Collection; known: ReadonlyMap<Item, Known>; onOpen: (it: Item, id: string) => void; near?: boolean }) {
  const box = useRef<HTMLDivElement>(null), strip = useRef<HTMLDivElement>(null);
  const [near, setNear] = useState(!!p.near);
  const [more, setMore] = useState({ left: false, right: false });
  useEffect(() => {
    const el = box.current;
    if (!el || near) return;
    const seen = new IntersectionObserver((e) => { if (e.some((x) => x.isIntersecting)) setNear(true); }, { root: el.closest(".screen"), rootMargin: "900px 0px" });
    seen.observe(el);
    return () => seen.disconnect();
  }, [near]);
  const look = () => {
    const el = strip.current;
    if (!el) return;
    const left = el.scrollLeft > 4, right = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setMore((m) => (m.left === left && m.right === right ? m : { left, right }));
  };
  useLayoutEffect(look, [near, p.row]);
  const turn = (by: number) => strip.current?.scrollBy({ left: by * strip.current.clientWidth, behavior: "smooth" });
  const onFocusIn = (e: FocusEvent) => {
    const el = strip.current, on = (e.target as HTMLElement).closest<HTMLElement>(".poster");
    if (!el || !on) return;
    const from = on.offsetLeft, to = from + on.offsetWidth;
    if (from < el.scrollLeft) el.scrollTo({ left: from, behavior: "smooth" });
    else if (to > el.scrollLeft + el.clientWidth) el.scrollTo({ left: to - el.clientWidth, behavior: "smooth" });
  };
  return (
    <section class="vod-pick" ref={box} onFocusIn={onFocusIn}>
      <div class="setting-title">{p.row.name}</div>
      <div class="vod-strip" ref={strip} onScroll={look}>
        {near ? p.row.items.map((it) => <PickCard key={it.id} row={p.row} it={it} known={p.known} onOpen={p.onOpen} />) : null}
      </div>
      {more.left ? <button type="button" class="vod-turn left" tabIndex={-1} aria-label={p.row.name} onClick={() => turn(-1)}><Icon name="chevron" size={28} /></button> : null}
      {more.right ? <button type="button" class="vod-turn right" tabIndex={-1} aria-label={p.row.name} onClick={() => turn(1)}><Icon name="chevron" size={28} /></button> : null}
    </section>
  );
}
