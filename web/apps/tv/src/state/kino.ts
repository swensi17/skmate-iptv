import type { Episode, Movie, Show } from "@skmate/core";
import { FILMS } from "./films";
import type { VodSource } from "./library";

/*
 * The film hall every device has, whatever playlist is open: one list from SkMate's server, read once a day and kept.
 * Its films come from two kinds of places: the studios' own channels, played in YouTube's embedded player, and free
 * films of the Internet Archive, played as any film. The list alone is asked; a picture loads when its row is near.
 */

export interface KinoFilm { id: string; k: "m" | "s"; n: string; y: number; g: string[]; c: string[]; m: number | null; r: number | null; v: number; p: string; b: string | null; d: string; s: string; yt?: string[]; u?: string[] }
/** A film in one part is a [Movie], in several a [Show] whose [film] says TMDB knows it as one film. */
export type KinoItem = (Movie | Show) & { film?: boolean; kino: KinoFilm };
export interface KinoRow { id: string; name: string; look: "poster" | "wide" | "top"; items: KinoItem[] }
export type KinoOrder = "known" | "new" | "old" | "best" | "az";
export interface KinoPick { type: "all" | "movies" | "series" | "toons"; genre: string | null; decade: number | null; country: string | null; order: KinoOrder }
export const NO_PICK: KinoPick = { type: "all", genre: null, decade: null, country: null, order: "known" };

const ADDRESS = "/kino/v1.json", KEPT = "skmate.kino.v1", DAY = 86_400_000;
const MARK = "f:kino:";
/** The same place the films of other playlists keep their progress in. */
export const KINO_PLACE = FILMS;
export const isKino = (id: string): boolean => id.slice(0, MARK.length) === MARK;
/** "yt:key" plays in the embedded player. */
export const clipOf = (url: string): string | null => (url.slice(0, 3) === "yt:" ? url.slice(3) : null);
const picture = (size: string, path: string) => `https://image.tmdb.org/t/p/${size}${path}`;
export const kindOf = (it: KinoItem): "movie" | "series" => ("url" in it ? "movie" : "series");
export const stillOf = (it: KinoItem): string | undefined => (it.kino.b ? picture("w780", it.kino.b) : undefined);

const urls = (f: KinoFilm): string[] => f.yt ? f.yt.map((k) => `yt:${k}`) : f.u ?? [];
export function toItem(f: KinoFilm): KinoItem {
  const all = urls(f), base = { id: MARK + f.id, name: f.n, category: f.g[0] ?? "", poster: picture("w342", f.p), plot: f.d, year: f.y, ...(f.r ? { rating: f.r } : {}), kino: f };
  return f.k === "m" && all.length === 1 ? { ...base, url: all[0] as string } : { ...base, film: f.k === "m" };
}
export const partsOf = (it: KinoItem): Episode[] => urls(it.kino).map((url, i) => ({ id: `${it.id}:${i + 1}`, season: 1, episode: i + 1, title: "", url }));

let kept: Promise<KinoItem[]> | null = null;
const read = (text: string): KinoItem[] => (JSON.parse(text) as { films: KinoFilm[] }).films.filter((f) => f.id && f.n && f.p && urls(f).length > 0).map(toItem);
/** The hall's films: the kept list at once, a fresh one when that is a day old. */
export function kinoFilms(ask: (url: string) => Promise<string> = (u) => fetch(u).then((r) => { if (!r.ok) throw new Error(`HTTP ${r.status}`); return r.text(); })): Promise<KinoItem[]> {
  kept ??= (async () => {
    let had: { at: number; text: string } | null = null;
    try { had = JSON.parse(localStorage.getItem(KEPT) ?? "null") as { at: number; text: string } | null; } catch { /* asked again */ }
    if (had && Date.now() - had.at < DAY) try { return read(had.text); } catch { /* asked again */ }
    try {
      const text = await ask(ADDRESS), films = read(text);
      try { localStorage.setItem(KEPT, JSON.stringify({ at: Date.now(), text })); } catch { /* no room: asked at the next start */ }
      return films;
    } catch (e) { if (had) return read(had.text); throw e; }
  })().catch((e: unknown) => { kept = null; throw e; });
  return kept;
}

