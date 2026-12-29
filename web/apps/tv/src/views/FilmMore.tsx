import { useEffect, useLayoutEffect, useRef, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { Icon } from "@skmate/ui";
import { t } from "../i18n";
import type { FactsSettings } from "../state/filmFacts";
import { filmsOfActor, moreOf, type Found, type MoreRow } from "../state/filmMore";
import type { VodKind, VodSource } from "../state/library";
import { Poster } from "./VodView";

type Open = (item: Movie | Show, kind: VodKind) => void;

/** One row of posters of a film's page: the remote goes along it, a finger slides it, a mouse has a key at each end. */
export function FilmRow(p: { id: string; name: string; items: readonly Found[]; onOpen: Open }) {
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
    if (!el || !on) return;
    const from = on.offsetLeft, to = from + on.offsetWidth;
    if (from < el.scrollLeft) el.scrollLeft = from;
    else if (to > el.scrollLeft + el.clientWidth) el.scrollLeft = to - el.clientWidth;
  };
  const turn = (by: number) => { const el = strip.current; if (el) el.scrollLeft += by * el.clientWidth; };
  return (
    <section class="film-more">
      <h3 class="film-h">{p.name}</h3>
      <div class="film-strip" ref={strip} onScroll={look} onFocusIn={onFocusIn}>
        {p.items.map((f) => (
          <button type="button" class="film-card" key={`${f.kind}${f.item.id}`} data-focus={`fm-${p.id}-${f.kind}-${f.item.id}`} onClick={() => p.onOpen(f.item, f.kind)}>
            <Poster src={f.item.poster} name={f.item.name} />
            <span class="film-card-name">{f.item.name}</span>
          </button>
        ))}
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
  return <FilmRow id="actor" key={p.person.id} name={p.person.name} items={got.list} onOpen={p.onOpen} />;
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
