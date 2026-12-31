import { clipTitle } from "./clipTitle";
import type { Episode, Movie, Show } from "@skmate/core";
import { useEffect, useState } from "preact/hooks";
import { FILMS, isFilmId } from "./films";
import { during } from "../platform/smooth";
import { askedTitles, plainName } from "./filmFacts";
import { isAdultCategory } from "@skmate/core";
import type { VodSource } from "./library";
import { scoped } from "./scope";
import { tenOf, topItems } from "./kinoTop";
import { askHall, HALL, hallWay } from "./kinoWays";
import { knowRutube, lookRutube, onTube, rutubeHere, rutubeOf, sitesHere, tubeClosed } from "./rutube";

/*
 * The film hall every device has, whatever playlist is open: one list from SkMate's server, kept, and read again when it changed.
 * Its films come from two kinds of places: the studios' own channels, played in YouTube's embedded player, and free
 * films of the Internet Archive, played as any film. The list alone is asked; a picture loads when its row is near.
 * The libraries the viewer added stand among them: a list of well-known films tells their genre, country and studio.
 */

export interface KinoFilm { id: string; k: "m" | "s"; n: string; /** A channel's title as it is written there: series and parts are told by it. */ raw?: string; y: number; g: string[]; c: string[]; m: number | null; r: number | null; v: number; /** How much it is looked for now: 1000 and more for the films of this week. */ h?: number; p: string; b: string | null; d: string; s: string; o?: string[]; x?: string[]; yt?: string[]; u?: string[]; /** The provider's category, by name; [a]: one for adults, shown only when it is asked for. */ f?: string; a?: boolean; /** Links of several kinds, as [clipOf] reads them. */ l?: string[]; /** The same videos on Rutube, in step with them ("web:address" or ""), for where YouTube is closed. */ rt?: string[]; /** Their pictures on Rutube, in step too. */ rp?: string[]; /** Its library: "mine" is what SkMate's author added by hand, "tube" a channel's video. */ w?: string; /** Of a video: its seconds and its month. */ t?: number; at?: string }
/** A film in one part is a [Movie], in several a [Show] whose [film] says TMDB knows it as one film. */
export type KinoItem = (Movie | Show) & { film?: boolean; kino: KinoFilm };
export interface KinoRow { id: string; name: string; look: "poster" | "wide" | "top" | "big"; items: KinoItem[]; /** The row of a YouTube channel: its last card opens all of its videos. */ tube?: KinoTube }
/** A YouTube channel: its newest videos come with the list, the others by pages as the viewer goes down. */
export interface KinoTube { id: string; name: string; count: number; items: KinoItem[]; /** What it is about, by the server. */ genres?: string[]; /** Films the author put into the same category, before the videos. */ films?: KinoItem[]; /** Its videos that are on Rutube: how many, and the newest of them. */ ru?: { count: number; items: KinoItem[] }; /** Where YouTube is closed: the same channel with all of its videos. */ was?: KinoTube }
/** A studio (its mark) or a collection (a still of its best film): OK shows its films alone. */
export interface KinoTile { id: string; name: string; pic: string; of: "studio" | "set"; /** The posters of its three best films. */ fan?: string[]; /** How many titles, and how many of them are series. */ n?: number; shows?: number }
export interface KinoTiles { id: string; name: string; look: "studio" | "tile" | "fan"; tiles: KinoTile[] }
/** [group]: "ru" for the studios of the USSR and Russia, "kid" for those of children's films. */
export interface KinoMark { id: string; name: string; pic: string; group?: string }
export interface KinoHall { /** Films of any year: where YouTube is closed most of what plays is older than `since`. */ every?: KinoItem[]; /** The categories the author filled: a channel, one of his own, or one of ours ("comedy") with something added. */ tubes?: KinoTube[]; /** The order of all categories, the hidden ones and the renamed, as the author set them. */ order?: string[]; hid?: string[]; names?: Record<string, string>; films: KinoItem[]; /** The most watched, in their places (kinoTop.ts). */ top?: KinoItem[]; studios: KinoMark[]; sets: Array<{ id: string; name: string; look: string }> }
export type KinoOrder = "known" | "new" | "old" | "best" | "az";
export interface KinoPick { type: "all" | "movies" | "series" | "toons" | "clips"; genre: string | null; decade: number | null; country: string | null; studio: string | null; set: string | null; /** A YouTube channel opened whole. */ tube?: string | null; from: string | null; /** A category of the viewer's own playlists, or [FAVS]. */ cat: string | null; order: KinoOrder }
export const NO_PICK: KinoPick = { type: "all", genre: null, decade: null, country: null, studio: null, set: null, tube: null, from: null, cat: null, order: "known" };
/** Where the films of the open playlist come from, and the films marked as favourites among the categories. */
export const HERE = "here", FAVS = "\u2665";

