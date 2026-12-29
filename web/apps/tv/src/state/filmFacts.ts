import { useEffect, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { OLD_TV } from "../platform/oldTv";
import { trailerButton } from "./filmExtras";
import { fold, IMAGE_BASE, keyFor, langFor, parseResults, spend, titleScore, type ArtKind, type ArtSettings, type Result } from "./tmdb";
import { askTmdb, loadPicture, searchTmdb } from "./tmdbVia";

/*
 * What the page of a film or a show says about it besides the playlist's own words: the still behind it, the slogan,
 * the age mark, the running time, the makers, the cast. Two questions to TMDB for a page (which film it is, then
 * everything about it at once), asked once the page has stood for a moment, and kept for the run of the app. The page
 * never waits for them: it opens with what the playlist has.
 */

export interface FilmFacts {
  id: number;
  type: ArtKind;
  title: string;
  tagline: string | null;
  overview: string | null;
  /** "2026-12-16": the release, or the first day on air of a show. */
  released: string | null;
  year: number | null;
  state: "released" | "soon" | "canceled" | "returning" | "ended" | null;
  minutes: number | null;
  /** Dollars; null when TMDB does not know (it says 0). */
  budget: number | null;
  age: string | null;
  rating: number | null;
  genres: string[];
  countries: Array<{ code: string; name: string }>;
  makers: string[];
  tags: string[];
  cast: Array<{ id: number | null; name: string; photo: string | null }>;
  poster: string | null;
  backdrop: string | null;
  /** Its trailers on YouTube, the likeliest first; asked for only where one can play. */
  trailers?: string[];
}
export type FactsSettings = Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage">;

const STATES: Record<string, FilmFacts["state"]> = {
  Released: "released", "Post Production": "soon", "In Production": "soon", Planned: "soon", Rumored: "soon", Pilot: "soon",
  Canceled: "canceled", Cancelled: "canceled", "Returning Series": "returning", Ended: "ended",
};
/** The country whose age mark is shown to a viewer of the language; the American one stands in for the rest. */
const AGE_OF: Record<string, string> = {
  ru: "RU", kk: "KZ", de: "DE", fr: "FR", es: "ES", it: "IT", pt: "BR", nl: "NL", sv: "SE", da: "DK", nb: "NO", hu: "HU", ko: "KR", tr: "TR", hi: "IN",
};
const CAST = 12;

type Json = Record<string, unknown>;
const list = (v: unknown): Json[] => (Array.isArray(v) ? (v as unknown[]).filter((x): x is Json => !!x && typeof x === "object") : []);
const text = (v: unknown): string | null => (typeof v === "string" && v.trim() !== "" ? v.trim() : null);
const above0 = (v: unknown): number | null => (typeof v === "number" && v > 0 ? v : null);
const names = (v: unknown): string[] => list(v).map((x) => text(x.name)).filter((x): x is string => x !== null);

/** "PG-13" and "TV-14" → "13+", "14+", "16" → "16+"; a mark without a number ("R") as it is. */
export function ageMark(raw: string | null): string | null {
  if (!raw) return null;
  const n = /\d{1,2}/.exec(raw);
  return n ? `${n[0]}+` : raw.length <= 6 ? raw : null;
}

function ageOf(type: ArtKind, o: Json, lang: string): string | null {
  const own = AGE_OF[lang.slice(0, 2)] ?? "US";
  const rows = list(((type === "movie" ? o.release_dates : o.content_ratings) as Json | undefined)?.results);
  for (const code of own === "US" ? ["US", "GB"] : [own, "US", "GB"]) {
    const row = rows.filter((r) => r.iso_3166_1 === code)[0];
    if (!row) continue;
    const mark = type === "movie" ? list(row.release_dates).map((d) => text(d.certification)).filter(Boolean)[0] : text(row.rating);
    const said = ageMark(mark ?? null);
    if (said) return said;
  }
  return null;
}

/** The studio's trailers before anyone else's, in the viewer's language before the others; a teaser when there is none. */
export function trailersOf(videos: { results?: unknown }, lang: string): string[] {
  const worth = (v: Json) => (v.type === "Trailer" ? 8 : 0) + (v.iso_639_1 === lang.slice(0, 2) ? 4 : 0) + (v.official === true ? 2 : 0) + (Number(v.size) >= 720 ? 1 : 0);
  return list(videos.results).filter((v) => v.site === "YouTube" && /^[\w-]{11}$/.test(String(v.key)) && (v.type === "Trailer" || v.type === "Teaser"))
    .sort((a, b) => worth(b) - worth(a)).slice(0, 3).map((v) => String(v.key));
}

/** One answer of TMDB's movie/{id} or tv/{id} with everything appended; null for anything else. */
export function parseFacts(type: ArtKind, body: unknown, lang: string): FilmFacts | null {
  const o = body as Json | null;
  if (!o || typeof o !== "object" || !o.id) return null;
  const released = text(type === "movie" ? o.release_date : o.first_air_date);
  const year = released ? parseInt(released.slice(0, 4), 10) : NaN;
  const words = o.keywords as Json | undefined;
  const runs = Array.isArray(o.episode_run_time) ? (o.episode_run_time as unknown[]) : [];
  return {
    id: Number(o.id),
    type,
    title: text(type === "movie" ? o.title : o.name) ?? "",
    tagline: text(typeof o.tagline === "string" ? o.tagline.replace(/^[\s"«“„]+|[\s"»”“]+$/g, "") : null),
    overview: text(o.overview),
    released: released && /^\d{4}-\d\d-\d\d$/.test(released) ? released : null,
    year: Number.isFinite(year) ? year : null,
    state: STATES[String(o.status)] ?? null,
    minutes: above0(type === "movie" ? o.runtime : runs[0]),
    budget: above0(o.budget),
    age: ageOf(type, o, lang),
    rating: above0(o.vote_average),
    genres: names(o.genres),
    countries: list(o.production_countries).map((c) => ({ code: text(c.iso_3166_1) ?? "", name: text(c.name) ?? "" })).filter((c) => c.name !== ""),
    makers: names(o.production_companies),
    tags: names(words?.keywords ?? words?.results),
    cast: list((o.credits as Json | undefined)?.cast).slice(0, CAST).map((c) => ({ id: above0(c.id), name: text(c.name) ?? "", photo: text(c.profile_path) })).filter((c) => c.name !== ""),
    poster: text(o.poster_path),
    backdrop: text(o.backdrop_path),
    ...(o.videos ? { trailers: trailersOf(o.videos as Json, lang) } : {}),
  };
}

const MARKS = /\b(?:2160p|1080p|720p|480p|4k|8k|uhd|fhd|hdr10?|hd|sd|h\.?26[45]|hevc|x26[45]|web-?dl|webrip|bdrip|blu-?ray|dub|sub|multi|imax)\b/gi;
/** A name of the playlist as the titles to ask for: "Дюна / Dune (2021) 4K" → ["Дюна", "Dune"], 2021. */
export function askedTitles(name: string, year?: number | null): { titles: string[]; year: number | null } {
  const last = /[\s.,|-]((?:19|20)\d\d)\s*$/.exec(name);
  const ends = last && Number(last[1]) <= new Date().getFullYear() + 1 ? last : null; // "Blade Runner 2049" is a name, not a year
  const inName = /[([]\s*((?:19|20)\d\d)\b[^)\]]*[)\]]/.exec(name) ?? ends;
  const bare = (ends ? name.slice(0, ends.index) : name).replace(/^\s*[A-Z]{2,3}\s*[|:-]\s+/, "").replace(/\s*[([][^)\]]*[)\]]/g, " ").replace(MARKS, " ");
  const titles = bare.split(/\s+[/|]\s+/).map((x) => x.replace(/\s+/g, " ").replace(/^[\s.,:|-]+|[\s.,:|-]+$/g, "")).filter((x) => x.length > 0);
  return { titles: titles.length > 0 ? titles.slice(0, 2) : [name.trim()], year: year ?? (inName ? Number(inName[1]) : null) };
}

