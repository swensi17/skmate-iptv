/*
 * What is logical to play after a video of a channel: the next episode or part, then the next video of the same show, then
 * the next of the list. The channels only have titles ("Следопыт | 2 сезон | 30 серия | Везунчик"), so it is read from them.
 */
export interface Titled { id: string; name: string; /** Songs go one after another, whoever sings. */ song?: boolean }

/** Words that say what kind of video it is, not which show. */
const PLAIN = /^(?:(?:лучш|документаль|года|году|сери|сборн|минут|част|сезон|подряд|новы|нова|ново|премьер|коллекц|мульт|детей|детям|трейлер|выпуск|эпизод|фильм|самы|полн|официальн|смотр|момент|канал|смешн|короткометраж|episod|season|lyric|video|official|nickelodeon|cyrillic|союзмультфильм|youtube).*|мин|час|часа|часов|дет|все|топ|hd|скоро|уже|про|для|на|из|и|с|со|в|во|не|по|от|до|к|у|о|об|за|это|как|что|кто|или|the|a|of|best|full|new|part|and|in|to|tv)$/;
const low = (s: string): string => s.toLowerCase().replace(/ё/g, "е");
const wordsOf = (s: string): string[] => low(s).match(/[a-zа-я][a-zа-я0-9]*|\d+[a-zа-я]+/g) ?? [];
/** Without its ending: "Черепашек" and "Черепашки" are one word. */
const stem = (w: string): string => (w.length > 7 ? w.slice(0, w.length - 3) : w.length > 4 ? w.slice(0, w.length - 1) : w);
const stemsOf = (s: string): string[] => wordsOf(s).filter((w) => !PLAIN.test(w)).map(stem);

