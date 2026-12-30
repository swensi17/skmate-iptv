import { RunName } from "./RunName";
import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { Icon } from "@skmate/ui";
import { t } from "../i18n";
import type { FactsSettings } from "../state/filmFacts";
import { filmsOfActor, moreOf, type Found, type MoreRow } from "../state/filmMore";
import { lengthOf, type KinoItem } from "../state/kino";
import type { VodKind, VodSource } from "../state/library";
import { foundPoster } from "./FilmPicks";
import { pointing } from "./pressed";
import { Poster } from "./VodView";

/** As far as the page's own margin (film.css, .film-strip). */
const SIDE = 84;
type Open = (item: Movie | Show, kind: VodKind) => void;

/** One row of posters of a film's page: the remote goes along it, a finger slides it, a mouse has a key at each end. */
export function FilmRow(p: { id: string; name: string; items: readonly Found[]; onOpen: Open; /** Opened by a press: brought into view whole. */ show?: boolean; /** Videos: lying stills with their length. */ wide?: boolean }) {
  const box = useRef<HTMLElement>(null);
  // The posters of a row far below wait: asked for with the page, they went before the faces the viewer looks at.
  const [near, setNear] = useState(!!p.show || typeof IntersectionObserver !== "function");
  useEffect(() => {
    const el = box.current;
    if (near || !el) return;
    const seen = new IntersectionObserver((e) => { if (e.some((x) => x.isIntersecting)) setNear(true); }, { root: el.closest(".film-scroll"), rootMargin: "200px 0px" });
    seen.observe(el);
    return () => seen.disconnect();
  }, [near]);
  useEffect(() => { if (p.show) box.current?.scrollIntoView({ block: "nearest" }); }, []);
  const strip = useRef<HTMLDivElement>(null);
  const [more, setMore] = useState({ left: false, right: false });
  const look = () => {
    const el = strip.current;
    if (!el) return;
    const left = el.scrollLeft > 4, right = el.scrollLeft + el.clientWidth < el.scrollWidth - 4;
    setMore((m) => (m.left === left && m.right === right ? m : { left, right }));
  };
  useLayoutEffect(look, [p.items]);
  const onFocusIn = (e: FocusEvent) => {
    const el = strip.current, on = (e.target as HTMLElement).closest<HTMLElement>(".film-card");
    if (!el || !on || pointing()) return;
    // The card in focus stands within the page, not at the edge of the screen the row runs to.
    const from = on.offsetLeft - SIDE, to = on.offsetLeft + on.offsetWidth + SIDE;
    if (from < el.scrollLeft) el.scrollLeft = from;
    else if (to > el.scrollLeft + el.clientWidth) el.scrollLeft = to - el.clientWidth;
  };
  const turn = (by: number) => { const el = strip.current; if (el) el.scrollLeft += by * el.clientWidth; };
  return (
    <section class="film-more" ref={box}>
      <h3 class="film-h">{p.name}</h3>
      <div class={`film-strip${p.wide ? " wide" : ""}`} ref={strip} onScroll={look} onFocusIn={onFocusIn}>
        {p.items.map((f) => {
          const art = f.item.poster ?? foundPoster(f.item), length = p.wide ? (f.item as Partial<KinoItem>).kino?.t : undefined;
          return (<button type="button" class="film-card" key={`${f.kind}${f.item.id}`} data-focus={`fm-${p.id}-${f.kind}-${f.item.id}`} onClick={() => p.onOpen(art && !f.item.poster ? { ...f.item, poster: art } : f.item, f.kind)}>
            {near ? <Poster src={art} name={f.item.name} /> : <span class="poster-img" />}
            {length ? <span class="film-time">{lengthOf(length)}</span> : null}
            <RunName class="film-card-name" text={f.item.name} />
          </button>);
        })}
      </div>
      {more.left ? <button type="button" class="vod-turn left" tabIndex={-1} aria-label={p.name} onClick={() => turn(-1)}><Icon name="chevron" size={28} /></button> : null}
      {more.right ? <button type="button" class="vod-turn right" tabIndex={-1} aria-label={p.name} onClick={() => turn(1)}><Icon name="chevron" size={28} /></button> : null}
    </section>
  );
}

type Of = { item: Movie | Show; kind: VodKind; source: VodSource; settings: FactsSettings; onOpen: Open };

/** What the pressed actor plays in, under the faces. */
export function ActorFilms(p: Of & { person: { id: number; name: string } }) {
  const [got, setGot] = useState<{ of: number; list: Found[] } | null>(null);
  useEffect(() => {
    let live = true;
    void filmsOfActor(p.person.id, p.item, p.kind, p.source, p.settings).catch(() => []).then((list) => { if (live) setGot({ of: p.person.id, list }); });
    return () => { live = false; };
  }, [p.person.id, p.item.id, p.source]);
  if (!got || got.of !== p.person.id) return <div class="film-none" role="status">{t("playlistLoading")}</div>;
  if (got.list.length === 0) return <div class="film-none" role="status">{t("filmActorNone", { name: p.person.name })}</div>;
  return <FilmRow id="actor" key={p.person.id} name={p.person.name} items={got.list} onOpen={p.onOpen} show />;
}

/** The other parts, films like it and the rest of its category. [tmdb]: undefined while it is not known which film it is. */
export function FilmMore(p: Of & { tmdb: number | null | undefined; on: boolean }) {
  const [rows, setRows] = useState<MoreRow[]>([]);
  useEffect(() => {
    if (!p.on || p.tmdb === undefined) return;
    let live = true;
    void moreOf(p.tmdb, p.item, p.kind, p.source, p.settings).catch(() => []).then((r) => { if (live) setRows(r); });
    return () => { live = false; };
  }, [p.on, p.tmdb, p.item.id, p.source]);
  return <>{rows.map((r) => <FilmRow key={r.id} id={r.id} name={r.name ?? t(r.id === "parts" ? "filmParts" : "filmLike")} items={r.items} onOpen={p.onOpen} />)}</>;
}