const SERVER = HALL, ADDRESS = `${SERVER}v1.json`, KNOWN = `${SERVER}known.json`, KEPT = "skmate.kino.v1";
const MARK = "f:kino:";
/** The same place the films of other playlists keep their progress in. */
export const KINO_PLACE = FILMS;
export const isKino = (id: string): boolean => id.slice(0, MARK.length) === MARK;
/** "yt:key" plays in YouTube's player, "web:address" in the player of its site. */
export const clipOf = (url: string): string | null => (url.slice(0, 3) === "yt:" ? url.slice(3) : url.slice(0, 4) === "web:" ? url.slice(4) : null);
/** The studios' marks, made to be read on a dark card. */
const MARKS = SERVER.replace(/kino\/$/, "logo/kn-");
/** A programme that TMDB does not know has a picture of its own site. */
const picture = (size: string, path: string) => /^https?:/.test(path) ? path : `https://image.tmdb.org/t/p/${size}${path}`;
export const kindOf = (it: KinoItem): "movie" | "series" => ("url" in it ? "movie" : "series");
/** The still of a large card, 600 px of the design: 780 px are enough for it everywhere but on a screen finer than Full HD, and take a third of the memory. */
export const bigStill = (wide: number = typeof screen === "undefined" ? 0 : screen.width * (window.devicePixelRatio || 1)): "w780" | "w1280" => (wide > 1920 ? "w1280" : "w780");
export const stillOf = (it: KinoItem, size = "w780"): string | undefined => (it.kino?.b ? picture(size, it.kino.b) : undefined);

const urls = (f: KinoFilm): string[] => f.l ?? (f.yt ? f.yt.map((k) => `yt:${k}`) : f.u ?? []);
export function toItem(f: KinoFilm): KinoItem {
  const all = urls(f);
  knowRutube(all, f.rt, f.rp);
  const base = { id: MARK + f.id, name: f.n, category: f.g[0] ?? "", poster: picture("w342", f.p), plot: f.d, year: f.y, ...(f.r ? { rating: f.r } : {}), kino: f };
  return f.k === "m" && all.length === 1 ? { ...base, url: all[0] as string } : { ...base, film: f.k === "m" };
}
/** One kept from an earlier run, to be watched on: where its videos are on Rutube is said again. */
export const remindRutube = (it: object | undefined): void => { const f = (it as { kino?: KinoFilm } | undefined)?.kino; if (f?.rt) knowRutube(urls(f), f.rt, f.rp); };
const ON_RUTUBE = /^web:https:\/\/rutube\.ru\//;
const plays = (url: string): boolean => (url.slice(0, 3) === "yt:" ? !tubeClosed() || (rutubeHere() && rutubeOf(url.slice(3)) !== null) : rutubeHere() || !ON_RUTUBE.test(url));
/** Something of it can be watched here: what stands on a site alone that does not play here (rutube.ts) is shown nowhere. A film of the viewer's own playlist always can. */
export function playsHere(it: object): boolean {
  const f = (it as { kino?: KinoFilm }).kino;
  if (!f || (!tubeClosed() && rutubeHere())) return true;
  const all = urls(f);
  if (all.length === 0 || all.some(plays)) return true;
  remindRutube(it);
  return all.some(plays);
}
export const partsOf = (it: KinoItem): Episode[] => urls(it.kino).map((url, i) => ({ id: `${it.id}:${i + 1}`, season: 1, episode: i + 1, title: "", url }));

/** The videos of a list; [rt] goes in step with it, as in a film. */
const clipsOf = (list: readonly Clip[], rt: string[] | undefined, rp: string[] | undefined, all: string[] | undefined, channel: string): KinoItem[] => list.map((v, i) => clipItem(v, all, channel, rt?.length === list.length ? rt[i] : "", rp?.length === list.length ? rp[i] : ""));
/** A video of a channel as the server lists it: its key, name, seconds and "2026-12" or, of an old one, "2024". */
type Clip = [string, string, number, string, string?];
const TUBE = "tube";
export function clipItem([key, name, seconds, at, own]: Clip, all: string[] = [], channel = "", rt = "", rp = ""): KinoItem {
  // In a category of several channels each video says what its channel is about.
  const genres = own === undefined ? all : own.split(",").filter(Boolean);
  // The still of 480x360 has dark bands above and below, which a wide card cuts off to the pixel.
  const small = `https://i.ytimg.com/vi/${key}/hqdefault.jpg`, large = `https://i.ytimg.com/vi/${key}/maxresdefault.jpg`;
  return toItem({ id: `${TUBE}-${key}`, k: "m", n: clipTitle(name, channel), raw: name, y: Number(at.slice(0, 4)) || 0, at, t: seconds, g: genres, c: [], m: Math.max(1, Math.round(seconds / 60)), r: null, v: 0, p: small, b: large, d: "", s: "studios", w: TUBE, yt: [key], ...(rt ? { rt: [rt], rp: [rp] } : {}) });
}
/** A video of a channel is no film: no film's facts are asked for it. */
export const isClip = (it: object): boolean => (it as { kino?: KinoFilm }).kino?.w === TUBE;

