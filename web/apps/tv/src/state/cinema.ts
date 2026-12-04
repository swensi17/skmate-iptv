import type { Channel, Movie, Show, VodCategory } from "@skmate/core";

/*
 * Films and series from a playlist that has no files of them, only cinema channels running round the clock (the
 * author's playlist: "Кино", "Кинозалы", "Сериалы"; 1300 of them). Each such channel becomes a card: a channel that
 * shows one series all day ("VF Друзья", "StrahTV Универ ТВ") goes to Series with that show's poster, every other one
 * to Films under its genre (cartoons, horror, Soviet films...). OK on a card opens the channel itself.
 *
 * Light by design: the split by name costs nothing and is done at once. Only the names that look like a title (no
 * genre in them) are asked of TMDB, one at a time in the background, within the shared key's allowance, and every
 * answer (a miss too) is kept on the TV for a month, so a title is asked once, not at every start.
 */

export type CinemaKind = "movie" | "series";

export interface CinemaItem {
  channel: Channel;
  /** The channel's name without its brand and quality marks: "VF Друзья HD" → "Друзья". */
  title: string;
  kind: CinemaKind;
  /** The category the card is under in its section (a genre, or "Сериалы"). */
  category: string;
  /** "Блиндаж (2024)": a channel of one film of that year, asked of TMDB as a film. */
  year: number | null;
}

/** A group of the playlist whose channels are films, series or cartoons. */
const CINEMA_GROUP = /кино|кинозал|фильм|сериал|мульт|cinema|movie|film|series|kino/i;
const SERIES_WORD = /сериал|series|ситком|sitcom|телесериал/i;

/** Genres by a word in the channel's name, first match wins (cartoons before the rest: "Liberty Мульт ENG"). */
const GENRES: Array<[RegExp, string]> = [
  [/мульт|cartoon|toon|kids|детск|дисней|disney|nick|анимац|аниме|anime/i, "Мультфильмы"],
  [/ссср|советск|ussr|роскино|мосфильм|ленфильм|одесск/i, "Советское кино"],
  [/ужас|хоррор|horror|мистик|mystic/i, "Ужасы и мистика"],
  [/боевик|action|экшн|скорост|катастроф/i, "Боевики"],
  [/комед|comedy|юмор|смех/i, "Комедии"],
  [/фантаст|sci-?fi|фэнтези|fantas|марвел|marvel|супергеро/i, "Фантастика"],
  [/детектив|detective|криминал|crime|ментов|триллер|thriller|z!/i, "Детективы и криминал"],
  [/воен|war\b|военн/i, "Военные"],
  [/мелодрам|romance|роман|любов|love|сериал.*жен/i, "Мелодрамы"],
  [/приключ|adventure|вестерн|western/i, "Приключения"],
  [/драм|drama/i, "Драмы"],
  [/документ|docu|познават|planet|планет|природ/i, "Документальные"],
  [/индийск|india|bollywood|болливуд/i, "Индийское кино"],
  [/vhs|90-?е|80-?е|ретро|retro/i, "Ретро"],
];

/** Words that make a name a cinema channel, not one film or show: never asked of TMDB. */
const GENERIC = /^(?:кино|кинозал|зал|фильм|фильмы|cinema|movie|movies|film|premiere|премьер|franchise|франшиз|хит|хиты|новинк|коллекц|collection|classic|классик|best|top|топ|mix|микс|plus|плюс|max|gold|premium|prime|эфир|live|channel|канал|ru|rus|eng|tv|тв)\w*$/i;

const QUALITY = /\b(?:hd|fhd|uhd|hdr|sd|4k|8k|orig|old|eng|rus|ru|ua|50|60|fps)\b|\+\d+|\(.*?\)|\[.*?\]/gi;

