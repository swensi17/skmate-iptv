import { useEffect, useState } from "preact/hooks";
import { t } from "../i18n";
import { note } from "./journal";
import { loadPicture, searchTmdb, setPostersClosed } from "./tmdbVia";

/*
 * The poster and the "what it is about" of a film or a series on air, from TMDB (Android 2.5.3 ProgrammeArtLookup.kt,
 * ProgrammeArtView.kt rememberProgrammeArt, 2.5.4 peek / posters switch). Light by design: one search per title (no
 * details call), answers and misses kept for the run of the app, news, sport and talk shows never asked. A guess that
 * is not close enough shows nothing rather than a wrong film.
 *
 * The key: the viewer's own (Settings › metadata), else SkMate's, put into the build from a secret
 * (VITE_SKMATE_TMDB_KEY or the release machine's secrets file, see vite.config.ts tmdbKey) and never kept in the
 * repository. With neither, nothing is asked.
 * The built-in key is metered per TV as Android's MetadataBudget meters the shared one: 40 a minute, 150 an hour,
 * 400 a day. A key of the viewer's own is theirs and is not metered.
 */

export type ArtKind = "movie" | "tv";

/** What TMDB knows about a programme on air. */
export interface ProgrammeArt {
  /** The small poster for the lists and the info (w185: a 96–120 wide poster on a weak TV needs no more). */
  posterUrl: string;
  title: string;
  year: number | null;
  overview: string | null;
  type: ArtKind;
  /** A wide still of it, for a card that lies on its side; null when TMDB has none. */
  stillUrl?: string | null;
}

/** The settings the lookup reads (Settings: metadata on, own key, language; the posters switch). */
export interface ArtSettings {
  metadataOn: boolean;
  tmdbKey: string;
  tmdbLanguage: string;
  programmePosters: boolean;
}

export const IMAGE_BASE = "https://image.tmdb.org/t/p";
/** Smaller than Android's w342: the posters are drawn 96 and 120 wide, and a TV decodes every pixel of a JPEG. */
const POSTER_SIZE = "w185";
/** The whole-screen look (Android w780): w500 still fills the 86 % high viewer of a 1080p TV, at a third of the bytes. */
const LARGE_SIZE = "w500";
/** The recently watched cards are 184 wide. */
const STILL_SIZE = "w300";
export const largePosterUrl = (a: ProgrammeArt): string => a.posterUrl.replace(`/${POSTER_SIZE}/`, `/${LARGE_SIZE}/`);

/* ---------- ProgrammeTitle.parse: a guide title made searchable ---------- */