const asked = (url: string): Promise<string> => askHall(url.slice(SERVER.length));
/** One of the hall's files on the server by its name. */
export const askServer = askHall;
const twoOf = (n: number): string => (n < 10 ? `0${n}` : String(n));
/** 3216 seconds as "53:36". */
export const lengthOf = (s: number): string => { const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60; return `${h ? `${h}:${twoOf(m)}` : m}:${twoOf(s % 60)}`; };
let kept: Promise<KinoHall> | null = null;
const read = (text: string): KinoHall => {
  const got = JSON.parse(text) as { films: KinoFilm[]; since?: number; top?: string[]; studios?: string[][]; sets?: string[][]; tubes?: Array<{ id: string; n: string; c: number; g?: string[]; f?: string[]; v: Clip[]; rt?: string[]; rp?: string[]; rn?: number; rv?: Clip[]; rvt?: string[]; rvp?: string[] }>; rows?: string[]; hid?: string[]; names?: Record<string, string> };
  const byId = new Map(got.films.map((f) => [f.id, f] as const)), since = got.since ?? 0;
  const every = got.films.filter((f) => f.id && f.n && f.p && urls(f).length > 0).map(toItem);
  return {
    // A film the author chose himself is shown whatever its year.
    tubes: (got.tubes ?? []).map((x) => ({ id: x.id, name: x.n, count: x.c, genres: x.g ?? [], items: clipsOf(x.v, x.rt, x.rp, x.g, x.n), ...(x.rn && x.rv ? { ru: { count: x.rn, items: clipsOf(x.rv, x.rvt, x.rvp, x.g, x.n).filter((it) => it.kino.rt) } } : {}), films: (x.f ?? []).map((id) => byId.get(id)).filter((f): f is KinoFilm => !!f && !!f.p && urls(f).length > 0).map(toItem) })),
    ...(got.rows ? { order: got.rows, hid: got.hid ?? [], names: got.names ?? {} } : {}),
    // The server says how old a film may be: the list itself is the same for every version of the app.
    films: every.filter((it) => it.kino.y >= since), every,
    top: topItems(got.top, byId, toItem),
    studios: (got.studios ?? []).map((x) => ({ id: x[0] as string, name: x[1] as string, pic: x[2] ? `${MARKS}${x[0]}.png` : "", group: x[3] ?? "" })),
    sets: (got.sets ?? []).map((x) => ({ id: x[0] as string, name: x[1] as string, look: x[2] as string })),
  };
};
/** The server's mark of the list in [kept]: it changes the moment a film is added to the list or taken out of it. */
let mark = "", news: Promise<KinoHall | null> | null = null;
const keep = (v: string, text: string): void => { try { localStorage.setItem(KEPT, JSON.stringify({ v, text })); } catch { /* no room: asked at the next start */ } };
/** The hall's own list: the kept one at once, the server's when there is none. What changed since comes by [kinoNews]. */
export function kinoHall(ask: (url: string) => Promise<string> = asked): Promise<KinoHall> {
  if (!kept) kept = during("download", (async () => {
    try {
      const had = JSON.parse(localStorage.getItem(KEPT) ?? "null") as { v?: string; text: string } | null;
      if (had) { const hall = read(had.text); mark = had.v ?? ""; return hall; }
    } catch { /* asked again */ }
    const text = await ask(ADDRESS), hall = read(text);
    keep("", text);
    return hall;
  })().catch((e: unknown) => { kept = null; throw e; }));
  return kept.then(shown);
}
/** Asks for the list's mark, a few bytes, and for the list only when that is another one. Null: nothing new. */
export function kinoNews(ask: (url: string) => Promise<string> = asked): Promise<KinoHall | null> {
  if (!news) news = during("download", (async () => {
    await kinoHall(ask).catch(() => null);
    const { v } = JSON.parse(await ask(`${SERVER}version`)) as { v?: string }, from = hallWay();
    if (!v || v === mark) return null;
    const text = await ask(`${ADDRESS}?v=${v}`), hall = read(text);
    // The mark of one place and the list of the other: they may differ in age, and the next question goes to one of them.
    if (hallWay() !== from) return null;
    mark = v;
    kept = Promise.resolve(hall);
    keep(v, text);
    return shown(hall);
  })().then((x) => { news = null; return x; }, (e: unknown) => { news = null; throw e; }));
  return news;
}

