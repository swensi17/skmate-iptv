import { useMemo, useState } from "preact/hooks";
import { asKind, m3uLibrary, parseM3UChunked, type Channel, type Library, type VodCategory } from "@skmate/core";
import { cacheAt, playlistDue } from "./fetchPlaylist";
import { isLocal } from "./localFiles";
import { kidsSafe, type VodSource } from "./library";
import type { PlaylistEntry } from "./playlists";
import { scoped } from "./scope";
import { textOf } from "./textOf";

/**
 * The playlists the viewer marked "Films + Series": theirs are in those two sections whichever playlist of channels is
 * open, and they are not among the channels (#5443: marked so, they still stood there, and the sections were gone as
 * soon as another playlist was opened). Read when a section is opened, not at the start.
 */

/** What belongs to these playlists: the ids of their films and shows start with it, their progress is kept under [FILMS]. */
export const FILMS = "films";
const MARK = "f:";
export const isFilmId = (id: string): boolean => id.slice(0, MARK.length) === MARK;

export interface Has { movies: boolean; series: boolean }
const KEY = "skmate.films.v1";
type Known = Record<string, Has>;
const known = (): Known => { try { return (JSON.parse(localStorage.getItem(scoped(KEY)) ?? "{}") as Known | null) ?? {}; } catch { return {}; } };
/** What a playlist turned out to hold, for the side menu: an empty section is not in it (#5163). */
export function saveHas(playlist: string, has: Has): void {
  try { const k = known(); if (k[playlist]?.movies === has.movies && k[playlist]?.series === has.series) return; localStorage.setItem(scoped(KEY), JSON.stringify({ ...k, [playlist]: has })); } catch { /* both sections stay */ }
}
export function hasOf(films: readonly PlaylistEntry[]): Has {
  const k = known();
  return { movies: films.some((p) => k[p.id]?.movies ?? true), series: films.some((p) => k[p.id]?.series ?? true) };
}

const mark = <T extends { id: string }>(x: T): T => ({ ...x, id: MARK + x.id });
const inCategory = <T extends { category: string }>(list: T[], cat: string | null): T[] => (cat === null ? list : list.filter((x) => x.category === cat));

/** The films and series of [films], read by [read] (null: no answer and no copy) at the first question. */
export function filmsSource(films: readonly PlaylistEntry[], read: (p: PlaylistEntry) => Promise<string | null>, found: (playlist: string, has: Has) => void = () => undefined): VodSource {
  let kept: Promise<Library> | null = null;
  const load = async (): Promise<Library> => {
    const all: Channel[] = [];
    let answers = 0;
    for (const p of films) {
      const text = await read(p);
      if (text === null) continue;
      answers++;
      const own = asKind((await parseM3UChunked(text)) ?? [], "movies");
      found(p.id, { movies: own.some((c) => c.media === "movie"), series: own.some((c) => c.media === "series") });
      for (const c of own) all.push({ ...c, id: `${c.id}@${p.id}` });
    }
    if (answers === 0) throw new Error("no answer");
    const lib = m3uLibrary(all);
    const episodes: Library["episodes"] = new Map();
    lib.episodes.forEach((list, show) => { episodes.set(MARK + show, list.map(mark)); });
    return { ...lib, movies: lib.movies.map(mark), shows: lib.shows.map(mark), episodes };
  };
  const lib = () => { kept ??= load().catch((e: unknown) => { kept = null; throw e; }); return kept; };
  return {
    folders: true,
    categories: async (kind) => (kind === "movie" ? (await lib()).movieCategories : (await lib()).showCategories),
    movies: async (cat) => inCategory((await lib()).movies, cat),
    shows: async (cat) => inCategory((await lib()).shows, cat),
    episodes: async (show) => (await lib()).episodes.get(show.id) ?? [],
  };
}

/** The open playlist's own films and series and [films] together; the one that does not answer leaves the other's. */
export function joinSources(own: VodSource | null, films: VodSource | null): VodSource | null {
  if (!own || !films) return own ?? films;
  const both = async <T,>(ask: (s: VodSource) => Promise<T[]>): Promise<T[]> => {
    let failed = 0, why: unknown;
    const none = (e: unknown): T[] => { failed++; why = e; return []; };
    const [a, b] = await Promise.all([ask(own).catch(none), ask(films).catch(none)]);
    if (failed === 2) throw why;
    return a.length === 0 ? b : b.length === 0 ? a : a.concat(b);
  };
  return {
    folders: own.folders,
    categories: async (kind) => {
      const seen = new Set<string>();
      return (await both<VodCategory>((s) => s.categories(kind))).filter((c) => !seen.has(c.id) && !!seen.add(c.id));
    },
    movies: (cat) => both((s) => s.movies(cat)),
    shows: (cat) => both((s) => s.shows(cat)),
    episodes: (show) => (isFilmId(show.id) ? films : own).episodes(show),
  };
}

/** [every]: Settings › playlist update; [renewed]: grows with "Update now". */
export function useFilms(films: readonly PlaylistEntry[], every: number, renewed: number, kids: boolean): { source: VodSource | null; has: Has } {
  const [found, setFound] = useState(0);
  const of = films.map((p) => `${p.id} ${p.url}`).join("\n");
  const source = useMemo(() => (films.length === 0 ? null : kidsSafe(filmsSource(films,
    async (p) => (await textOf(p, renewed > 0 || (!isLocal(p.url) && playlistDue(every, cacheAt(p.id), Date.now(), true)), renewed > 0)).text,
    (id, has) => { saveHas(id, has); setFound((n) => n + 1); }), kids)), [of, renewed, kids]);
  const has = useMemo(() => (films.length === 0 ? { movies: false, series: false } : hasOf(films)), [of, found]);
  return { source, has };
}
