import type { Movie, Show } from "@skmate/core";
import { runGate } from "@skmate/ui";
import { desktop } from "./desktop";
import { askedTitles, plainName } from "./filmFacts";
import { IMAGE_BASE, keyFor, langFor, spend, type ArtKind, type ArtSettings } from "./tmdb";
import { askTmdb } from "./tmdbVia";

/*
 * Rows of the playlist's own films by what they are: what is watched now, the new ones, the best, the genres. A playlist
 * says little of that, so TMDB is asked for its best known films once in a few days (some twenty questions), and the
 * playlist is looked through for them. Nothing is asked about a single film. Without TMDB the years, the marks and the
 * dates of the playlist itself give the rows they can.
 */

type Item = Movie | Show;
/** A film TMDB knows: [names] folded, its genres, its mark, [now]: its place among those watched this week. */
export interface Known { names: string[]; year: number | null; genres: number[]; mark: number; poster: string | null; now?: number }
export interface Catalog { at: number; genres: Record<string, string>; films: Known[] }
export interface Collection { id: string; name: string; items: Item[] }
export interface CollectionWords { now: string; fresh: string; best: string; added: string }

/** Fewer do not fill a row, more are not looked through sideways. */
const LEAST = 6, MOST = 20;
const GENRES = 7;
/** A playlist this small is seen whole as it is. */
const SMALL = 24;
const BEST = 7.5;
const ADDED_MS = 45 * 86_400_000;

const capital = (s: string): string => s.charAt(0).toUpperCase() + s.slice(1);

/** A piece of the work between two frames, on a TV as on a computer. */
const PIECE_MS = 6;
/** The next piece once the screen has drawn, and not while a list runs under a held key. */
export const betweenFrames = (): Promise<void> => new Promise((r) => { setTimeout(() => (runGate.isRunning() ? runGate.wait(r) : r()), 12); });

/**
 * The films of [items] TMDB's catalogue knows; a long list is gone through in pieces, the screen lives meanwhile.
 * [years]: filled with the year each name says, so that the rows need not read the names again.
 */
export async function matched(items: readonly Item[], catalog: Catalog, rest: () => Promise<void> = betweenFrames, years?: Map<Item, number>): Promise<Map<Item, Known>> {
  const by = new Map<string, Known[]>();
  for (const k of catalog.films) for (const n of k.names) { const l = by.get(n); if (l) l.push(k); else by.set(n, [k]); }
  const out = new Map<Item, Known>();
  let from = Date.now();
  for (let i = 0; i < items.length; i++) {
    if (i % 20 === 19 && Date.now() - from >= PIECE_MS) { await rest(); from = Date.now(); }
    const it = items[i] as Item, asked = askedTitles(it.name, it.year);
    if (asked.year !== null) years?.set(it, asked.year);
    if (by.size === 0) continue;
    for (const title of asked.titles) {
      const same = by.get(plainName(title));
      if (!same) continue;
      // Without a year one name may be two films: only the sole one of the name is taken.
      const hit = asked.year === null ? (same.length === 1 ? same[0] : undefined)
        : same.filter((k) => k.year !== null && Math.abs(k.year - (asked.year as number)) <= 1).sort((a, b) => Math.abs((a.year as number) - (asked.year as number)) - Math.abs((b.year as number) - (asked.year as number)))[0];
      if (hit) { out.set(it, hit); break; }
    }
  }
  return out;
}

/** The rows [items] give, the likeliest first; none for a small playlist. */
export function collectionsOf(items: readonly Item[], known: ReadonlyMap<Item, Known>, genres: Record<string, string>, words: CollectionWords, now: number, said?: ReadonlyMap<Item, number>): Collection[] {
  if (items.length < SMALL) return [];
  const year = (it: Item) => it.year ?? known.get(it)?.year ?? (said ? said.get(it) : askedTitles(it.name).year) ?? 0;
  // A provider's mark may be out of five or of a hundred: only one out of ten is believed.
  const mark = (it: Item) => known.get(it)?.mark || (it.rating && it.rating <= 10 ? it.rating : 0);
  const out: Collection[] = [];
  /** One film stands in a playlist in several qualities: once is enough. */
  const add = (id: string, name: string, list: readonly Item[]) => {
    const seen = new Set<unknown>(), row: Item[] = [];
    for (const it of list) {
      const one = known.get(it) ?? plainName(askedTitles(it.name).titles[0] ?? it.name);
      if (seen.has(one)) continue;
      seen.add(one);
      row.push(it);
      if (row.length === MOST) break;
    }
    if (row.length >= LEAST) out.push({ id, name, items: row });
  };
  const all = [...items];
  const place = (it: Item) => known.get(it)?.now ?? Infinity;
  add("now", words.now, all.filter((it) => place(it) < Infinity).sort((a, b) => place(a) - place(b)));
  const thisYear = new Date(now).getFullYear();
  const years = new Map<Item, number>();
  for (const it of all) years.set(it, year(it));
  const yearOf = (it: Item) => years.get(it) ?? 0;
  add("new", words.fresh, all.filter((it) => yearOf(it) >= thisYear - 1 && yearOf(it) <= thisYear + 1).sort((a, b) => yearOf(b) - yearOf(a) || mark(b) - mark(a)));
  const lately = all.filter((it) => (it.addedAt ?? 0) > now - ADDED_MS && (it.addedAt as number) <= now + 86_400_000);
  // A provider that filled its whole library in one day says nothing by it.
  if (lately.length < items.length / 2) add("added", words.added, lately.sort((a, b) => (b.addedAt as number) - (a.addedAt as number)));
  add("best", words.best, all.filter((it) => mark(it) >= BEST).sort((a, b) => mark(b) - mark(a)));
  const byGenre = new Map<number, Item[]>();
  known.forEach((k, it) => { for (const g of k.genres) { const l = byGenre.get(g); if (l) l.push(it); else byGenre.set(g, [it]); } });
  [...byGenre.entries()].filter(([g]) => genres[g]).sort((a, b) => b[1].length - a[1].length).slice(0, GENRES)
    .forEach(([g, l]) => add(`g${g}`, capital(genres[g] as string), l.sort((a, b) => mark(b) - mark(a))));
  return out;
}

