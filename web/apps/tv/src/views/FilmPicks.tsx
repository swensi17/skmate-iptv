import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { Icon } from "@skmate/ui";
import { catalogOf, collectionsOf, knownPoster, matched, type Collection, type Known } from "../state/collections";
import type { ArtKind, ArtSettings } from "../state/tmdb";
import { pcWords } from "../i18n/pcWords";
import { Poster } from "./VodView";

type Item = Movie | Show;
export interface Picks { rows: Collection[]; known: ReadonlyMap<Item, Known> }
const NONE: Picks = { rows: [], known: new Map() };
/** The rows of the library shown last: they stand at once when it is opened again. */
let last: { of: readonly Item[]; lang: string; picks: Picks } | null = null;

/** The poster of a film the playlist gives none for, once the library was looked through. */
export const foundPoster = (it: Item): string | undefined => knownPoster(last?.picks.known.get(it));

/** The rows [items] give; [steady]: the viewer is already among the posters below, which must not jump. */
export function useFilmPicks(items: readonly Item[] | null, type: ArtKind, s: Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage"> & { filmPicks: boolean }, on: boolean, steady: () => boolean): Picks {
  const [picks, setPicks] = useState<Picks>(NONE);
  const lang = `${s.metadataOn}|${s.tmdbLanguage}|${s.tmdbKey ? 1 : 0}`;
  const want = on && s.filmPicks && items !== null && items.length > 0;
  useLayoutEffect(() => { setPicks(want && last && last.of === items && last.lang === lang ? last.picks : NONE); }, [items, lang, want]);
  useEffect(() => {
    if (!want || !items || (last && last.of === items && last.lang === lang)) return;
    let live = true;
    void (async () => {
      const cat = await catalogOf(type, s);
      if (!live) return;
      const known = cat ? await matched(items, cat) : new Map<Item, Known>();
      if (!live) return;
      const w = pcWords();
      const made = { rows: collectionsOf(items, known, cat?.genres ?? {}, { now: w.picksNow, fresh: w.picksNew, best: w.picksBest, added: w.picksAdded }, Date.now()), known };
      last = { of: items, lang, picks: made };
      if (!steady()) setPicks(made);
    })();
    return () => { live = false; };
  }, [items, type, lang, want]);
  return want ? picks : NONE;
}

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
        {near ? p.row.items.map((it) => {
          const id = `vod-in-${p.row.id}-${it.id}`, k = p.known.get(it), year = it.year ?? k?.year;
          return (
            <button class="poster" key={it.id} data-focus={id} onClick={() => p.onOpen(it.poster || !k?.poster ? it : { ...it, poster: knownPoster(k) }, id)}>
              <span class="poster-frame">
                <Poster src={it.poster ?? knownPoster(k)} name={it.name} logo={(it as { logo?: boolean }).logo} />
                {year ? <span class="poster-year">{year}</span> : null}
              </span>
              <span class="poster-name">{it.name}</span>
            </button>
          );
        }) : null}
      </div>
      {more.left ? <button type="button" class="vod-turn left" tabIndex={-1} aria-label={pcWords().back} onClick={() => turn(-1)}><Icon name="chevron" size={28} /></button> : null}
      {more.right ? <button type="button" class="vod-turn right" tabIndex={-1} aria-label={pcWords().on} onClick={() => turn(1)}><Icon name="chevron" size={28} /></button> : null}
    </section>
  );
}