/** The videos of a channel page by page, kept while the app runs: Back to it shows them at once. */
const pages = new Map<string, { of: string; items: KinoItem[]; page: number; asking: Promise<void> | null }>();
/** Another number of videos, or another one first (the author moved the channels): the pages are read anew. */
const likeness = (x: KinoTube): string => `${x.count}|${x.items[0]?.id ?? ""}`;
const allHere = (x: KinoTube): readonly KinoItem[] => { const had = pages.get(x.id); return had && had.of === likeness(x) && had.items.length > 0 ? had.items : x.items; };
const cut = new WeakMap<readonly KinoItem[], { way: string; own: KinoItem[] }>();
export function tubeHere(x: KinoTube): readonly KinoItem[] {
  if (!x.was) return allHere(x);
  const all = allHere(x.was);
  const way = sitesHere();
  let had = cut.get(all);
  if (had?.way !== way) cut.set(all, had = { way, own: all.filter(playsHere) });
  const own = (had as { own: KinoItem[] }).own;
  return own.length >= x.items.length ? own : x.items;
}
/** Every video of the channel is here. */
export const tubeWhole = (x: KinoTube): boolean => allHere(x.was ?? x).length >= (x.was ?? x).count;
/** All of a category that is here: the author's films, then the videos. */
export const shelfHere = (x: KinoTube): readonly KinoItem[] => (x.films?.length ? x.films.concat(tubeHere(x)) : tubeHere(x));
/** Reads the next page of a channel; false when everything is here. */
export async function tubeMore(x: KinoTube, ask: (url: string) => Promise<string> = asked): Promise<boolean> {
  // Of a page there may be nothing to show: such a channel is read whole.
  if (x.was) { await tubeAll(x, ask); return false; }
  let had = pages.get(x.id);
  if (!had || had.of !== likeness(x)) pages.set(x.id, had = { of: likeness(x), items: [], page: 0, asking: null });
  const now = had;
  if (now.items.length >= x.count) return false;
  now.asking ??= ask(`${SERVER}tube-${x.id}-${now.page}.json`).then((text) => {
    const seen = new Set(now.items.map((it) => it.id)), { v: got, rt, rp } = JSON.parse(text) as Page;
    now.items = now.items.concat(clipsOf(got, rt, rp, x.genres, x.name).filter((it) => !seen.has(it.id)));
    now.page++;
    if (got.length === 0) now.of = "";
  }).then(() => { now.asking = null; }, (e: unknown) => { now.asking = null; throw e; });
  await now.asking;
  return now.items.length < x.count;
}

/** All the videos of a channel at once: for its middle, its end and a search through it. */
export async function tubeAll(one: KinoTube, ask: (url: string) => Promise<string> = asked): Promise<void> {
  const x = one.was ?? one;
  if (tubeWhole(x)) return;
  const { v: got, rt, rp } = JSON.parse(await ask(`${SERVER}tube-${x.id}-all.json`)) as Page;
  if (got.length > 0) pages.set(x.id, { of: likeness(x), items: clipsOf(got, rt, rp, x.genres, x.name), page: Math.ceil(got.length / 60), asking: null });
}
/*
 * Where YouTube is closed or Rutube does not play (rutube.ts), the hall is given out without what stands on it alone, here and nowhere else:
 * the rows, the tiles, their counts, the search and what plays next are all made of what is given out.
 */
interface Page { v: Clip[]; rt?: string[]; rp?: string[] }
const cutHalls = new WeakMap<KinoHall, { way: string; hall: KinoHall }>();
function shown(hall: KinoHall): KinoHall {
  const shut = tubeClosed(), way = sitesHere(), had = cutHalls.get(hall);
  if (!shut && rutubeHere()) return hall;
  if (had?.way === way) return had.hall;
  const videos = (x: KinoTube): Partial<KinoTube> => (!shut ? {} : rutubeHere() ? { items: x.ru?.items ?? [], count: x.ru?.count ?? 0, was: x } : { items: [], count: 0, was: x });
  const now: KinoHall = {
    // Any year only where YouTube is closed: there little is left.
    ...hall, films: (shut ? hall.every ?? hall.films : hall.films).filter(playsHere), top: (hall.top ?? []).filter(playsHere),
    tubes: (hall.tubes ?? []).map((x): KinoTube => ({ ...x, ...videos(x), films: (x.films ?? []).filter(playsHere) })).filter((x) => x.items.length + (x.films?.length ?? 0) > 0),
  };
  cutHalls.set(hall, { way, hall: now });
  return now;
}
/** Tells that the hall is to be taken anew: YouTube closed here or opened, Rutube plays or no longer. */
export const onHall = onTube;
/** Once a day on a TV: does Rutube's player open there by now. One of the hall's own films is what it is asked with. */
export const tryRutube = (calm?: () => boolean): Promise<void> => lookRutube(async () => {
  await kinoHall();
  const all = await kept, one = (all?.every ?? []).map((it) => urls(it.kino).concat(it.kino.rt ?? []).find((x) => ON_RUTUBE.test(x))).find((x) => !!x);
  return one ? one.slice(4) : null;
}, kinoNews, Date.now(), calm);

/** The same video stands in one of the channels. */
export const isKnownClip = (hall: Pick<KinoHall, "tubes">, it: KinoItem): boolean => "url" in it && (hall.tubes ?? []).some((x) => tubeHere(x).some((v) => (v as Movie).url === (it as Movie).url));
/** What was begun, once each: a video known both by its channel and by hand, or renamed since, is one video. */
export function begunOnce<T extends { item: object }>(list: readonly T[]): T[] {
  const seen = new Set<string>();
  return list.filter((r) => { const url = (r.item as { url?: string }).url; if (!url) return true; if (seen.has(url)) return false; seen.add(url); return true; });
}

