import type { ComponentChildren } from "preact";
import { useEffect, useMemo, useRef, useState } from "preact/hooks";
import { canResume, isWatched, seasonsOf, type Episode, type Movie, type Show } from "@skmate/core";
import { focusFirst, Icon, useLayout, useReturnFocus, type IconName } from "@skmate/ui";
import { t } from "../i18n";
import { askedTitles, countryName, dollars, longDate, photoUrl, posterUrl, useFilmFacts, type FactsSettings, type FilmFacts } from "../state/filmFacts";
import { isLite } from "../platform/look";
import { knownHere } from "../state/kino";
import type { VodSource } from "../state/library";
import type { Progress } from "../state/progress";
import { monogram } from "../text";
import type { Settings } from "../state/settings";
import { trailerButton, trailerHere } from "../state/filmExtras";
import { FilmTrailer } from "./FilmTrailer";
import { TransportIcon } from "./TransportIcon";
import { pointing } from "./pressed";
import { ActorFilms, FilmMore, FilmRow } from "./FilmMore";
import { isClip, kindOf } from "../state/kino";
import { useTubeClosed } from "../state/rutube";
import { useClipFacts, viewsText } from "../state/clipFacts";
import { kinoWords } from "./kinoWords";
import { useGatedImage } from "./gatedImage";
import { clockOf } from "./VodPlayer";
import { Poster } from "./VodView";
import { Ticks } from "./Spinner";
import { episodeLabel } from "./episodeLabel";
import "./screens.css";
import "./film.css";

/** Longer than this, the text of a video does not fit the first screen and stands below it whole. */
const BRIEF = 230;
const seasonName = (s: number): string => (s === 0 ? t("vodSpecials") : t("vodSeason", { n: s }));

/** The first episode not watched to the end; all of them watched: the first one. */
export function upNext(list: readonly Episode[], progressOf: (id: string) => Pick<Progress, "positionMs" | "durationMs"> | undefined): Episode | undefined {
  return list.find((e) => { const g = progressOf(e.id); return !g || !isWatched(g.positionMs, g.durationMs); }) ?? list[0];
}

/** A long season opens on the episodes around the one to watch; the rest are drawn only when asked for. */
const EPISODES = 8;
export function episodesAround(list: readonly Episode[], id: string | undefined): Episode[] {
  if (list.length <= EPISODES + 2) return list.slice();
  const at = Math.max(0, list.findIndex((e) => e.id === id));
  const from = Math.max(0, Math.min(at - 1, list.length - EPISODES));
  return list.slice(from, from + EPISODES);
}

/** "Дюна (2021)" under a line that already says 2021. */
const nameOnly = (name: string, year: number | null): string => (year ? name.replace(new RegExp(`\\s*[(\\[]\\s*${year}[^)\\]]*[)\\]]\\s*$`), "") || name : name);
const lengthOf = (min: number): string => (min < 60 ? t("filmMinutes", { m: min }) : min % 60 === 0 ? t("filmHours", { h: min / 60 }) : t("filmHoursMinutes", { h: Math.floor(min / 60), m: min % 60 }));
const STATE = { released: "filmReleased", soon: "filmSoon", canceled: "filmCanceled", returning: "filmReturning", ended: "filmEnded" } as const;

/** A square button of the row under the title: a mark alone, its words for the reader and on a long look. */
function IconButton(p: { id: string; icon: IconName | "restart"; label: string; on: boolean; onClick: () => void }) {
  return (
    <button type="button" class={`film-btn film-mark${p.icon === "favorite" ? " whole" : ""}${p.on ? " on" : ""}`} data-focus={p.id} aria-label={p.label} title={p.label} aria-pressed={p.on} onClick={p.onClick}>
      {p.icon === "restart" ? <TransportIcon name="restart" /> : <Icon name={p.icon === "favorite" && p.on ? "favorite_fill" : p.icon} size={30} />}
    </button>
  );
}

