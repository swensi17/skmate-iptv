import type { Movie, Show } from "@skmate/core";
import { betweenFrames, filmsOf, knownPoster, type Known } from "./collections";
import { askedTitles, plainName } from "./filmFacts";
import type { VodKind, VodSource } from "./library";
import { keyFor, langFor, spend, type ArtKind, type ArtSettings } from "./tmdb";
import { askTmdb } from "./tmdbVia";

/*
 * What stands under a film's page: the other parts of its story, films like it, those of an actor. TMDB says which they
 * are, and only the ones the viewer's own library has are shown. Asked for once the viewer goes down to them.
 */

type Item = Movie | Show;
type Ask = Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage">;
export interface Found { item: Item; kind: VodKind }
export interface MoreRow { id: "parts" | "like" | "category"; name: string | null; items: Found[] }

const MOST = 20;
/** Fewer films like it than this: TMDB is asked for the best known of its genres as well. */
const FEW = 8;
const LEAST_OF_CATEGORY = 4;

export type TitleIndex = ReadonlyMap<string, readonly Item[]>;
const PIECE_MS = 6;
/** The library by the names a playlist gives; a long one is gone through in pieces, the screen lives meanwhile. */
export async function titleIndex(items: readonly Item[], rest: () => Promise<void> = betweenFrames): Promise<TitleIndex> {
  const by = new Map<string, Item[]>();
  let from = Date.now();
  for (let i = 0; i < items.length; i++) {
    if (i % 20 === 19 && Date.now() - from >= PIECE_MS) { await rest(); from = Date.now(); }
    const it = items[i] as Item;
    for (const title of askedTitles(it.name, it.year).titles) {
      const n = plainName(title), l = by.get(n);
      if (n === "") continue;
      if (l) l.push(it); else by.set(n, [it]);
    }
  }
  return by;
}

/** The films of [list] the library has, in the order of [list]; a film kept in several qualities stands once. */
export function inLibrary(list: readonly Known[], index: TitleIndex, but?: Item): Item[] {
  const out: Item[] = [], self = but ? plainName(askedTitles(but.name).titles[0] ?? but.name) : null, selfYear = but ? askedTitles(but.name, but.year).year : null;
  for (const k of list) {
    if (self !== null && k.names.indexOf(self) >= 0 && (selfYear === null || k.year === null || Math.abs(k.year - selfYear) <= 1)) continue;
    let hit: Item | undefined;
    for (const n of k.names) {
      hit = (index.get(n) ?? []).filter((it) => {
        const y = askedTitles(it.name, it.year).year;
        return y === null || k.year === null || Math.abs(y - k.year) <= 1;
      })[0];
      if (hit) break;
    }
    if (!hit || hit === but || out.some((x) => x.id === (hit as Item).id)) continue;
    const art = hit.poster ? undefined : knownPoster(k);
    out.push(art ? { ...hit, poster: art } : hit);
    if (out.length === MOST) break;
  }
  return out;
}

/** What an actor played in, the best known first: TMDB gives films and shows in one list. */
export function creditsOf(type: ArtKind, body: unknown): Known[] {
  const cast = (body as { cast?: unknown } | null)?.cast;
  if (!Array.isArray(cast)) return [];
  const mine = (cast as Array<Record<string, unknown>>).filter((o) => o && o.media_type === type)
    .sort((a, b) => (Number(b.vote_count) || 0) - (Number(a.vote_count) || 0));
  return filmsOf(type, { results: mine });
}

const indexes = new WeakMap<object, Partial<Record<VodKind, Promise<TitleIndex>>>>();
function indexOf(source: VodSource, kind: VodKind): Promise<TitleIndex> {
  const kept = indexes.get(source) ?? {};
  indexes.set(source, kept);
  const had = kept[kind];
  if (had) return had;
  const work = Promise.resolve(kind === "movie" ? source.movies(null) : source.shows(null)).then((l: readonly Item[]) => titleIndex(l));
  kept[kind] = work;
  work.catch(() => { delete kept[kind]; });
  return work;
}