/** "VF Друзья HD" → "Друзья", "StrahTV Универ ТВ" → "Универ", "Kernel TV Марвел сериалы HD" → "Марвел сериалы". */
export function cinemaTitle(name: string): string {
  // A country's mark at the end ("Kino AM", "Hits RO") goes first, so it is never taken for the title.
  let t = name.replace(QUALITY, " ").replace(/\s+/g, " ").trim().replace(/\s+[A-Z]{2}$/, "");
  const words = t.split(" ");
  const firstCyr = words.findIndex((w) => /[а-яё]/i.test(w));
  if (firstCyr > 0) t = words.slice(firstCyr).join(" ");
  else if (firstCyr < 0 && words.length > 1) t = words.slice(1).join(" "); // a Latin brand before a Latin title
  // A Cyrillic brand before the title ("Триколор Сваты").
  t = t.replace(/^(?:триколор|кинозал|зал)\s+(?=\S)/i, "");
  // A country's mark at the end ("Kino AM", "Hits RO") and "ТВ" are not part of a title.
  t = t.replace(/\s+(?:[A-Z]{2})$/, "").replace(/\s+(?:тв|tv)$/i, "").replace(/[.,:\-!\s]+$/, "").trim();
  return t || name.trim();
}

export function isCinemaChannel(c: Pick<Channel, "group" | "media">): boolean {
  return !c.media && CINEMA_GROUP.test(c.group ?? "");
}

/** The genre by the name; without one, by the playlist's own group: TV film channels apart from the round-the-clock halls. */
export function genreOf(name: string, group: string): string {
  for (const [re, label] of GENRES) if (re.test(name)) return label;
  if (/мульт|детск|kids/i.test(group)) return "Мультфильмы";
  return /зал|hall/i.test(group) ? "Кинозалы" : "Киноканалы";
}

/** A title worth asking TMDB about: a name of a show or a film, not a genre or a brand. */
export function lookupTitle(item: Pick<CinemaItem, "title" | "channel" | "year">): string | null {
  const t = item.title;
  // Only a round-the-clock hall shows one series or one film; a TV film channel ("Дом Кино") never does.
  if (item.year === null && !/зал|hall/i.test(item.channel.group ?? "")) return null;
  if (t.length < 4 || !/[a-zа-яё]{3}/i.test(t) || /^[.\d+\s-]/.test(t)) return null;
  if (GENRES.some(([re]) => re.test(item.channel.name)) || SERIES_WORD.test(t)) return null;
  if (t.split(" ").every((w) => GENERIC.test(w) || /^\d+$/.test(w))) return null;
  // One English word is a genre hall ("Zombie", "Criminal"), not a show's name.
  if (item.year === null && /^[a-z]+$/i.test(t)) return null;
  // A channel's brand, not a show: "Кинохит", "Дом Кино", "Иллюзион+".
  if (/кино|фильм|cinema|movie|film|\+$/i.test(t)) return null;
  // A hall of something else than a show: fitness, music, cooking, fishing.
  if (/фитнес|fitness|йог|yoga|спорт|sport|музык|music|кухн|рецепт|рыбал|охот|news|новост|авто|путешеств/i.test(t)) return null;
  return t;
}

/** What TMDB said about a title: a series with its poster, or nothing (a miss is kept too). */
export interface ShowAnswer { at: number; type: "tv" | "movie"; poster: string | null; year: number | null; plot: string | null; name: string | null; animation?: boolean }

/**
 * Every cinema channel as a card. [known] holds TMDB's answers by title: a title found there as a series moves the
 * channel to Series, with the show's poster. The rest are films under their genre.
 */
export function cinemaItems(channels: readonly Channel[], known: (title: string) => ShowAnswer | undefined): CinemaItem[] {
  const out: CinemaItem[] = [];
  // One card per channel: the same one from several sources ("Дом Кино" three times) is shown once, the first.
  const seen = new Set<string>();
  for (const c of channels) {
    if (!isCinemaChannel(c)) continue;
    const same = c.name.replace(QUALITY, " ").replace(/\s+/g, " ").trim().toLowerCase().replace(/ё/g, "е");
    if (seen.has(same)) continue;
    seen.add(same);
    const y = /\((19|20)\d\d\)/.exec(c.name);
    const year = y ? parseInt(y[0].slice(1, 5), 10) : null;
    const title = cinemaTitle(c.name);
    const byGroup = SERIES_WORD.test(c.group ?? "") && !/кино|фильм|movie|film/i.test(c.group ?? "");
    // Only a title worth asking is looked up: an answer kept from before for a name now left out is not used.
    const asked = lookupTitle({ title, channel: c, year }) ? known(title) : undefined;
    // One show on several halls ("Триколор Сваты", "VF Сваты"): one card, the first hall.
    if (asked?.poster) {
      const show = `show:${answerKey(title)}`;
      if (seen.has(show)) continue;
      seen.add(show);
    }
    const series = byGroup || SERIES_WORD.test(c.name) || (!!asked?.poster && asked.type === "tv");
    // A film of one year is a film of its own, under "Фильмы" (its poster from TMDB), not a genre channel.
    // A cartoon by TMDB's genre or by the name: under the cartoons of its section.
    const cartoon = !!asked?.poster && asked.animation === true || genreOf(c.name, c.group ?? "") === "Мультфильмы";
    const category = series ? (cartoon ? "Мультсериалы" : "Сериалы") : cartoon ? "Мультфильмы" : year !== null ? "Фильмы" : genreOf(c.name, c.group ?? "");
    out.push({ channel: c, title, kind: series ? "series" : "movie", category, year });
  }
  return out;
}