function Person({ name, photo, id, on, onClick }: { name: string; photo: string | null; id: string; on: boolean; onClick?: (() => void) | undefined }) {
  const src = photo ? photoUrl(photo) : undefined;
  const pic = useGatedImage(src, true);
  const body = (
    <>
      <span class="film-face">
        {src && pic.ready && !pic.failed ? <img src={pic.from} alt="" decoding="async" onLoad={() => pic.finish(true)} onError={() => pic.finish(false)} />
          : !src || pic.failed ? <span aria-hidden="true">{monogram(name)}</span> : null}
      </span>
      <span class="film-person-name">{name}</span>
    </>
  );
  return onClick ? <button type="button" class={`film-person${on ? " on" : ""}`} data-focus={id} aria-expanded={on} onClick={onClick}>{body}</button> : <div class="film-person">{body}</div>;
}

type List = "genres" | "makers" | "tags";

/** When it came out, what it cost, where it was made. A tablet has them beside the poster, the rest under the text. */
function Cells({ facts, top }: { facts: FilmFacts | null; top?: boolean }) {
  const lang = document.documentElement.lang || "en";
  const cells: Array<[string, string]> = [];
  if (facts?.released) cells.push([t("filmRelease"), longDate(facts.released, lang)]);
  if (facts?.budget) cells.push([t("filmBudget"), dollars(facts.budget, lang)]);
  if (facts && facts.countries.length > 0) cells.push([t("filmCountries"), facts.countries.map((c) => countryName(c, lang)).join(", ")]);
  if (cells.length === 0) return null;
  return <dl class={`film-cells${top ? " film-cells-top" : ""}`}>{cells.map(([k, v]) => <div key={k}><dt>{k}</dt><dd>{v}</dd></div>)}</dl>;
}

/** Below the first screen: what it is about, the dates and the money, the lists, the cast. */
function About({ facts, plot, compact, photos, films, wait }: {
  /** More is being asked for: its places stand empty but drawn. */
  wait: boolean;
  facts: FilmFacts | null; plot: string | undefined; compact: boolean; photos: boolean;
  /** What an actor plays in; without it (no library at hand) the faces are only looked at. */
  films?: ((person: { id: number; name: string }) => ComponentChildren) | undefined;
}) {
  const [who, setWho] = useState<number | null>(null);
  const [open, setOpen] = useState<List | null>(null);
  const words = useRef<HTMLUListElement>(null), people = useRef<HTMLDivElement>(null);
  /** The cast stands on the first screen already (a tablet, a short text): its faces need no scrolling to load. */
  const [near, setNear] = useState(false);
  useEffect(() => {
    if (near) return;
    const look = () => { const el = people.current; if (el && el.getBoundingClientRect().top < window.innerHeight) setNear(true); };
    look();
    window.addEventListener("resize", look);
    return () => window.removeEventListener("resize", look);
  }, [facts, open, near]);
  useEffect(() => { if (open) words.current?.scrollIntoView({ block: "nearest" }); }, [open]);
  const cells = !!facts && (!!facts.released || !!facts.budget || facts.countries.length > 0);
  const all: Array<[List, string, string[]]> = [["genres", t("filmGenres"), facts?.genres ?? []], ["makers", t("filmMakers"), facts?.makers ?? []], ["tags", t("filmTags"), facts?.tags ?? []]];
  const lists = all.filter(([, , v]) => v.length > 0);
  const shown = lists.filter(([k]) => k === open)[0];
  const cast = facts?.cast ?? [];
  if (!wait && !plot && !cells && lists.length === 0 && cast.length === 0) return null;
  // On a TV the arrows go from one block to the next, so a text to read is a stop as well.
  const stop = (id: string) => (compact ? {} : { "data-focus": id, tabIndex: 0 });
  return (
    <section class={`film-about${plot || lists.length > 0 ? "" : " bare"}`}>
      <h3 class="film-h">{t("filmDetails")}</h3>
      {plot || cells ? (
        <div class="film-read" {...stop("film-read")}>
          {plot ? <p class="film-plot">{plot}</p> : null}
          <Cells facts={facts} />
        </div>
      ) : null}
      {wait ? (
        <div class="film-bones" aria-hidden="true">
          {plot ? null : <div class="film-bones-text"><i /><i /><i /></div>}
          <div class="film-bones-row">{[232, 268, 190].map((w) => <i key={w} style={{ width: `${w}px` }} />)}</div>
          <div class="film-bones-cast">{Array.from({ length: compact ? 5 : 7 }, (_, i) => <span key={i}><i /><i /></span>)}</div>
        </div>
      ) : null}
      {!wait && lists.length > 0 ? (
        <div class="film-lists">
          {lists.map(([k, label, v]) => (
            <button type="button" key={k} class="film-btn film-list" data-focus={`film-${k}`} aria-expanded={open === k} onClick={() => setOpen(open === k ? null : k)}>
              <span>{label}</span><span class="film-count">{v.length}</span>
            </button>
          ))}
        </div>
      ) : null}
      {!wait && shown ? <ul class="film-words" ref={words}>{shown[2].map((w) => <li key={w}>{w}</li>)}</ul> : null}
      {cast.length > 0 ? (
        <>
          <h3 class="film-h">{t("filmCast")}</h3>
          <div class="film-cast" ref={people} {...(films ? {} : stop("film-cast"))}>
            {(compact ? cast : cast.slice(0, 7)).map((c, i) => (
              <Person key={`${i}${c.name}`} id={`film-who-${i}`} name={c.name} photo={photos || near ? c.photo : null} on={who === i}
                onClick={films && c.id !== null ? () => setWho(who === i ? null : i) : undefined} />
            ))}
          </div>
          {films && who !== null && cast[who] && cast[who].id !== null ? films({ id: cast[who].id, name: cast[who].name }) : null}
        </>
      ) : null}
    </section>
  );
}