export const kinoFilms = (): Promise<KinoItem[]> => kinoHall().then((h) => h.films);

/** Of the hall's own places: the studios' channels and the free films. A viewer's library goes by its playlist's id. */
export const OURS = ["studios", "world"] as const;
const OFF = "skmate.kinoOff.v1", heard = new Set<() => void>();
export const kinoOff = (): string[] => { try { const x = JSON.parse(localStorage.getItem(scoped(OFF)) ?? "[]") as unknown; return Array.isArray(x) ? (x as string[]) : []; } catch { return []; } };
export function setKinoOff(id: string, off: boolean): void {
  const rest = kinoOff().filter((x) => x !== id);
  try { localStorage.setItem(scoped(OFF), JSON.stringify(off ? [...rest, id] : rest)); } catch { /* for this time only */ }
  heard.forEach((f) => f());
}
export function useKinoOff(): string[] {
  const [off, set] = useState(kinoOff);
  useEffect(() => { const f = () => set(kinoOff()); heard.add(f); return () => { heard.delete(f); }; }, []);
  return off;
}

/** A well-known film: kind, name, original name, year, genres, countries, mark, votes, poster, still, studios, collections. */
export type KnownFilm = ["m" | "s", string, string | 0, number, string[], string[], number, number, string, string | 0, string[], string[], number?];
let index: Promise<Map<string, KnownFilm[]>> | null = null;
export function indexOf(films: readonly KnownFilm[]): Map<string, KnownFilm[]> {
  const by = new Map<string, KnownFilm[]>();
  for (const f of films) for (const n of f[2] ? [f[1], f[2]] : [f[1]]) { const k = f[0] + plainName(n), l = by.get(k); if (l) l.push(f); else by.set(k, [f]); }
  return by;
}
const knownFilms = (): Promise<Map<string, KnownFilm[]>> => (index ??= asked(KNOWN).then((x) => (atHand = indexOf((JSON.parse(x) as { films: KnownFilm[] }).films))).catch(() => { index = null; return new Map(); }));
let atHand: ReadonlyMap<string, KnownFilm[]> | null = null;
/** What the list of well-known films says of a playlist's film, once that list is here; it is not asked for by this. */
export const knownHere = (it: Movie | Show): Movie | Show => ((it as { kino?: KinoFilm }).kino || !atHand ? it : { ...it, kino: ownItem(it, atHand).kino } as KinoItem);
/** One film of a viewer's library as the hall shows it; its id, link and progress stay its own. */
export function ownItem(it: Movie | Show, known: ReadonlyMap<string, KnownFilm[]>): KinoItem {
  const k = "url" in it ? "m" : "s", said = askedTitles(it.name, it.year ?? null), y = said.year ?? 0;
  let f: KnownFilm | undefined;
  for (const n of said.titles) { f = (known.get(k + plainName(n)) ?? []).find((x) => !y || Math.abs(x[3] - y) <= 1); if (f) break; }
  const mark = it.rating && it.rating <= 10 ? it.rating : null, at = isFilmId(it.id) ? it.id.lastIndexOf("@") : -1;
  return { ...it, name: f ? f[1] : (said.titles[0] ?? it.name), ...(it.poster || !f ? {} : { poster: picture("w342", f[8]) }),
    kino: { id: it.id, k, n: it.name, y: f ? f[3] : y, g: f ? f[4] : [], c: f ? f[5] : [], m: null, r: f ? f[6] || null : mark, v: f ? f[7] : 0, p: f ? f[8] : "", b: f && f[9] ? f[9] : null, d: "", s: at < 0 ? HERE : it.id.slice(at + 1), o: f ? f[10] : [], x: f ? f[11] : [], h: f ? f[12] ?? 0 : 0 } };
}
const pause = () => new Promise<void>((r) => setTimeout(r, 0));
const owned = new WeakMap<VodSource, Promise<KinoItem[]>>();
/** The viewer's libraries for the hall, made once and in short slices: the keys stay quick with a hundred thousand films. */
export function ownFilms(source: VodSource): Promise<KinoItem[]> {
  const had = owned.get(source);
  if (had) return had;
  const work = during("download", (async () => {
    const names = (kind: "movie" | "series") => source.categories(kind).then((l) => new Map(l.map((c) => [c.id, c.name] as const)), () => new Map<string, string>());
    const [m, s, known, mc, sc] = await Promise.all([source.movies(null), source.shows(null), knownFilms(), names("movie"), names("series")]);
    const out: KinoItem[] = [];
    let from = Date.now();
    for (const list of [m, s] as Array<Array<Movie | Show>>) for (const it of list) {
      const one = ownItem(it, known), folder = (list === m ? mc : sc).get(it.category);
      if (folder) { one.kino.f = folder; if (isAdultCategory(folder)) one.kino.a = true; }
      out.push(one);
      if (Date.now() - from > 10) { await pause(); from = Date.now(); }
    }
    return out;
  })().catch((e: unknown) => { owned.delete(source); throw e; }));
  owned.set(source, work);
  return work;
}

