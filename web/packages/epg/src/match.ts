import { normalizeForEpg } from "./normalize";

/** At or above this a name match is trusted without a person looking at it (as in the Android app). */
export const AUTO_THRESHOLD = 0.92;
const DIGIT_MISMATCH_CAP = 0.6; // "MTV 2" vs "MTV 3" can never match
const DIGIT_MISSING_CAP = 0.9; // a number on one side only stays below auto-apply

/** Which letters are matched already, kept between calls: two new lists for every pair were a good part of the cost. */
let usedA = new Uint8Array(64), usedB = new Uint8Array(64);

function jaro(a: string, b: string): number {
  const la = a.length, lb = b.length;
  const dist = Math.floor(Math.max(la, lb) / 2 - 1);
  if (usedA.length < la) usedA = new Uint8Array(la * 2);
  if (usedB.length < lb) usedB = new Uint8Array(lb * 2);
  const aM = usedA, bM = usedB;
  for (let i = 0; i < la; i++) aM[i] = 0;
  for (let i = 0; i < lb; i++) bM[i] = 0;
  let matches = 0;
  for (let i = 0; i < la; i++) {
    const c = a.charCodeAt(i), end = Math.min(i + dist + 1, lb);
    for (let j = Math.max(0, i - dist); j < end; j++) {
      if (bM[j] === 1 || c !== b.charCodeAt(j)) continue;
      aM[i] = 1; bM[j] = 1; matches++;
      break;
    }
  }
  if (matches === 0) return 0;
  let transpositions = 0;
  let k = 0;
  for (let i = 0; i < la; i++) {
    if (aM[i] === 0) continue;
    while (bM[k] === 0) k++;
    if (a.charCodeAt(i) !== b.charCodeAt(k)) transpositions++;
    k++;
  }
  return (matches / la + matches / lb + (matches - transpositions / 2) / matches) / 3;
}

/** Jaro–Winkler: tolerant of typos, biased toward a shared start. */
export function jaroWinkler(a: string, b: string): number {
  if (a === b) return 1;
  if (a === "" || b === "") return 0;
  const j = jaro(a, b);
  let prefix = 0;
  const max = Math.min(4, a.length, b.length);
  while (prefix < max && a[prefix] === b[prefix]) prefix++;
  return j + prefix * 0.1 * (1 - j);
}

function tokenDice(a: string, b: string): number {
  const ta = new Set(a.split(" "));
  const tb = new Set(b.split(" "));
  if (ta.size === 0 || tb.size === 0) return 0;
  let inter = 0;
  ta.forEach((t) => { if (tb.has(t)) inter++; });
  return (2 * inter) / (ta.size + tb.size);
}

/**
 * How alike two normalised names are, for a list the viewer picks from. The likeness by letters alone reads from the
 * first one: "телеканал звезда" had "телекафе" on top and "звезда" beyond the end of the list. A name whose words are
 * all in the other one is alike too, the more so the fewer words are over.
 */
export function likeness(a: string, b: string): number {
  if (a === "" || b === "") return 0;
  const by = jaroWinkler(a, b);
  const short = a.length <= b.length ? a : b, long = short === a ? b : a;
  return ` ${long} `.indexOf(` ${short} `) >= 0 ? Math.max(by, 0.8 + 0.2 * tokenDice(a, b)) : by;
}

/** Sorted digit runs without leading zeros: "MTV 02" and "mtv2" both give ["2"]. */
export function digitRuns(s: string): string[] {
  return (s.match(/[0-9]+/g) ?? []).map((d) => d.replace(/^0+/, "") || "0").sort();
}

const same = (a: string[], b: string[]) => a.length === b.length && a.every((v, i) => v === b[i]);

/** Similarity 0..1 of two normalised names, capped when their channel numbers disagree. */
export function scoreNormalized(a: string, b: string): number {
  if (a === "" || b === "") return 0;
  if (a === b) return 1;
  let score = Math.max(jaroWinkler(a, b), tokenDice(a, b));
  const da = digitRuns(a);
  const db = digitRuns(b);
  if (!same(da, db)) score = Math.min(score, da.length > 0 && db.length > 0 ? DIGIT_MISMATCH_CAP : DIGIT_MISSING_CAP);
  return score;
}