const has = (it: KinoItem, g: string) => it.kino.g.indexOf(g) >= 0;
const toon = (it: KinoItem) => has(it, "мультфильм");
/** What is loved: the mark weighs as much as those who gave it. */
const worth = (it: KinoItem): number => (it.kino.r ?? 0) * Math.log(2 + it.kino.v);
export function ordered(items: readonly KinoItem[], order: KinoOrder): KinoItem[] {
  const by: Record<KinoOrder, (a: KinoItem, b: KinoItem) => number> = {
    known: (a, b) => worth(b) - worth(a), new: (a, b) => b.kino.y - a.kino.y, old: (a, b) => a.kino.y - b.kino.y,
    best: (a, b) => (b.kino.r ?? 0) - (a.kino.r ?? 0) || b.kino.v - a.kino.v, az: (a, b) => a.name.localeCompare(b.name),
  };
  return items.slice().sort(by[order]);
}
export function picked(items: readonly KinoItem[], p: KinoPick): KinoItem[] {
  return ordered(items.filter((it) => (p.type === "all" || (p.type === "toons" ? toon(it) : !toon(it) && (p.type === "series") === (it.kino.k === "s")))
    && (p.genre === null || has(it, p.genre)) && (p.decade === null || Math.floor(it.kino.y / 10) * 10 === p.decade) && (p.country === null || it.kino.c.indexOf(p.country) >= 0)), p.order);
}
export const isPicked = (p: KinoPick): boolean => p.type !== "all" || p.genre !== null || p.decade !== null || p.country !== null || p.order !== "known";
/** The values a filter offers, the most common first; a value of one or two films is no choice. */
export function choices<T extends string | number>(items: readonly KinoItem[], of: (it: KinoItem) => readonly T[], least = 3): T[] {
  const n = new Map<T, number>();
  for (const it of items) for (const v of of(it)) n.set(v, (n.get(v) ?? 0) + 1);
  return Array.from(n.entries()).filter(([, c]) => c >= least).sort((a, b) => b[1] - a[1]).map(([v]) => v);
}

const LEAST = 6, MOST = 20;
/** The rows of the first page: the ten, then genres, every third one of wide stills. A film stands in one row only. */
export function rowsOf(items: readonly KinoItem[], words: Record<string, string>): KinoRow[] {
  const all = ordered(items, "known"), used = new Set<string>(), rows: KinoRow[] = [];
  const add = (id: string, look: KinoRow["look"], list: readonly KinoItem[], most = MOST) => {
    const own = list.filter((it) => !used.has(it.id) && (look !== "wide" || it.kino.b)).slice(0, most);
    if (own.length < LEAST) return;
    for (const it of own) used.add(it.id);
    rows.push({ id, name: words[id] ?? id, look, items: own });
  };
  const adult = all.filter((it) => !toon(it)), native = adult.filter((it) => it.kino.yt);
  add("top", "top", native.filter((it) => it.kino.k === "m"), 10);
  add("comedy", "poster", native.filter((it) => has(it, "комедия")));
  add("kids", "wide", all.filter((it) => !!it.kino.yt && (has(it, "семейный") || toon(it))));
  add("love", "poster", native.filter((it) => has(it, "мелодрама")));
  add("crime", "poster", native.filter((it) => has(it, "детектив") || has(it, "криминал")));
  add("war", "wide", native.filter((it) => has(it, "военный")));
  add("adventure", "poster", native.filter((it) => has(it, "приключения") || has(it, "боевик")));
  add("series", "poster", adult.filter((it) => it.kino.k === "s"));
  add("world", "wide", all.filter((it) => !it.kino.yt));
  add("drama", "poster", native.filter((it) => has(it, "драма")));
  add("toons", "poster", all.filter(toon));
  add("fresh", "poster", ordered(native, "new").filter((it) => it.kino.y >= 1992));
  return rows;
}

/** The hall as a library: a film's page shows its actors' films and films like it from here. */
export function kinoSource(): VodSource {
  const of = async (movie: boolean, cat: string | null) => (await kinoFilms()).filter((it) => (kindOf(it) === "movie") === movie && (cat === null || it.category === cat));
  return {
    categories: async () => choices(await kinoFilms(), (it) => (it.category ? [it.category] : []), 1).map((g) => ({ id: g, name: g })),
    movies: async (c) => (await of(true, c)) as Movie[],
    shows: async (c) => of(false, c),
    episodes: async (show) => partsOf(show as KinoItem),
  };
}