/** A snowy evening in the plot does not make these a New Year film. */
const DARK = ["ужасы", "криминал", "военный", "триллер", "история"], WARM = ["комедия", "семейный", "мультфильм", "фэнтези", "мелодрама"];
const has = (it: KinoItem, g: string) => it.kino.g.indexOf(g) >= 0;
const toon = (it: KinoItem) => has(it, "мультфильм");
/** What is loved: the mark weighs as much as those who gave it. */
const worths = new WeakMap<KinoItem, number>();
const worth = (it: KinoItem): number => { let n = worths.get(it); if (n === undefined) worths.set(it, n = (it.kino.r ?? 0) * Math.log(2 + it.kino.v)); return n; };
export function ordered(items: readonly KinoItem[], order: KinoOrder): KinoItem[] {
  const by: Record<KinoOrder, (a: KinoItem, b: KinoItem) => number> = {
    known: (a, b) => worth(b) - worth(a), new: (a, b) => b.kino.y - a.kino.y, old: (a, b) => a.kino.y - b.kino.y,
    best: (a, b) => (b.kino.r ?? 0) - (a.kino.r ?? 0) || b.kino.v - a.kino.v, az: (a, b) => a.name.localeCompare(b.name),
  };
  return items.slice().sort(by[order]);
}
export function picked(items: readonly KinoItem[], p: KinoPick, marked: (it: KinoItem) => boolean = () => false): KinoItem[] {
  return ordered(items.filter((it) => (p.cat === null ? !it.kino.a : p.cat === FAVS ? marked(it) : it.kino.f === p.cat) && (p.type === "all" || (p.type === "clips" ? isClip(it) : p.type === "toons" ? toon(it) : !isClip(it) && !toon(it) && (p.type === "series") === (it.kino.k === "s")))
    && (p.genre === null || has(it, p.genre)) && (p.decade === null || Math.floor(it.kino.y / 10) * 10 === p.decade) && (p.country === null || it.kino.c.indexOf(p.country) >= 0) && (p.studio === null || (it.kino.o ?? []).indexOf(p.studio) >= 0)
    && (p.set === null || (it.kino.x ?? []).indexOf(p.set) >= 0) && (p.from === null || it.kino.s === p.from)), p.order);
}
export const isPicked = (p: KinoPick): boolean => p.type !== "all" || p.genre !== null || p.decade !== null || p.country !== null || p.studio !== null || p.set !== null || p.from !== null || p.cat !== null || p.order !== "known";
/** The values a filter offers, the most common first; a value of one or two films is no choice. */
export function choices<T extends string | number>(items: readonly KinoItem[], of: (it: KinoItem) => readonly T[], least = 3): T[] {
  const n = new Map<T, number>();
  for (const it of items) for (const v of of(it)) n.set(v, (n.get(v) ?? 0) + 1);
  return Array.from(n.entries()).filter(([, c]) => c >= least).sort((a, b) => b[1] - a[1]).map(([v]) => v);
}