export interface GuideCandidate { id: string; name?: string | undefined }
export interface Match { id: string; score: number }

/** A normalised name with what is asked of it for every pair: its numbers, its different words, its letters as bits. */
interface Text { s: string; digits: string[]; words: string[]; letters: number }
interface Prepared { id: string; name: Text; own: Text }

function textOf(s: string): Text {
  const words: string[] = [], all = s.split(" ");
  for (let i = 0; i < all.length; i++) if (words.indexOf(all[i] as string) < 0) words.push(all[i] as string);
  let letters = 0;
  for (let i = 0; i < s.length; i++) letters |= 1 << (s.charCodeAt(i) & 31);
  return { s, digits: digitRuns(s), words, letters };
}

function bits(n: number): number {
  let c = 0;
  for (let x = n; x !== 0; x &= x - 1) c++;
  return c;
}

/** So many of those sharing the most words are looked at. */
const LOOKED_AT = 120;

/** Words that block too many candidates to be a useful key: single characters and bare numbers. */
const weakKey = (t: string) => t.length < 2 || /^[0-9]+$/.test(t);

/**
 * The guide's channels, indexed by the words of their names so a channel is compared with the few guide
 * channels that share a word (or a three-letter start) with it, not with the whole guide. The Android app does
 * every pair across all cores; a TV has neither the cores nor the time (3000 channels × 2000 guide entries).
 */
export class GuideIndex {
  private readonly items: Prepared[] = [];
  private readonly byKey = new Map<string, number[]>();
  private readonly exact = new Map<string, number>();

  constructor(candidates: readonly GuideCandidate[]) {
    this.append(candidates);
  }

  /**
   * The same index built a few names at a time, [pause] between them (it gives the thread back once its slice is over):
   * a guide of thousands of channels took a quarter of a second in one piece, a stall of the remote on a TV several
   * times that. Three hundred names at once were still a second on the oldest sets.
   */
  static async build(candidates: readonly GuideCandidate[], pause: () => Promise<void> | void, step = 24): Promise<GuideIndex> {
    const index = new GuideIndex([]);
    for (let i = 0; i < candidates.length; i += step) {
      index.append(candidates.slice(i, i + step));
      await pause();
    }
    return index;
  }

  private append(candidates: readonly GuideCandidate[]): void {
    for (const c of candidates) {
      const normName = c.name ? normalizeForEpg(c.name) : "";
      const normId = normalizeForEpg(c.id);
      const own = textOf(normId), it: Prepared = { id: c.id, name: normName === normId ? own : textOf(normName), own };
      const i = this.items.length;
      this.items.push(it);
      if (normName !== "" && !this.exact.has(normName)) this.exact.set(normName, i);
      for (const text of [normName, normId]) {
        for (const t of text.split(" ")) {
          if (t === "") continue;
          this.add(t, i);
          if (t.length >= 4) this.add(`^${t.slice(0, 3)}`, i);
        }
      }
    }
  }

  private add(key: string, index: number) {
    const list = this.byKey.get(key);
    if (!list) this.byKey.set(key, [index]);
    else if (list[list.length - 1] !== index) list.push(index);
  }

  /** The best guide channel for [channelName], or null when nothing reaches [minScore]. */
  /** Answers already found, by normalised name: a playlist has thousands of channels called "Первый Канал HD (orig)", "Первый Канал HD" and so on that normalise alike. */
  private readonly memo = new Map<string, Match | null>();

  best(channelName: string, minScore: number = AUTO_THRESHOLD): Match | null {
    const target = normalizeForEpg(channelName);
    if (target === "") return null;
    const key = `${minScore}|${target}`;
    const known = this.memo.get(key);
    if (known !== undefined) return known;
    const found = this.search(target, minScore);
    this.memo.set(key, found);
    return found;
  }

  /** The votes of each guide channel, all zero between searches. */
  private votes = new Uint16Array(0);
  /** The guide channels with a vote, in the order they got the first one. */
  private voted = new Int32Array(0);