/* ---------- The cards, as the films and series screens take them ---------- */

/** [channelName]: the channel the film or show runs on, shown in the poster's corner. */
export type CinemaCard = (Movie | Show) & { logo?: boolean; channelId: string; channelName?: string; channelLogo?: string };

const rank = (name: string): number => (name === "Фильмы" || name === "Сериалы" ? 0 : name === "Мультфильмы" || name === "Мультсериалы" ? 1 : name === "Киноканалы" || name === "Кинозалы" ? 3 : 2);

/** The categories of one section: own films first, genres by size, the plain channels and halls last. */
export function cinemaCategories(items: readonly CinemaItem[], kind: CinemaKind): VodCategory[] {
  const count = new Map<string, number>();
  for (const i of items) if (i.kind === kind) count.set(i.category, (count.get(i.category) ?? 0) + 1);
  return [...count.entries()]
    // The films and shows of their own first, the genres by size, the plain channels and halls last.
    .sort((a, b) => rank(a[0]) - rank(b[0]) || b[1] - a[1])
    .map(([name]) => ({ id: name, name }));
}

const IMAGE = "https://image.tmdb.org/t/p/w342";

export function cinemaCard(i: CinemaItem, answer: ShowAnswer | undefined): CinemaCard {
  const poster = answer?.poster ? `${IMAGE}${answer.poster}` : i.channel.logo;
  const found = !!answer?.poster && !!answer.name;
  const channelName = i.channel.name.replace(QUALITY, " ").replace(/\s+/g, " ").trim() || i.title;
  return {
    id: `cin-${i.channel.id}`, channelId: i.channel.id, category: i.category,
    // A film or a show TMDB found: its own name under the poster, the channel in the poster's corner. Else the card is
    // the channel itself, under its whole name (without a brand several halls are all "Series"), its logo above.
    name: found ? (answer?.name as string) : channelName,
    ...(found ? { channelName } : {}),
    ...(found && i.channel.logo ? { channelLogo: i.channel.logo } : {}),
    url: i.channel.url,
    ...(poster ? { poster } : {}),
    ...(!answer?.poster && i.channel.logo ? { logo: true } : {}),
    ...(answer?.year ? { year: answer.year } : {}),
    ...(answer?.plot ? { plot: answer.plot } : {}),
  };
}

/* ---------- The answers kept on the TV ---------- */

const STORE_KEY = "skmate.cinemaShows.v1";
/** A month: a show's poster does not change, and a miss is asked again only after that. */
export const KEEP_MS = 30 * 86_400_000;
const MAX_KEPT = 3000;

export function loadAnswers(store: Pick<Storage, "getItem"> | null, now: number = Date.now()): Map<string, ShowAnswer> {
  const out = new Map<string, ShowAnswer>();
  try {
    const raw = JSON.parse(store?.getItem(STORE_KEY) ?? "{}") as Record<string, ShowAnswer>;
    for (const k of Object.keys(raw)) { const a = raw[k]; if (a && typeof a.at === "number" && now - a.at < KEEP_MS) out.set(k, a); }
  } catch { /* a broken copy: asked again */ }
  return out;
}

export function saveAnswers(store: Pick<Storage, "setItem"> | null, answers: Map<string, ShowAnswer>): void {
  const list = [...answers.entries()].sort((a, b) => b[1].at - a[1].at).slice(0, MAX_KEPT);
  const obj: Record<string, ShowAnswer> = {};
  for (const [k, v] of list) obj[k] = v;
  try { store?.setItem(STORE_KEY, JSON.stringify(obj)); } catch { /* full: kept for this run */ }
}

export const answerKey = (title: string): string => title.toLowerCase().replace(/ё/g, "е");