/**
 * The page of a film or a show: its still behind everything, the poster, the name and what matters before pressing
 * Play; below, the seasons and episodes, then the details. It opens at once with the playlist's own words, and what
 * TMDB adds takes places kept for it: the buttons and the focus never move.
 */
/** The page the trailer was opened from: the remote comes back to its button. */
let seenOf: string | null = null;

export function VodDetails(p: {
  /** Plays the first of the clips that opens, over the whole screen; without it there is no Trailer button. */
  onTrailer?: (name: string, keys: readonly string[]) => void;
  item: Movie | Show;
  kind: "movie" | "series";
  source: Pick<VodSource, "episodes">;
  settings: FactsSettings & Pick<Settings, "filmTrailer" | "motion">;
  progressOf: (id: string) => Pick<Progress, "positionMs" | "durationMs"> | undefined;
  favorite: boolean;
  onFavorite: () => void;
  /** A film marked as watched or not; [minutes]: how long it runs, when that is known. */
  onWatched: (on: boolean, minutes: number | null) => void;
  onPlayMovie: (m: Movie, startMs: number) => void;
  onPlayEpisode: (show: Show, episodes: Episode[], e: Episode, startMs: number) => void;
  onClose: () => void;
  /** The whole library: an actor's films, the other parts and films like it stand under the page, and open from there. */
  library?: { source: VodSource; onOpen: (item: Movie | Show, kind: "movie" | "series") => void } | undefined;
  /** Another film was opened from this page and stands over it: Back comes here again. */
  covered?: boolean;
  /** Opened from the player, over the film that waits there: Play goes back to it, and no trailer runs behind. */
  watching?: { episode: string; resume: () => void } | undefined;
}) {
  const next = (list: readonly Episode[]) => list.filter((e) => e.id === p.watching?.episode)[0] ?? upNext(list, p.progressOf);
  const [episodes, setEpisodes] = useState<Episode[] | null>(null);
  const [failed, setFailed] = useState<string | null>(null);
  const [season, setSeason] = useState<number | null>(null);
  const [whole, setWhole] = useState(false);
  const [round, setRound] = useState(0);
  /** The viewer went below the first screen: the still steps back, the faces of the cast may load. */
  const [low, setLow] = useState(false);
  useEffect(() => {
    if (p.kind !== "series") return;
    let live = true;
    setEpisodes(null); setFailed(null); setSeason(null); setWhole(false);
    p.source.episodes(p.item as Show).then(
      (list) => { if (live) { setEpisodes(list); setSeason(next(list)?.season ?? null); } }, // the season being watched, not the first
      (e: unknown) => { if (live) { setEpisodes([]); setFailed(String(e instanceof Error ? e.message : e)); } },
    );
    return () => { live = false; };
  }, [p.item.id, round]);
  const { compact } = useLayout();
  const root = useReturnFocus();
  const scroller = useRef<HTMLDivElement>(null);
  const opened = useRef("");
  // The rows under the page are looked for once it has stood a moment, or at once when the viewer goes down.
  const [stood, setStood] = useState(false);
  const near = stood || low;
  useEffect(() => { const id = setTimeout(() => setStood(true), 1_500); return () => clearTimeout(id); }, []);
  useEffect(() => {
    // The episodes came while the viewer was at the heart or reading below: the cursor stays where it was put.
    const on = document.activeElement as HTMLElement | null, moved = !!on && on !== root.current && !!root.current?.contains(on);
    if (p.covered || (opened.current === p.item.id && moved && !/^vd-(play|close)$/.test(on?.dataset.focus ?? ""))) return;
    opened.current = p.item.id;
    const back = seenOf === p.item.id && !!root.current?.querySelector("[data-focus=vd-trailer]");
    seenOf = null;
    focusFirst(root.current ?? document, back ? "vd-trailer" : "vd-play");
  }, [p.item.id, episodes === null, failed]);

  const { facts: told, ahead, still, asked } = useFilmFacts(knownHere(p.item), p.kind === "movie" || (p.item as { film?: boolean }).film ? "movie" : "tv", p.settings, compact);
  /** What is known by now: TMDB's word, till then what the list says. [wait]: more is on its way, its places are kept. */
  const facts = told ?? ahead, wait = !told && !asked;
  /** What its site says of a video: it stands where a film has TMDB's word. */
  const site = useClipFacts(p.item), said = site.facts;
  const plot = said?.text || facts?.overview || p.item.plot;
  const noTube = useTubeClosed();
  const trailers = !noTube && p.onTrailer && !p.watching && trailerButton() ? facts?.trailers ?? [] : [];
  const openTrailer = () => { seenOf = p.item.id; p.onTrailer?.(name, trailers); };
  // The way to YouTube is opened while the page is read: the clip starts sooner.
  useEffect(() => {
    if (trailers.length === 0) return;
    const link = document.createElement("link");
    link.rel = "preconnect";
    link.href = "https://www.youtube-nocookie.com";
    document.head.appendChild(link);
    return () => link.remove();
  }, [trailers.length > 0]);
  const clips = !(compact && isLite()) && !noTube && !p.watching && !p.covered && p.settings.filmTrailer && p.settings.motion !== "off" && trailerHere() ? facts?.trailers ?? [] : [];
  const seasons = useMemo(() => (episodes ? seasonsOf(episodes) : []), [episodes]);
  const inSeason = useMemo(() => (episodes ?? []).filter((e) => e.season === season), [episodes, season]);
  // Where Play goes in a show: the first episode not watched to the end (Android's watching order).
  const nextUp = useMemo(() => next(episodes ?? []), [episodes]);
  const rows = whole ? inSeason : episodesAround(inSeason, nextUp?.id);

  const movie = p.kind === "movie" ? (p.item as Movie) : null;
  const left = movie ? p.progressOf(movie.id) : nextUp ? p.progressOf(nextUp.id) : undefined;
  const resumable = left && canResume(left.positionMs, left.durationMs) ? left : undefined;
  const watched = !!movie && !!left && isWatched(left.positionMs, left.durationMs);
  const play = (fromMs: number) => {
    if (p.watching) p.watching.resume();
    else if (movie) p.onPlayMovie(movie, fromMs);
    else if (nextUp && episodes) p.onPlayEpisode(p.item as Show, episodes, nextUp, fromMs);
  };

  /** The remote moved: the first screen stands whole, below it the block in focus is brought in with air around it. */
  const onFocusIn = (e: FocusEvent) => {
    const box = scroller.current, el = e.target as HTMLElement;
    if (compact || !box || !el || el === box) return;
    if (pointing()) { setLow(box.scrollTop > 80); return; }
    if (el.closest(".film-top")) { box.scrollTop = 0; setLow(false); return; }
    setLow(true);
    const b = box.getBoundingClientRect(), r = el.getBoundingClientRect();
    const k = box.offsetHeight ? b.height / box.offsetHeight : 1; // the stage is scaled
    const top = (r.top - b.top) / k, bottom = (r.bottom - b.top) / k, over = 150, under = 90;
    let by = 0;
    if (top < over || r.height / k > box.offsetHeight - over - under) by = top - over;
    else if (bottom > box.offsetHeight - under) by = bottom - (box.offsetHeight - under);
    // The first screen leaves whole: no strip of the poster over what is being read.
    const next = box.querySelector<HTMLElement>(".film-top")?.nextElementSibling;
    box.scrollTop += next ? Math.max(by, (next.getBoundingClientRect().top - b.top) / k - 36) : by;
  };
  /** ▼ from the buttons of a show goes to its seasons: by the shape of the screen alone it went past them. */
  const onKeyDown = (e: KeyboardEvent) => {
    if (e.keyCode !== 40 || seasons.length < 2 || !(e.target as HTMLElement).closest(".film-top")) return;
    e.preventDefault(); e.stopPropagation();
    focusFirst(root.current ?? document, `vd-season-${season}`);
  };
  const onScroll = () => { const box = scroller.current; if ((compact || clips.length > 0) && box) setLow(box.scrollTop > 80); };

  /** A channel's video: a wide still, and none of what is told of films. */
  const clip = isClip(p.item);
  const lib = p.library && !clip ? { item: p.item, kind: p.kind, source: p.library.source, settings: p.settings, onOpen: p.library.onOpen } : null;
  const lang = document.documentElement.lang || "en";
  const year = p.item.year ?? askedTitles(p.item.name).year ?? facts?.year ?? null;
  const name = nameOnly(p.item.name, year);
  const country = facts?.countries[0] ? countryName(facts.countries[0], lang) : null;
  // TMDB writes the genres of films in small letters and those of shows in capitals: one way for both.
  const minutes = facts?.minutes ?? (said?.seconds ? Math.max(1, Math.round(said.seconds / 60)) : null);
  const words = [minutes ? lengthOf(minutes) : null, said ? viewsText(said.views, kinoWords(), lang.slice(0, 2) === "en" ? "." : ",") : null, facts && facts.genres.length > 0 && site.name === null ? facts.genres.slice(0, 3).join(", ").replace(/[А-ЯЁ](?=[а-яё])/g, (c) => c.toLowerCase()) : null].filter(Boolean).join(", ");
  const chips: ComponentChildren[] = [];
  if (facts?.rating) chips.push(<span class="film-chip film-rate" key="r"><b>{facts.rating.toFixed(1)}</b><span>TMDB</span></span>);
  else if (p.item.rating) chips.push(<span class="film-chip film-rate" key="r"><b>{t("vodRating", { r: p.item.rating.toFixed(1) })}</b></span>);
  if (facts?.age) chips.push(<span class="film-chip" key="a">{facts.age}</span>);
  if (facts?.state) chips.push(<span class="film-chip" key="s">{t(STATE[facts.state])}</span>);
  if (wait) for (const w of chips.length > 0 ? [76, 150] : [150, 76, 150]) chips.push(<i class="film-bone" key={`w${chips.length}`} style={{ width: `${w}px` }} />);
  const size = name.length <= 22 ? "" : name.length <= 44 ? " mid" : " long";

  /** The marks after Watch. On a phone they are one group of equal squares: it goes to the next line whole, never one of them. */
  const marks = (
    <>
      {resumable && !p.watching ? <IconButton id="vd-start" icon="restart" on={false} label={t("vodStartOver")} onClick={() => play(0)} /> : null}
      {trailers.length > 0 ? (compact ? <IconButton id="vd-trailer" icon="movies" on={false} label={t("filmTrailerPlay")} onClick={openTrailer} />
        : <button type="button" class="film-btn" data-focus="vd-trailer" onClick={openTrailer}><Icon name="movies" size={30} /><span>{t("filmTrailerPlay")}</span></button>)
        : wait && !noTube && p.onTrailer && !p.watching && trailerButton() ? <i class="film-bone film-bone-btn" aria-hidden="true" /> : null}
      <IconButton id="vd-fav" icon="favorite" on={p.favorite} label={t(p.favorite ? "homeRemoveFavourite" : "homeAddFavourite")} onClick={p.onFavorite} />
      {movie && !p.watching ? <IconButton id="vd-watched" icon="check" on={watched} label={t(watched ? "filmUnwatched" : "filmWatched")} onClick={() => p.onWatched(!watched, facts?.minutes ?? null)} /> : null}
    </>
  );
  return (
    <div class={`film${low ? " low" : ""}${clip ? " clip" : ""}${!still && !wait && !facts?.backdrop ? " bare" : ""}`} data-modal={p.covered ? undefined : ""} style={p.covered ? { visibility: "hidden" } : undefined} ref={root} role="dialog" aria-label={name}>
      <div class="film-art" aria-hidden="true">{still ? <img key={still} src={still} alt="" decoding="async" /> : null}
        {clips.length > 0 ? <FilmTrailer key={clips[0]} keys={clips} hold={low} /> : null}
      </div>
      <div class="film-scroll" ref={scroller} onFocusIn={onFocusIn} onKeyDown={onKeyDown} onScroll={onScroll}>
        {compact ? <button type="button" class="film-back" aria-label={t("sa_settings_close")} onClick={p.onClose}><Icon name="back" size={24} /></button> : null}
        <section class="film-top">
          <div class="film-poster"><Poster src={p.item.poster ?? (facts?.poster ? posterUrl(facts.poster) : undefined)} name={name} /></div>
          <div class="film-side">
            <div class="film-text">
              <div class="film-when">{said && (said.by || said.at) ? <>{said.by ? <b>{said.by}</b> : null}{said.by && said.at ? ", " : ""}{said.at ? longDate(said.at, lang).replace(/\s*г\.$/, "") : ""}</>
                : <>{year ? <b>{year}</b> : null}{year && country ? ", " : ""}{country}</>}</div>
              <h2 class={`film-name${size}`}>{name}</h2>
              {facts?.tagline ? <div class="film-tagline">{facts.tagline}</div> : null}
              {chips.length > 0 ? <div class="film-chips">{chips}</div> : null}
              {words ? <div class="film-meta">{words}</div> : wait ? <div class="film-meta"><i class="film-bone" /></div> : null}
              {compact ? <Cells facts={facts} top /> : null}
              {(site.name !== null || (!facts && asked)) && plot ? <div class="film-brief">{plot}</div> : null}
            </div>
            <div class="film-actions">
              {movie || nextUp ? (
                <>
                  <button type="button" key="play" class="film-btn film-play" data-focus="vd-play" onClick={() => play(resumable ? resumable.positionMs : 0)}>
                    <Icon name="play" size={30} />
                    <span>{p.watching ? (movie ? t("vodContinue") : t("vodResumeEpisode", { name: episodeLabel(nextUp as Episode) })) : resumable ? `${movie ? t("vodResume") : t("vodResumeEpisode", { name: episodeLabel(nextUp as Episode) })} ${clockOf(resumable.positionMs)}`
                      : movie ? t("homeMenuWatch") : t("vodPlayEpisode", { name: episodeLabel(nextUp as Episode) })}</span>
                  </button>
                </>
              ) : (
                // Nothing to play (yet): the page still holds the cursor, or the arrows moved the posters behind it.
                <>
                  {failed ? <button type="button" class="film-btn film-play" data-focus="vd-play" onClick={() => setRound((n) => n + 1)}>{t("playerRetry")}</button> : null}
                  <button type="button" key="close" class="film-btn" data-focus={failed ? "vd-close" : "vd-play"} onClick={p.onClose}>{t("sa_settings_close")}</button>
                </>
              )}
              {compact ? <div class="film-marks">{marks}</div> : marks}
            </div>
          </div>
        </section>
        {p.kind === "series" ? (
          <section class="film-eps">
            {episodes === null ? <div class="vd-loading" role="status"><span class="vd-loading-spin"><Ticks /></span>{t("playlistLoading")}</div>
            : failed ? <div class="status error vd-note">{t("vodEpisodesFailed", { error: failed })}</div>
            : episodes.length === 0 ? <div class="vd-note">{t("vodNoEpisodes")}</div>
            : (
              <>
                {seasons.length > 1 ? <div class="film-seasons">
                  {seasons.map((s) => (
                    <button type="button" class={`film-btn film-season${season === s ? " on" : ""}`} key={s} data-focus={`vd-season-${s}`} aria-pressed={season === s}
                      onClick={() => { setSeason(s); setWhole(false); }}>{seasonName(s)}</button>
                  ))}
                </div> : null}
                {rows.map((e) => {
                  const g = p.progressOf(e.id);
                  const done = g ? isWatched(g.positionMs, g.durationMs) : false;
                  return (
                    <button type="button" class="film-btn film-ep" key={e.id} data-focus={`vd-ep-${e.id}`}
                      onClick={() => p.onPlayEpisode(p.item as Show, episodes, e, g && canResume(g.positionMs, g.durationMs) ? g.positionMs : 0)}>
                      <span class="film-ep-n">{e.episode}</span>
                      <span class="film-ep-name">{e.title || episodeLabel(e)}</span>
                      {done ? <span class="film-ep-done"><Icon name="check" size={24} />{t("vodWatched")}</span>
                        : g && g.durationMs > 0 ? <span class="vd-ep-bar"><span style={{ width: `${Math.round((g.positionMs / g.durationMs) * 100)}%` }} /></span> : null}
                    </button>
                  );
                })}
                {rows.length < inSeason.length ? (
                  <button type="button" class="film-btn film-all" data-focus="vd-all" onClick={() => { setWhole(true); focusFirst(root.current ?? document, `vd-ep-${rows[0]?.id ?? ""}`); }}>{t("filmAllEpisodes", { n: inSeason.length })}</button>
                ) : null}
              </>
            )}
          </section>
        ) : null}
        {site.more && p.library ? <FilmRow id="tube" name={(kinoWords().clipsMore as string).replace("{name}", site.more.name)} items={site.more.items.map((item) => ({ item, kind: kindOf(item) }))} onOpen={p.library.onOpen} wide /> : null}
        {site.name !== null ? (plot && (compact || plot.length > BRIEF) ? <About facts={null} plot={plot} compact={compact} photos={false} wait={false} /> : null)
          : <About facts={facts} plot={plot} compact={compact} photos={low} wait={wait}
          films={lib && p.settings.metadataOn ? (person) => <ActorFilms person={person} {...lib} /> : undefined} />}
        {lib ? <FilmMore {...lib} tmdb={facts?.id || (asked ? null : undefined)} on={near} /> : null}
      </div>
    </div>
  );
}