interface Number_ { kind: "e" | "p" | "n"; from: number; to: number; season: number | null; /** The title without its numbers. */ base: string[]; /** The piece the number stood in. */ near: string }
const FROM_TO = /с\s*(\d{1,4})\s*по\s*(\d{1,4})\s*сери|(\d{1,4})\s*[-–—]\s*(\d{1,4})\s*сери|сери[ияй]\s*(\d{1,4})\s*[-–—]\s*(\d{1,4})/;
const EPISODE = /s\d{1,2}\s*e(\d{1,4})|(\d{1,4})\s*(?:-?[а-я]{1,2}\s+)?(?:серия|выпуск|эпизод)(?![а-я])|(?:серия|выпуск|эпизод|episode|ep\.?)\s*[#№]?\s*(\d{1,4})/;
const PART = /(?:часть|ч\.|part)\s*[#№]?\s*(\d{1,3})(?!\d)|(\d{1,3})\s*(?:-?[а-я]{1,2}\s+)?часть(?![а-я])/;
const MARK = /[#№]\s*(\d{1,4})(?!\d)/;
const SEASON = /s(\d{1,2})\s*e\d|(\d{1,2})\s*(?:-?[а-я]{1,2}\s+)?сезон(?!ов)|(?:сезон|season)\s*(\d{1,2})(?!\d)/;
const first = (m: RegExpExecArray): number => Number(m.slice(1).find((x) => x !== undefined));

export function numberOf(name: string): Number_ | null {
  const s = low(name), season = SEASON.exec(s), at = season ? first(season) : null;
  const span = FROM_TO.exec(s), m = span ?? EPISODE.exec(s) ?? PART.exec(s) ?? MARK.exec(s);
  if (!m) return null;
  const all = m.slice(1).filter((x) => x !== undefined).map(Number), from = all[0] as number;
  const kind = span || EPISODE.exec(s) ? "e" : PART.exec(s) ? "p" : "n";
  const said = pieces(s.slice(0, m.index)).filter((x) => /[a-zа-я]{2}/.test(x) && !SEASON.test(x)).pop() ?? "";
  // "48 часов" is a name too, though every word of it is a plain one.
  const near = stemsOf(said).join(" ") || (kind === "e" ? said : "");
  return { kind, from, to: all[1] ?? from, season: at, near, base: stemsOf(s.replace(m[0], " ").replace(season?.[0] ?? "\u0000", " ")) };
}

/** A title in its pieces: a line, a dash, a colon, a mark or a picture stands between them. */
function pieces(s: string): string[] {
  return low(s).split(/[^0-9a-zа-я\s'’.,()\-]+|\s-\s|\.\s|\(|\)/).map((x) => x.trim()).filter(Boolean);
}

/** The shows of a list by the piece of the title they are named in, with how many videos each has. */
export function showsOf(list: readonly Titled[]): Map<string, number> {
  const n = new Map<string, number>();
  for (const it of list) new Set(pieces(it.name).map((x) => stemsOf(x).join(" ")).filter((x) => x.length > 2)).forEach((x) => n.set(x, (n.get(x) ?? 0) + 1));
  const out = new Map<string, number>();
  // Said in half of all titles it is the channel itself; said twice it is a chance.
  n.forEach((c, x) => { if (c >= (x.indexOf(" ") < 0 ? 8 : 4) && c <= list.length * .5) out.set(x, c); });
  return out;
}
const shows = new WeakMap<readonly Titled[], Map<string, number>>();
const holds = (stems: string, show: string): boolean => ` ${stems} `.indexOf(` ${show} `) >= 0;
const alike = (a: string[], b: string[]): number => { if (!a.length && !b.length) return 1; const x = new Set(a), y = new Set(b); let both = 0; x.forEach((w) => { if (y.has(w)) both++; }); return both / (x.size + y.size - both); };

/** The show of a video: the piece known in the list that says most about it. */
export function showOf(list: readonly Titled[], name: string): string[] {
  let known = shows.get(list);
  if (!known) shows.set(list, known = showsOf(list));
  const all = stemsOf(name).join(" "), found: string[] = [];
  known.forEach((_, x) => { if (holds(all, x)) found.push(x); });
  return found.sort((a, b) => b.length - a.length);
}

/** Two numbered videos of one series, or two parts of one whole. */
function oneRow(n: Number_, o: Number_, names: readonly string[]): number {
  if (n.kind !== o.kind) return 0;
  const same = alike(n.base, o.base), show = names.some((x) => holds(o.base.join(" "), x));
  // A series is told by its name, a part of something by the whole of its title.
  return same >= .6 || (n.near !== "" && n.near === o.near) || (n.kind === "e" && show) ? 1 + same + (show ? 1 : 0) : 0;
}
const AD = /трейлер|тизер|анонс|teaser|trailer/i;

/** What goes after ([step] 1) or before (-1) the video at [at]: its place in [list] and what it is to it. */
export function besideAt(list: readonly Titled[], at: number, step: 1 | -1): { at: number; as: "episode" | "part" | "show" | "list" } | null {
  const me = list[at];
  if (!me) return null;
  const last = (i: number) => i < 0 || i >= list.length, plain = !me.song, n = plain ? numberOf(me.name) : null, names = plain ? showOf(list, me.name) : [];
  const ad = (name: string) => AD.test(name) && !AD.test(me.name);
  if (n) {
    let best = -1, most = 0;
    const want = String(step > 0 ? n.to + 1 : n.from - 1);
    list.forEach((it, i) => {
      // Most titles are left without reading them whole: old TVs are slow.
      if (i === at || (it.name.indexOf(want) < 0 && (n.season === null || step < 0 || it.name.indexOf("1") < 0)) || ad(it.name)) return;
      const o = numberOf(it.name);
      if (!o) return;
      const here = o.season === n.season && (step > 0 ? o.from === n.to + 1 : o.to === n.from - 1);
      const over = step > 0 && n.season !== null && o.season === n.season + 1 && o.from === 1;
      if (!here && !over) return;
      const row = oneRow(n, o, names), good = row && row + (here ? 3 : 0);
      if (good > most) { most = good; best = i; }
    });
    if (best >= 0) return { at: best, as: n.kind === "p" ? "part" : "episode" };
  }
  /** Of the same series but on the wrong side: seen already, or not yet. */
  const wrong = (name: string): boolean => {
    const o = n && numberOf(name);
    if (!n || !o || !oneRow(n, o, names)) return false;
    const by = (o.season ?? 0) - (n.season ?? 0) || o.from - n.from;
    return step > 0 ? by <= 0 : by >= 0;
  };
  for (const show of names) {
    for (let i = at + step; !last(i); i += step) { const x = (list[i] as Titled).name; if (holds(stemsOf(x).join(" "), show) && !ad(x) && !wrong(x)) return { at: i, as: "show" }; }
  }
  for (let i = at + step; !last(i); i += step) { const x = (list[i] as Titled).name; if (!plain || (!ad(x) && !wrong(x))) return { at: i, as: "list" }; }
  return null;
}