const BUDGET = "skmate.tmdbMoreBudget.v1";
const answers = new Map<string, Promise<unknown>>();
/** One answer of TMDB, kept for the run; null when there is none. */
function get(path: string, s: Ask): Promise<unknown> {
  const key = keyFor(s), lang = langFor(s), id = `${lang}|${path}`;
  if (!s.metadataOn || !key) return Promise.resolve(null);
  const had = answers.get(id);
  if (had) return had;
  if (key.metered && !spend(typeof localStorage !== "undefined" ? localStorage : null, Date.now(), BUDGET)) return Promise.resolve(null);
  const work = askTmdb(`${path}${path.indexOf("?") < 0 ? "?" : "&"}language=${encodeURIComponent(lang)}&api_key=${encodeURIComponent(key.key)}`)
    .then((r) => (r && r.ok ? r.json() as Promise<unknown> : null)).catch(() => null)
    .then((v) => { if (v === null) answers.delete(id); return v; });
  if (answers.size >= 60) answers.delete(answers.keys().next().value as string);
  answers.set(id, work);
  return work;
}

const artOf = (kind: VodKind): ArtKind => (kind === "movie" ? "movie" : "tv");
const other = (kind: VodKind): VodKind => (kind === "movie" ? "series" : "movie");

/** The films and shows of the library an actor plays in, those of [kind] first. */
export async function filmsOfActor(person: number, item: Item, kind: VodKind, source: VodSource, s: Ask): Promise<Found[]> {
  const body = await get(`person/${person}/combined_credits`, s);
  const of = async (k: VodKind): Promise<Found[]> => {
    const list = creditsOf(artOf(k), body);
    if (list.length === 0) return [];
    const index = await indexOf(source, k).catch(() => null);
    return index ? inLibrary(list, index, k === kind ? item : undefined).map((x) => ({ item: x, kind: k })) : [];
  };
  const [mine, rest] = await Promise.all([of(kind), of(other(kind))]);
  return mine.concat(rest).slice(0, MOST);
}

/** The rows under the page, those with something in them. [id]: the film at TMDB, null when it is not known there. */
export async function moreOf(id: number | null, item: Item, kind: VodKind, source: VodSource, s: Ask): Promise<MoreRow[]> {
  const type = artOf(kind), rows: MoreRow[] = [];
  const add = (row: MoreRow["id"], name: string | null, items: readonly Item[], least: number) => {
    const fresh = items.filter((x) => !rows.some((r) => r.items.some((f) => f.item.id === x.id)));
    if (fresh.length >= least) rows.push({ id: row, name, items: fresh.slice(0, MOST).map((x) => ({ item: x, kind })) });
  };
  if (id !== null) {
    const body = (await get(`${type}/${id}?append_to_response=recommendations,similar`, s)) as { recommendations?: unknown; similar?: unknown; genres?: Array<{ id: number }>; belongs_to_collection?: { id?: number } | null } | null;
    const index = body ? await indexOf(source, kind).catch(() => null) : null;
    if (body && index) {
      const parts = body.belongs_to_collection?.id ? (await get(`collection/${body.belongs_to_collection.id}`, s)) as { parts?: unknown } | null : null;
      if (parts) add("parts", null, inLibrary(filmsOf(type, { results: parts.parts }).sort((a, b) => (a.year ?? 9999) - (b.year ?? 9999)), index, item), 1);
      const like = filmsOf(type, body.recommendations).concat(filmsOf(type, body.similar));
      let mine = inLibrary(like, index, item);
      const genres = (body.genres ?? []).slice(0, 2).map((g) => g.id).join(",");
      if (mine.length < FEW && genres) {
        const pages = await Promise.all([1, 2, 3].map((n) => get(`discover/${type}?with_genres=${genres}&sort_by=vote_count.desc&include_adult=false&page=${n}`, s)));
        mine = inLibrary(pages.reduce<Known[]>((all, p) => all.concat(filmsOf(type, p)), like), index, item);
      }
      add("like", null, mine, 1);
    }
  }
  if (item.category) {
    const [names, all] = await Promise.all([source.categories(kind), kind === "movie" ? source.movies(item.category) : source.shows(item.category)]).catch(() => [[], []] as [never[], never[]]);
    const name = names.filter((c) => c.id === item.category)[0]?.name;
    // Those after this one in the playlist's own order: every film of a category shows others.
    const list = all as readonly Item[], at = list.findIndex((x) => x.id === item.id);
    if (name) add("category", name, list.slice(at + 1).concat(list.slice(0, Math.max(0, at))).slice(0, MOST * 2), LEAST_OF_CATEGORY);
  }
  return rows;
}