const MOVIE_MARK = /^\s*(?:х\/ф|х\.ф\.|худ\.\s*фильм|м\/ф|фильм|кино)\s*/i;
const TV_MARK = /^\s*(?:т\/с|т\.с\.|м\/с|сериал|телесериал|мультсериал)\s*/i;
const DOC_MARK = /^\s*(?:д\/ф|д\/с|док\.\s*фильм)\s*/i;
const AGE = /[[(]?\b\d{1,2}\+[\])]?/g;
const BRACKETS = /\s*[([][^)\]]*[)\]]/g;
const EPISODE = /(?:[.,:\s-]+(?:\d+\s*(?:-?я|-?й)?\s*)?(?:сери[яий]|сезон[аы]?|выпуск[аи]?|част[ьи]|эпизод[аы]?|episodes?|seasons?|parts?)(?![a-zа-яё]).*$)|(?:[.,:]\s*\d+\s*$)/i;
const QUOTES = /[«»"„“”]/g;
const NOT_FILMS = [
  "новост", "известия", "погода", "футбол", "хоккей", "теннис", "матч", "телемагазин", "реклама", "прямой эфир", "в эфире",
  "минут", "пусть говорят", "малахов", "место встречи", "news", "weather",
];
/** Counted only as words of their own: "ток" is in "Жестокий романс", "live" in "Oliver". */
const NOT_FILM_WORDS = ["вести", "время", "сегодня", "утро", "итоги", "ток", "live"];
/** "Автоспорт" and "Телешоу", but not "Паспорт" and "Транспорт". */
const NOT_FILM_ENDS = /(?:^|[^а-яё])(?!паспорт|транспорт)[а-яё]*(?:спорт|шоу)|sport/;
function notFilm(lower: string): boolean {
  if (NOT_FILMS.some((w) => lower.includes(w)) || NOT_FILM_ENDS.test(lower)) return true;
  const own = lower.split(/[^a-zа-яё]+/);
  return NOT_FILM_WORDS.some((w) => own.indexOf(w) >= 0);
}

export interface ProgrammeTitle { title: string; kind: ArtKind | null }

/**
 * "Х/ф «Брат 2» (16+)" → "Брат 2", a film; the age mark, the episode and anything in brackets are dropped. News,
 * sport, talk shows and the like are never films: null for them, and for a documentary.
 */
export function parseProgrammeTitle(raw: string): ProgrammeTitle | null {
  let t = raw.trim();
  let kind: ArtKind | null = null;
  if (MOVIE_MARK.test(t)) { kind = "movie"; t = t.replace(MOVIE_MARK, ""); }
  else if (TV_MARK.test(t)) { kind = "tv"; t = t.replace(TV_MARK, ""); }
  if (DOC_MARK.test(t)) return null;
  t = t.replace(AGE, " ").replace(BRACKETS, "").replace(QUOTES, "").replace(EPISODE, "")
    .replace(/\s+/g, " ").trim().replace(/[.,:\- ]+$/, "");
  if (t.length < 2) return null;
  if (kind === null && notFilm(t.toLowerCase())) return null;
  return { title: t, kind };
}

/* ---------- TitleMatchScorer ---------- */

/** Spellings that differ only on paper: ё as е, and Latin look-alikes in a Cyrillic title as Cyrillic. */
const LOOK_ALIKES: Record<string, string> = { a: "а", e: "е", o: "о", p: "р", c: "с", x: "х", y: "у" };
export function fold(text: string): string {
  const lower = text.toLowerCase().replace(/ё/g, "е");
  return /[а-я]/.test(lower) ? lower.replace(/[aeopcxy]/g, (ch) => LOOK_ALIKES[ch] ?? ch) : lower;
}

function tokenOverlap(a: string, b: string): number {
  const left = new Set(a.split(/\s+/).filter(Boolean));
  const right = new Set(b.split(/\s+/).filter(Boolean));
  if (left.size === 0 || right.size === 0) return 0;
  let both = 0;
  left.forEach((w) => { if (right.has(w)) both++; });
  return both / (left.size + right.size - both);
}

function similarity(query: string, candidate: string): number {
  const title = candidate.toLowerCase().trim();
  if (!query.trim() || !title) return 0;
  if (query === title) return 1;
  if (title.includes(query) || query.includes(title)) return 0.75;
  return tokenOverlap(query, title);
}

/** TitleMatchScorer.score without a year (a guide title has none). */
export function titleScore(query: string, localized: string, original: string | null): number {
  const q = query.toLowerCase().trim();
  return Math.max(0, Math.min(1, Math.max(similarity(q, localized), original ? similarity(q, original) : 0)));
}

/** Without "film" or "series" in the guide the title alone decides, so it has to match all but exactly. */
const EXACT_SCORE = 0.99;
const HINTED_SCORE = 0.74;

export interface Result { id: number; type: ArtKind; title: string; original: string | null; year: number | null; overview: string | null; poster: string | null; still?: string | null; popularity: number; animation: boolean }

/** TmdbProvider.parseResults: a search answer as candidates (adult ones are never taken). */
export function parseResults(type: ArtKind, body: unknown): Result[] {
  const results = (body as { results?: unknown[] } | null)?.results;
  if (!Array.isArray(results)) return [];
  const out: Result[] = [];
  for (const r of results) {
    const o = r as Record<string, unknown>;
    if (!o || o.adult === true || !o.id) continue;
    const str = (k: string) => (typeof o[k] === "string" && o[k] !== "" && o[k] !== "null" ? (o[k] as string) : null);
    const date = str(type === "tv" ? "first_air_date" : "release_date");
    const year = date ? parseInt(date.slice(0, 4), 10) : NaN;
    out.push({
      id: Number(o.id), type, title: str(type === "tv" ? "name" : "title") ?? "?", original: str(type === "tv" ? "original_name" : "original_title"),
      year: Number.isFinite(year) ? year : null, overview: str("overview"), poster: str("poster_path"),
      popularity: typeof o.popularity === "number" ? o.popularity : 0,
      // TMDB's genre 16 is Animation: a cartoon or an animated series.
      animation: Array.isArray(o.genre_ids) && (o.genre_ids as unknown[]).includes(16),
      ...(str("backdrop_path") ? { still: str("backdrop_path") } : {}),
    });
  }
  return out;
}

/** The best candidate close enough to [q], posters only; the more popular one between two equally close. */
export function bestMatch(q: ProgrammeTitle, lists: readonly Result[][]): ProgrammeArt | null {
  const needed = q.kind === null ? EXACT_SCORE : HINTED_SCORE;
  let best: { r: Result; s: number } | null = null;
  for (const list of lists) {
    for (const r of list) {
      if (!r.poster) continue;
      const s = titleScore(fold(q.title), fold(r.title), r.original ? fold(r.original) : null);
      if (s < needed) continue;
      if (!best || s > best.s || (s === best.s && r.popularity > best.r.popularity)) best = { r, s };
    }
  }
  if (!best) return null;
  const r = best.r;
  return { posterUrl: `${IMAGE_BASE}/${POSTER_SIZE}${r.poster}`, title: r.title, year: r.year, overview: r.overview, type: r.type,
    ...(r.still ? { stillUrl: `${IMAGE_BASE}/${STILL_SIZE}${r.still}` } : {}) };
}

/* ---------- The key, the allowance, the lookup ---------- */

/** SkMate's key, put in at build time (never in the repo); "" when the build has none. Letters and digits only. */
const BUILT_IN_KEY = String(typeof __SKMATE_TMDB_KEY__ !== "undefined" ? __SKMATE_TMDB_KEY__ : "").replace(/[^A-Za-z0-9]/g, "");

/** The key to ask with, and whether it is the shared one (metered); null: no key, nothing is asked. */
export function keyFor(s: Pick<ArtSettings, "tmdbKey">, builtIn: string = BUILT_IN_KEY): { key: string; metered: boolean } | null {
  const own = s.tmdbKey.trim();
  if (own) return { key: own, metered: false };
  return builtIn ? { key: builtIn, metered: true } : null;
}

const BUDGET_KEY = "skmate.tmdbBudget.v1";
const LIMITS: Array<[string, number, number]> = [["m", 60_000, 40], ["h", 3_600_000, 150], ["d", 86_400_000, 400]];

/** The cinema halls of a playlist are looked up in the background, hundreds of titles: an allowance of their own. */
const CINEMA_BUDGET_KEY = "skmate.tmdbCinemaBudget.v1";

/**
 * Android MetadataBudget: fixed windows kept in storage, so a restart does not reset the allowance. The programmes on
 * air and the cinema halls ([kept]) each have theirs: with one for both, the halls spent the whole hour's (and the
 * day's) minutes after the start, and not one poster of a programme came (#4613).
 */
export function spend(store: Pick<Storage, "getItem" | "setItem"> | null, now: number = Date.now(), kept: string = BUDGET_KEY): boolean {
  let b: Record<string, [number, number]> = {};
  try { b = JSON.parse(store?.getItem(kept) ?? "{}") as Record<string, [number, number]>; } catch { b = {}; }
  for (const [k, span, limit] of LIMITS) {
    const w = b[k];
    const start = Math.floor(now / span) * span;
    if (!w || w[0] !== start) b[k] = [start, 0];
    if ((b[k] as [number, number])[1] >= limit) return false;
  }
  for (const [k] of LIMITS) (b[k] as [number, number])[1]++;
  try { store?.setItem(kept, JSON.stringify(b)); } catch { /* full: the window holds for this run */ }
  return true;
}

/*
 * Where a poster stopped: the first time in a run each step is written in the journal, and the counts stand in the
 * report. "No posters" said nothing of whether TMDB was asked at all (#4613).
 */
const tally = { asked: 0, found: 0, unknown: 0, shown: 0, lost: 0, held: 0, silent: 0 };
const told = new Set<string>();
function stopped(at: string): void {
  if (told.has(at)) return;
  told.add(at);
  note("poster", at);
}
/** One line for the report: how far the posters of this run came. */
export const posterLine = (): string =>
  `posters: asked ${tally.asked}, found ${tally.found}, not on TMDB ${tally.unknown}, no answer ${tally.silent}, over the allowance ${tally.held}, pictures ${tally.shown}, pictures lost ${tally.lost}`;

const CACHE_SIZE = 300;
/** Answers and misses for the run of the app, by language, kind and title; the oldest go first. */
const cache = new Map<string, ProgrammeArt | null>();
/** Calls in flight, so two screens asking for one title ask TMDB once. */
const pending = new Map<string, Promise<ProgrammeArt | null | undefined>>();

/** The still (else the poster) of what is titled [title], once its picture is here; null meanwhile and for what is no film. */
export function useProgrammeStill(title: string | null, s: ArtSettings): string | null {
  const [got, setGot] = useState<{ title: string | null; url: string | null }>({ title: null, url: null });
  const lang = langFor(s), on = s.metadataOn && s.programmePosters;
  useEffect(() => {
    if (!title || !on) return;
    let live = true;
    const id = setTimeout(() => {
      if (Date.now() < downUntil) return;
      void lookupArt(title, s).then(async (art) => {
        if (!live || !art) return;
        const url = (art.stillUrl ? await loadPoster(art.stillUrl) : null) ?? await loadPoster(art.posterUrl);
        if (live && url) setGot({ title, url });
      });
    }, peekArt(title, s) ? 0 : ART_SETTLE_MS);
    return () => { live = false; clearTimeout(id); };
  }, [title, lang, on, s.tmdbKey]);
  return on && got.title === title ? got.url : null;
}

const keyOf = (lang: string, q: ProgrammeTitle) => `${lang}|${q.kind ?? ""}|${q.title.toLowerCase()}`;
const uiLanguage = () => (typeof document !== "undefined" && document.documentElement.lang) || "en";
export const langFor = (s: Pick<ArtSettings, "tmdbLanguage">) => s.tmdbLanguage.trim() || uiLanguage();

/** The art for [title] if it was already found in this run, without asking anyone (2.5.4 peek). */
export function peekArt(title: string | null | undefined, s: ArtSettings): ProgrammeArt | null {
  if (!title || !s.metadataOn) return null;
  const q = parseProgrammeTitle(title);
  return q ? cache.get(keyOf(langFor(s), q)) ?? null : null;
}

async function search(type: ArtKind, q: string, lang: string, key: string): Promise<Result[] | null> {
  const tail = `${type}?query=${encodeURIComponent(q)}&include_adult=false&language=${encodeURIComponent(lang)}&api_key=${encodeURIComponent(key)}`;
  try {
    const res = await searchTmdb(tail);
    if (!res || !res.ok) { stopped(res ? `search answered HTTP ${res.status}` : "search: no answer, straight nor through skmate"); return null; } // a limit or a server error says nothing: asked again later, never kept as a miss
    return parseResults(type, await res.json());
  } catch {
    stopped("search: the answer could not be read");
    return null;
  }
}

/** The art for a programme titled [title], null when it is not a film or series TMDB knows; undefined: ask later. */
export async function lookupArt(title: string, s: ArtSettings): Promise<ProgrammeArt | null | undefined> {
  if (!s.metadataOn) { cache.clear(); return null; }
  const q = parseProgrammeTitle(title);
  if (!q) return null;
  const lang = langFor(s);
  const k = keyOf(lang, q);
  if (cache.has(k)) { const v = cache.get(k) ?? null; cache.delete(k); cache.set(k, v); return v; }
  const key = keyFor(s);
  if (!key) { stopped("no key in this build"); return null; }
  const running = pending.get(k);
  if (running) return running;
  const work = (async () => {
    const types: ArtKind[] = q.kind === "movie" ? ["movie"] : q.kind === "tv" ? ["tv"] : ["tv", "movie"];
    if (key.metered && !types.every(() => spend(typeof localStorage !== "undefined" ? localStorage : null))) { tally.held++; stopped("search held back: the allowance is spent"); return undefined; }
    tally.asked++;
    const lists = await Promise.all(types.map((t) => search(t, q.title, lang, key.key)));
    // A call that failed (a dropped connection) says nothing: the title is asked again later.
    if (lists.some((l) => l === null)) { tally.silent++; return undefined; }
    const found = bestMatch(q, lists as Result[][]);
    if (found) tally.found++; else tally.unknown++;
    cache.set(k, found);
    if (cache.size > CACHE_SIZE) cache.delete(cache.keys().next().value as string);
    return found;
  })();
  pending.set(k, work);
  try { return await work; } finally { pending.delete(k); }
}

/**
 * A cinema channel's title (state/cinema.ts): a series it runs all day, or with [year] the one film it shows. Only an
 * all but exact name counts, and a one-word title only for a show people know (popularity), so a genre hall is never
 * taken for an obscure series of the same name. undefined: not asked now (no key, the allowance spent, no network),
 * to be asked again; null: TMDB has no such title.
 */
export async function lookupCinema(title: string, year: number | null, s: Pick<ArtSettings, "metadataOn" | "tmdbKey" | "tmdbLanguage">):
  Promise<{ type: ArtKind; poster: string | null; year: number | null; plot: string | null; name: string | null; animation: boolean } | null | undefined> {
  if (!s.metadataOn) return undefined;
  const key = keyFor(s);
  if (!key) return undefined;
  if (key.metered && !spend(typeof localStorage !== "undefined" ? localStorage : null, Date.now(), CINEMA_BUDGET_KEY)) return undefined;
  const type: ArtKind = year !== null ? "movie" : "tv";
  const lang = s.tmdbLanguage.trim() || uiLanguage();
  const extra = year !== null ? `&primary_release_year=${year}` : "";
  let body: unknown;
  try {
    const res = await searchTmdb(`${type}?query=${encodeURIComponent(title)}&include_adult=false&language=${encodeURIComponent(lang)}${extra}&api_key=${encodeURIComponent(key.key)}`);
    if (!res || !res.ok) return undefined;
    body = await res.json();
  } catch {
    return undefined;
  }
  const q = fold(title);
  const oneWord = !/\s/.test(title.trim());
  let best: Result | null = null;
  for (const r of parseResults(type, body)) {
    if (!r.poster || titleScore(q, fold(r.title), r.original ? fold(r.original) : null) < EXACT_SCORE) continue;
    if (oneWord && year === null && r.popularity < CINEMA_ONE_WORD_POPULARITY) continue;
    if (!best || r.popularity > best.popularity) best = r;
  }
  return best ? { type, poster: best.poster, year: best.year, plot: best.overview, name: best.title, animation: best.animation } : null;
}
const CINEMA_ONE_WORD_POPULARITY = 4;

/* ---------- The picture itself ---------- */

/** Posters whose picture is here, and those that did not come with the time they failed. */
const ready = new Set<string>();
const failed = new Map<string, number>();
/** One minute: a slip of the network is no reason to leave a poster out for the evening (it was ten). */
const RETRY_MS = 60_000;
/** So many failures in a row are the picture server itself: some providers' DNS answers 127.0.0.1 for it (#4269). */
const DOWN_AFTER = 3;
let misses = 0;
let downUntil = 0;

/**
 * Fetches a poster's picture before anything makes room for it: the channel's logo gives way only to a picture that is
 * there, never to an empty plate. The address it came by (TMDB's, or SkMate's server where TMDB is closed), or null
 * when it does not come; it is then left alone for a minute.
 */
export async function loadPoster(url: string, now: number = Date.now()): Promise<string | null> {
  if (ready.has(url)) return url;
  if (now < downUntil || now - (failed.get(url) ?? -RETRY_MS) < RETRY_MS) return null;
  const way = await loadPicture(url, now);
  if (way) {
    tally.shown++;
    misses = 0;
    failed.delete(url);
    if (ready.size >= CACHE_SIZE) ready.clear();
    ready.add(way);
    setPostersClosed(false);
    return way;
  }
  if (failed.size >= CACHE_SIZE) failed.clear();
  failed.set(url, now);
  tally.lost++;
  stopped("found, but its picture did not come, straight nor through skmate");
  if (++misses >= DOWN_AFTER) { misses = 0; downUntil = now + RETRY_MS; setPostersClosed(true); note("poster", "no picture from TMDB, nor through skmate: left alone for a minute"); }
  return null;
}

/** A film everyone knows: whether its poster comes tells whether any does ("Settings" asks when it opens). */
const SAMPLE = "/y6QnREbCTPmI4TvkqIsfydDjrns.jpg";
/**
 * Looks whether posters can be shown at all here, and tells the settings screen: the search must answer (asked without a
 * key, "no key" is an answer too) and a picture come. Without internet it says nothing.
 */
export async function checkPosters(): Promise<void> {
  if (typeof navigator !== "undefined" && navigator.onLine === false) return;
  if (!await searchTmdb("movie?query=a")) { stopped("search: no answer, straight nor through skmate"); setPostersClosed(true); return; }
  if (await loadPicture(`${IMAGE_BASE}/w92${SAMPLE}`)) { downUntil = 0; setPostersClosed(false); return; }
  setPostersClosed(true);
}

/** Focus rests this long on a programme before it is looked up: a held key passing channels asks nothing. */
const ART_SETTLE_MS = 450;

/**
 * rememberProgrammeArt: the art of the programme titled [title], once focus has rested on it; a title seen before
 * comes straight from memory. Kept with the title it was found for, so another programme's poster never stays on
 * screen, not even for a frame. Null with the posters switched off (Settings › Film posters) or TMDB off.
 */
export function useProgrammeArt(shown: string | null | undefined, s: ArtSettings): ProgrammeArt | null {
  const title = shown === t("gsRecorded") ? null : shown; // an hour of the archive with no guide is no film
  const on = s.programmePosters && s.metadataOn;
  const kept = on ? peekArt(title, s) : null;
  const known = kept && ready.has(kept.posterUrl) ? kept : null;
  const [found, setFound] = useState<{ title: string | null | undefined; art: ProgrammeArt | null }>({ title, art: known });
  const lang = langFor(s);
  useEffect(() => {
    setFound({ title, art: known });
    if (!title || !on || known) return;
    let live = true;
    const id = setTimeout(() => {
      if (Date.now() < downUntil) return; // no picture would come: TMDB is not asked for nothing
      void lookupArt(title, s).then(async (art) => {
        if (!live || !art) return;
        const from = await loadPoster(art.posterUrl);
        if (!from) return;
        art.posterUrl = from; // the way it came by, for the small one, the large one and the next time
        if (live) setFound({ title, art });
      });
    }, ART_SETTLE_MS);
    return () => { live = false; clearTimeout(id); };
  }, [title, lang, on, s.tmdbKey]);
  if (!on) return null;
  return found.title === title ? found.art : known;
}