const FILED = 12, LEAST = 6, MOST = 20, TILES = 40, FAN = 3;
/** One film in several qualities, or in two libraries, stands in a row once. */
const twin = (it: KinoItem) => `${it.name.toLowerCase()}|${it.kino.y}`;
/** From the middle of December to the middle of January. */
const holidays = (d: Date) => (d.getMonth() === 11 && d.getDate() > 10) || (d.getMonth() === 0 && d.getDate() < 15);
/** The rows of the first page: the ten, the studios, then genres, large pictures and collections between them. A film stands in one row only. */
export function rowsOf(items: readonly KinoItem[], words: Record<string, string>, hall: Pick<KinoHall, "studios" | "sets" | "tubes" | "order" | "hid" | "names" | "top"> = { studios: [], sets: [] }, now = new Date()): Array<KinoRow | KinoTiles> {
  const all = ordered(items.filter((it) => !it.kino.a), "known"), used = new Set<string>(), rows: Array<KinoRow | KinoTiles> = [];
  // What the author put into a category stands there and in no other row of films.
  const shelves = new Map((hall.tubes ?? []).map((x) => [x.id, x] as const)), chosen = new Map<string, string>();
  shelves.forEach((x) => (x.films ?? []).forEach((it) => { if (!chosen.has(twin(it))) chosen.set(twin(it), x.id); }));
  const add = (id: string, look: KinoRow["look"], list: readonly KinoItem[], most = MOST) => {
    const shelf = shelves.get(id), mine = shelf ? (shelf.films ?? []).concat(shelf.items).slice(0, MOST) : [];
    if (shelf && shelf.items.length > 0) look = "wide";
    const own: KinoItem[] = mine.slice(), here = new Set<string>(mine.map(twin));
    for (const it of list) {
      const one = twin(it);
      if (own.length >= most) break;
      if (used.has(one) || here.has(one) || (chosen.has(one) && chosen.get(one) !== id) || ((look === "wide" || look === "big") && !it.kino.b)) continue;
      here.add(one); own.push(it);
    }
    if (own.length < LEAST && !mine.length) return;
    here.forEach((x) => used.add(x));
    rows.push({ id, name: words[id] ?? id, look, items: own, ...(shelf ? { tube: shelf } : {}) });
  };
  interface Had { n: number; shows: number; toons: number; magic: number; heat: number; best: KinoItem | null; fan: string[]; kids: string[] }
  const count = new Map<string, Had>(), seen = new Set<string>();
  for (const it of all) {
    if (seen.has(twin(it))) continue;
    seen.add(twin(it));
    const kid = toon(it) || has(it, "семейный"), magic = has(it, "фэнтези");
    for (const k of (it.kino.o ?? []).concat(it.kino.x ?? [])) {
      let c = count.get(k);
      if (!c) count.set(k, c = { n: 0, shows: 0, toons: 0, magic: 0, heat: 0, best: null, fan: [], kids: [] });
      c.n++;
      if (it.kino.k === "s") c.shows++;
      if (kid) c.toons++;
      if (magic) c.magic++;
      if (c.n <= 5) c.heat += it.kino.h ?? 0;
      c.best ??= it.kino.b ? it : null;
      if (c.fan.length < FAN * 4 && it.poster) c.fan.push(it.poster);
      if (kid && c.kids.length < FAN * 4 && it.poster) c.kids.push(it.poster);
    }
  }
  const shown = new Set<string>(), front = new Set<string>(), stands = new Set<string>();
  const tiles = (id: string, look: KinoTiles["look"], list: KinoTile[], least = 4) => { if (list.length >= least) rows.push({ id, name: words[id] ?? id, look, tiles: list.slice(0, TILES) }); };
  const n = (id: string) => count.get(id)?.n ?? 0, share = (id: string, of: "toons" | "magic") => (count.get(id)?.[of] ?? 0) / Math.max(1, n(id));
  /** Three posters of one collection: the film in front has not stood in front of another. */
  const three = (id: string, kids: boolean): string[] => {
    const had = count.get(id), own = (kids && had && had.kids.length >= FAN ? had.kids : had?.fan) ?? [], first = own.find((x) => !front.has(x)) ?? own[0];
    if (!first) return own;
    front.add(first);
    return [first, ...own.filter((x) => x !== first)].slice(0, FAN);
  };
  /** Collections as posters over posters; one stands in one row only, the most looked for first. */
  const fans = (id: string, list: ReadonlyArray<{ id: string; name: string; studio?: boolean }>, least: number, most = MOST) => {
    const own = list.filter((x) => !stands.has(x.id) && n(x.id) >= least && (count.get(x.id)?.fan.length ?? 0) >= FAN).sort((a, b) => (count.get(b.id)?.heat ?? 0) - (count.get(a.id)?.heat ?? 0) || n(b.id) - n(a.id)).slice(0, most);
    if (own.length < 2) return;
    own.forEach((x) => stands.add(x.id));
    tiles(id, "fan", own.map((x) => ({ id: x.id, name: x.name, pic: "", of: x.studio ? "studio" as const : "set" as const, fan: three(x.id, id === "kidsets"), n: n(x.id), shows: count.get(x.id)?.shows ?? 0 })), 2);
  };
  const made = (group: string) => hall.studios.filter((s) => (s.group ?? "") === group).map((s) => ({ id: s.id, name: s.name, studio: true }));
  const looks = (look: string) => hall.sets.filter((s) => look.split(" ").indexOf(s.look) >= 0);
  /** A film is the picture of one collection only. */
  const sets = (id: string, look: string, least: number) => tiles(id, "tile", hall.sets.filter((s) => look.split(" ").indexOf(s.look) >= 0 && n(s.id) >= least).sort((a, b) => n(b.id) - n(a.id)).map((s) => {
    const best = all.find((it) => it.kino.b && !shown.has(it.kino.b) && (it.kino.x ?? []).indexOf(s.id) >= 0) ?? count.get(s.id)?.best;
    if (best?.kino.b) shown.add(best.kino.b);
    return { id: s.id, name: s.name, pic: (best && stillOf(best, "w500")) ?? "", of: "set" as const };
  }).filter((x) => x.pic));
  const world = (it: KinoItem) => it.kino.s === "world";
  const adult = all.filter((it) => !toon(it)), main = adult.filter((it) => !world(it));
  /** What is looked for this week, of what is liked; without that knowledge the order of the liked stays. */
  const ten = tenOf(hall.top);
  if (ten) { ten.forEach((it) => used.add(twin(it))); rows.push({ id: "top", name: words.top ?? "top", look: "top", items: ten }); }
  else add("top", "top", main.filter((it) => it.kino.k === "m" && (it.kino.r ?? 0) >= 6.5).sort((a, b) => (b.kino.h ?? 0) - (a.kino.h ?? 0)), 10);
  const tubes = (hall.tubes ?? []).filter((x) => /^(UC|c-)/.test(x.id) && x.items.length + (x.films?.length ?? 0) > 0).map((x): KinoRow => ({ id: `tube-${x.id}`, name: x.name, look: x.items.length > 0 ? "wide" : "poster", items: (x.films ?? []).concat(x.items).slice(0, MOST), tube: x }));
  // The first channel is what most come for; the others stand one by one between the rows of films.
  rows.push(...tubes.slice(0, 1));
  // Added by hand, the newest first: a programme no list of films knows would otherwise stand last.
  const inTube = new Set<string>();
  (hall.tubes ?? []).forEach((x) => x.items.forEach((it) => { if ("url" in it) inTube.add(it.url); }));
  const added = items.filter((it) => it.kino.w === "mine" && !it.kino.a && !("url" in it && inTube.has(it.url))).slice(0, MOST);
  if (added.length > 0) rows.push({ id: "added", name: words.added ?? "added", look: "poster", items: added });
  tiles("studios", "studio", hall.studios.filter((s) => n(s.id) >= 2).sort((a, b) => n(b.id) - n(a.id)).map((s) => ({ id: s.id, name: s.name, pic: s.pic, of: "studio" as const })), 3);
  const start = rows.length;
  if (holidays(now)) add("holiday", "big", all.filter((it) => (it.kino.x ?? []).indexOf("k-new") >= 0 && !DARK.some((g) => has(it, g)) && WARM.some((g) => has(it, g))), 12);
  fans("now", looks("now"), 3);
  add("latest", "poster", ordered(main, "new").filter((it) => it.kino.y >= now.getFullYear() - 1 && it.kino.v > 0));
  add("comedy", "poster", main.filter((it) => has(it, "комедия")));
  add("kids", "big", all.filter((it) => !world(it) && (has(it, "семейный") || toon(it))), 14);
  fans("kidsets", [...made("kid"), ...looks("set universe").filter((s) => share(s.id, "toons") >= 0.6)], 3);
  sets("sets", "theme era", 4);
  fans("home", made("ru"), 3);
  add("love", "poster", main.filter((it) => has(it, "мелодрама")));
  add("crime", "poster", main.filter((it) => has(it, "детектив") || has(it, "криминал")));
  fans("shows", looks("show"), 4, 24);
  fans("sagas", looks("universe"), 3);
  add("war", "wide", main.filter((it) => has(it, "военный")));
  fans("magic", looks("set universe").filter((s) => share(s.id, "magic") >= 0.6), 3);
  sets("lands", "land", 4);
  add("adventure", "poster", main.filter((it) => has(it, "приключения") || has(it, "боевик")));
  add("fantasy", "poster", main.filter((it) => has(it, "фантастика") || has(it, "фэнтези")));
  fans("abroad", made(""), 4);
  sets("people", "person", 3);
  add("series", "poster", adult.filter((it) => it.kino.k === "s"));
  add("world", "wide", all.filter(world));
  fans("parts", looks("set"), 3, TILES);
  add("drama", "poster", main.filter((it) => has(it, "драма")));
  add("toons", "poster", all.filter(toon));
  // What no list of films knows stands as the provider filed it.
  const filed = new Map<string, KinoItem[]>();
  for (const it of all) if (it.kino.f && it.kino.v === 0) { const l = filed.get(it.kino.f); if (l) l.push(it); else filed.set(it.kino.f, [it]); }
  Array.from(filed.entries()).sort((a, b) => b[1].length - a[1].length).slice(0, FILED).forEach(([name, list]) => add(name, "poster", list));
  // Of films only: what was added by hand has its own row, and a programme is no film.
  add("fresh", "poster", ordered(main, "new").filter((it) => it.kino.y >= 2015 && it.kino.w !== "mine"));
  add("rest", "poster", all.filter((it) => it.kino.v === 0 && it.kino.w !== "mine"));
  tubes.slice(1).forEach((x, i) => rows.splice(Math.min(rows.length, start + i * 2), 0, x));
  return hall.order ? placed(rows, hall.order, hall.hid ?? [], hall.names ?? {}) : rows;
}

/** The rows as the author set them in the bot. A row he has no word on stays after the one it stood after. */
function placed(rows: Array<KinoRow | KinoTiles>, order: string[], hid: string[], names: Record<string, string>): Array<KinoRow | KinoTiles> {
  const at = new Map(order.map((id, i) => [id, i] as const));
  let last = -1;
  return rows.map((row, i) => { const id = row.id.replace(/^tube-/, ""), own = at.get(id); if (own !== undefined && row.id === id) last = own; return { row: names[id] ? { ...row, name: names[id] as string } : row, id, own: own ?? last, i }; })
    .filter((x) => hid.indexOf(x.id) < 0).sort((a, b) => a.own - b.own || a.i - b.i).map((x) => x.row);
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