  private search(target: string, minScore: number): Match | null {
    const exact = this.exact.get(target);
    if (exact !== undefined) return { id: (this.items[exact] as Prepared).id, score: 1 };
    if (this.votes.length < this.items.length) { this.votes = new Uint16Array(this.items.length); this.voted = new Int32Array(this.items.length); }
    const votes = this.votes, voted = this.voted, tokens = target.split(" ");
    let count = 0, most = 0;
    const vote = (key: string) => {
      const list = this.byKey.get(key);
      if (!list) return;
      for (let i = 0; i < list.length; i++) {
        const at = list[i] as number, n = (votes[at] as number) + 1;
        if (n === 1) voted[count++] = at;
        if (n > most) most = n;
        votes[at] = n;
      }
    };
    for (let i = 0; i < tokens.length; i++) {
      const t = tokens[i] as string;
      if (!weakKey(t) || tokens.length === 1) vote(t);
      if (t.length >= 4) vote(`^${t.slice(0, 3)}`);
    }
    if (count === 0) return null;
    // The candidates sharing the most words come first, the earlier voted before the later; far fewer than the guide, but
    // never zero for a real match. A word like "канал" votes for most of the guide: placed by the count in one go, not
    // sorted. With names of one common word the sort and the counting in a Map were most of a first start on an old TV.
    const from = new Array<number>(most + 1);
    for (let n = 0; n <= most; n++) from[n] = 0;
    for (let i = 0; i < count; i++) (from[votes[voted[i] as number] as number] as number)++;
    for (let n = most, sum = 0; n >= 1; n--) { const here = from[n] as number; from[n] = sum; sum += here; }
    const ranked = new Array<number>(Math.min(count, LOOKED_AT));
    for (let i = 0; i < count; i++) {
      const at = voted[i] as number, place = (from[votes[at] as number] as number)++;
      if (place < LOOKED_AT) ranked[place] = at;
      votes[at] = 0;
    }
    const me = textOf(target);
    let best: Match | null = null;
    for (let i = 0; i < ranked.length; i++) {
      const it = this.items[ranked[i] as number] as Prepared;
      // A score that cannot reach the bar or beat the best so far is not worked out (the string measures are the cost).
      const floor = Math.max(minScore, best === null ? 0 : best.score);
      const byName = scoreAbove(me, it.name, floor);
      const byId = it.own === it.name ? byName : scoreAbove(me, it.own, floor);
      const score = Math.max(byName, byId);
      if (score >= minScore && (best === null || score > best.score)) best = { id: it.id, score };
      if (score === 1) break;
    }
    return best;
  }
}

/**
 * How alike [a] and [b] are, as [scoreNormalized], when that is [floor] or more; below it, 0 or the true number. What is
 * cheap to know comes first: numbers that disagree, then the highest score the lengths, the first letters and the
 * letters missing from either allow. Most pairs end there, without the string measures.
 */
function scoreAbove(a: Text, b: Text, floor: number): number {
  if (a.s === "" || b.s === "") return 0;
  if (a.s === b.s) return 1;
  const cap = same(a.digits, b.digits) ? 1 : a.digits.length > 0 && b.digits.length > 0 ? DIGIT_MISMATCH_CAP : DIGIT_MISSING_CAP;
  if (cap < floor) return 0;
  let score = 0;
  const words = a.words.length + b.words.length;
  if ((2 * Math.min(a.words.length, b.words.length)) / words >= floor) {
    let both = 0;
    for (let i = 0; i < a.words.length; i++) if (b.words.indexOf(a.words[i] as string) >= 0) both++;
    score = (2 * both) / words;
  }
  if (score < 1 && jaroWinklerMost(a, b) >= floor) score = Math.max(score, jaroWinkler(a.s, b.s));
  return Math.min(cap, score);
}

/** Never below [jaroWinkler]; a hair above it, so that rounding cannot turn the comparison. */
function jaroWinklerMost(a: Text, b: Text): number {
  const la = a.s.length, lb = b.s.length;
  // Each kind of letter the other name lacks is at least one letter without a pair.
  const pairs = Math.min(la - bits(a.letters & ~b.letters), lb - bits(b.letters & ~a.letters));
  if (pairs <= 0) return 0;
  const j = (pairs / la + pairs / lb + 1) / 3;
  let prefix = 0;
  while (prefix < 4 && prefix < la && prefix < lb && a.s.charCodeAt(prefix) === b.s.charCodeAt(prefix)) prefix++;
  return j + prefix * 0.1 * (1 - j) + 1e-9;
}