const KEEP_MS = 3 * 86_400_000;
/** A TV asks by two: more at once held up the posters and the guide on a slow line. */
const PAGES = 20, atOnce = (): number => (desktop() ? 5 : 2);
const BUDGET = "skmate.tmdbCatalogBudget.v1";
const storeKey = (type: ArtKind, lang: string) => `skmate.tmdbCatalog.v1.${type}.${lang}`;
const kept = new Map<string, Catalog>();
const pending = new Map<string, Promise<Catalog | null>>();

type Json = Record<string, unknown>;
/** One page of films as TMDB gives it. */
export function filmsOf(type: ArtKind, body: unknown): Known[] {
  const list = (body as { results?: unknown } | null)?.results;
  if (!Array.isArray(list)) return [];
  return (list as Json[]).filter((o) => o && o.adult !== true && o.id).map((o) => {
    const names = [o[type === "tv" ? "name" : "title"], o[type === "tv" ? "original_name" : "original_title"]].filter((x): x is string => typeof x === "string").map(plainName).filter(Boolean);
    const year = parseInt(String(o[type === "tv" ? "first_air_date" : "release_date"] ?? "").slice(0, 4), 10);
    const votes = Number(o.vote_count) || 0;
    return {
      names: names[0] === names[1] ? names.slice(0, 1) : names, year: Number.isFinite(year) ? year : null,
      genres: Array.isArray(o.genre_ids) ? (o.genre_ids as unknown[]).map(Number) : [],
      // A mark of a handful of viewers is none.
      mark: votes >= 200 ? Math.round(Number(o.vote_average) * 10) / 10 || 0 : 0, poster: typeof o.poster_path === "string" ? o.poster_path : null,
    };
  });
}

/** TMDB's best known films and those watched this week; null when it does not answer. */
export function catalogOf(type: ArtKind, s: Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage">, now: number = Date.now()): Promise<Catalog | null> {
  const key = keyFor(s), lang = langFor(s), id = storeKey(type, lang);
  if (!s.metadataOn || !key) return Promise.resolve(null);
  let had = kept.get(id) ?? null;
  if (!had) { try { had = JSON.parse(localStorage.getItem(id) ?? "null") as Catalog | null; if (had) kept.set(id, had); } catch { had = null; } }
  if (had && now - had.at < KEEP_MS && had.at <= now) return Promise.resolve(had);
  const running = pending.get(id);
  if (running) return running;
  const get = async (path: string): Promise<unknown> => {
    if (key.metered && !spend(localStorage, Date.now(), BUDGET)) return null;
    const r = await askTmdb(`${path}language=${encodeURIComponent(lang)}&api_key=${encodeURIComponent(key.key)}`).catch(() => null);
    return r && r.ok ? r.json().catch(() => null) : null;
  };
  const work = (async (): Promise<Catalog | null> => {
    const names = (await get(`genre/${type}/list?`)) as { genres?: Array<{ id: number; name: string }> } | null;
    if (!names?.genres) return had; // closed here: twenty more questions would hang as well
    const paths = [1, 2, 3].map((n) => `trending/${type}/week?page=${n}&`);
    for (let n = 1; n <= PAGES; n++) paths.push(`discover/${type}?sort_by=vote_count.desc&include_adult=false&page=${n}&`);
    const pages: unknown[] = [];
    for (let i = 0, n = atOnce(); i < paths.length; i += n) pages.push(...await Promise.all(paths.slice(i, i + n).map(get)));
    const by = new Map<string, Known>();
    let place = 0;
    pages.forEach((body, i) => filmsOf(type, body).forEach((k) => {
      const one = `${k.names[0]}|${k.year}`, was = by.get(one);
      if (i < 3) { if (!was) by.set(one, { ...k, now: place++ }); } else if (!was) by.set(one, k);
    }));
    if (by.size === 0) return had;
    const genres: Record<string, string> = {};
    for (const g of names.genres) genres[g.id] = g.name;
    const made: Catalog = { at: Date.now(), genres, films: [...by.values()] };
    kept.set(id, made);
    if (pages.every((b) => b !== null)) { try { localStorage.setItem(id, JSON.stringify(made)); } catch { /* full: for this run */ } }
    return made;
  })().catch(() => had).then((v) => { pending.delete(id); return v; });
  pending.set(id, work);
  return work;
}

export const knownPoster = (k: Known | undefined): string | undefined => (k?.poster ? `${IMAGE_BASE}/w342${k.poster}` : undefined);