/** What stands under a poster: the name without the year at its end, the year itself on the line below, once. */
export function nameAndYear(name: string, year?: number | null): { name: string; year: number | null } {
  const end = /^(.*\S)\s*[([]((?:19|20)\d\d)[)\]]\s*$/.exec(name);
  return end ? { name: end[1] as string, year: year || Number(end[2]) } : { name, year: year || null };
}

/** What is neither a letter nor a digit, by its place in the table: a 2019 TV (Chromium 63) throws on `\p{…}`. */
const SIGNS = /[\u0000-\u002F:-@[-`{-\u00A9\u00AB-\u00B4\u00B6-\u00B9\u00BB-\u00BF\u00D7\u00F7\u2000-\u206F\u2116\u2122\u2190-\u2BFF\u2E00-\u2E7F\u3000-\u3004\u3008-\u3020\u30FB\uD800-\uDFFF\uFE00-\uFE0F\uFF01-\uFF0F\uFF1A-\uFF20]+/g;
/** A name by its letters and digits alone: a playlist leaves out the colon of "Дюна: Часть вторая". */
export const plainName = (s: string): string => fold(s).replace(SIGNS, " ").trim();

/** The film meant: its name all but exactly and, where both years are known, not more than one apart; else none. */
export function pickResult(title: string, year: number | null, found: readonly Result[]): Result | null {
  let best: { r: Result; s: number } | null = null;
  const q = fold(title), plain = plainName(title);
  for (const r of found) {
    const same = plain !== "" && (plain === plainName(r.title) || (r.original !== null && plain === plainName(r.original)));
    const name = same ? 1 : titleScore(q, fold(r.title), r.original ? fold(r.original) : null);
    const apart = year !== null && r.year !== null ? Math.abs(year - r.year) : null;
    // Without the year a part of the name is not enough: "Рокки" is not «Рокки 4».
    if (apart !== null ? apart > 1 || name < 0.74 : name < 0.99) continue;
    const s = name * 10 + (apart === 0 ? 2 : 0);
    if (!best || s > best.s || (s === best.s && r.popularity > best.r.popularity)) best = { r, s };
  }
  if (best || year === null) return best?.r ?? null;
  // A Russian name in an app of another language: TMDB found the film by it, but answers with names of other letters,
  // so there is nothing to compare. The year alone decides then, and the better known film of it.
  const ru = (x: string | null) => /[а-яё]/i.test(x ?? "");
  const other = found.filter((r) => r.year === year && ru(title) !== ru(r.title) && ru(title) !== ru(r.original ?? r.title));
  return other.sort((a, b) => b.popularity - a.popularity)[0] ?? null;
}

const BUDGET = "skmate.tmdbFilmBudget.v1";
const KEPT = 60;
const cache = new Map<string, FilmFacts | null>();
const pending = new Map<string, Promise<FilmFacts | null | undefined>>();
const keyOf = (item: Movie | Show, type: ArtKind, lang: string) => `${lang}|${type}|${item.name}|${item.year ?? ""}`;

async function ask(item: Movie | Show, type: ArtKind, lang: string, key: { key: string; metered: boolean }): Promise<FilmFacts | null | undefined> {
  const store = typeof localStorage !== "undefined" ? localStorage : null;
  const may = () => !key.metered || spend(store, Date.now(), BUDGET);
  const tail = `language=${encodeURIComponent(lang)}&api_key=${encodeURIComponent(key.key)}`;
  const { titles, year } = askedTitles(item.name, item.year);
  let id: number | null = null;
  for (const title of titles) {
    if (!may()) return undefined;
    const res = await searchTmdb(`${type}?query=${encodeURIComponent(title)}&include_adult=false&${tail}`);
    if (!res || !res.ok) return undefined;
    const hit = pickResult(title, year, parseResults(type, await res.json()));
    if (hit) { id = hit.id; break; }
  }
  if (id === null) return null;
  if (!may()) return undefined;
  const more = type === "movie" ? "credits,keywords,release_dates" : "credits,keywords,content_ratings";
  const clips = trailerButton() ? `,videos&include_video_language=${encodeURIComponent(lang.slice(0, 2))},en` : "";
  const res = await askTmdb(`${type}/${id}?append_to_response=${more}${clips}&${tail}`);
  return res && res.ok ? parseFacts(type, await res.json(), lang) ?? undefined : undefined;
}

/** What TMDB knows of [item]; null: no such film there, undefined: no answer now (asked again the next time). */
export function lookupFacts(item: Movie | Show, type: ArtKind, s: FactsSettings): Promise<FilmFacts | null | undefined> {
  const key = keyFor(s);
  if (!s.metadataOn || !key) return Promise.resolve(undefined);
  const lang = langFor(s), k = keyOf(item, type, lang);
  if (cache.has(k)) return Promise.resolve(cache.get(k));
  const running = pending.get(k);
  if (running) return running;
  const work = ask(item, type, lang, key).catch(() => undefined).then((v) => {
    pending.delete(k);
    if (v !== undefined) {
      if (cache.size >= KEPT) cache.delete(cache.keys().next().value as string);
      cache.set(k, v);
    }
    return v;
  });
  pending.set(k, work);
  return work;
}

/** The still behind the page: no wider than the screen it is drawn on, and the smaller one on the oldest TVs. */
export const stillUrl = (path: string, compact: boolean): string => `${IMAGE_BASE}/${compact || OLD_TV ? "w780" : "w1280"}${path}`;
export const photoUrl = (path: string): string => `${IMAGE_BASE}/w185${path}`;
export const posterUrl = (path: string): string => `${IMAGE_BASE}/w500${path}`;

/** A page opened and left at once asks nothing. */
const SETTLE_MS = 300;

/** The facts of [item] and its still, each as soon as it is here. */
export function useFilmFacts(item: Movie | Show, type: ArtKind, s: FactsSettings, compact: boolean): { facts: FilmFacts | null; still: string | null; /** TMDB has answered, or is not to be asked. */ asked: boolean } {
  const k = keyOf(item, type, langFor(s));
  const [asked, setAsked] = useState("");
  const [got, setGot] = useState<{ k: string; facts: FilmFacts | null; still: string | null }>({ k: "", facts: null, still: null });
  useEffect(() => {
    let live = true;
    const show = (facts: FilmFacts | null | undefined) => {
      if (live) setAsked(k);
      if (!live || !facts) return;
      setGot({ k, facts, still: null });
      if (facts.backdrop) void loadPicture(stillUrl(facts.backdrop, compact)).then((from) => { if (live && from) setGot({ k, facts, still: from }); });
    };
    const kept = s.metadataOn ? cache.get(k) : null;
    if (kept) { show(kept); return () => { live = false; }; }
    const id = setTimeout(() => { void lookupFacts(item, type, s).then(show); }, SETTLE_MS);
    return () => { live = false; clearTimeout(id); };
  }, [k, compact, s.metadataOn, s.tmdbKey]);
  const done = asked === k || !s.metadataOn;
  return got.k === k ? { ...got, asked: done } : { asked: done, facts: s.metadataOn ? cache.get(k) ?? null : null, still: null };
}

/* ---------- The facts as words ---------- */

/** "16 декабря 2026 г." in the app's language; the plain date where the engine does not know the language. */
export function longDate(iso: string, lang: string): string {
  try { return new Intl.DateTimeFormat(lang, { day: "numeric", month: "long", year: "numeric", timeZone: "UTC" }).format(new Date(`${iso}T00:00:00Z`)); } catch { return iso; }
}
/** "$400 000 000", grouped as the language does. */
export function dollars(n: number, lang: string): string {
  try { return `$${n.toLocaleString(lang)}`; } catch { return `$${n}`; }
}
/** A country in the app's language ("США"), else as TMDB calls it. */
export function countryName(c: { code: string; name: string }, lang: string): string {
  try {
    const D = (Intl as unknown as { DisplayNames?: new (l: string[], o: object) => { of(code: string): string | undefined } }).DisplayNames;
    return (D && c.code ? new D([lang], { type: "region", style: "short" }).of(c.code) : undefined) ?? c.name;
  } catch { return c.name; }
}
