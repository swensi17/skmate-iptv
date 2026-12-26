import { normalizeForEpg } from "./normalize";

/** At or above this a name match is trusted without a person looking at it (as in the Android app). */
export const AUTO_THRESHOLD = 0.92;
const DIGIT_MISMATCH_CAP = 0.6; // "MTV 2" vs "MTV 3" can never match
const DIGIT_MISSING_CAP = 0.9; // a number on one side only stays below auto-apply

function jaro(a: string, b: string): number {
  const dist = Math.max(a.length, b.length) / 2 - 1;
  const aM = new Array<boolean>(a.length).fill(false);
  const bM = new Array<boolean>(b.length).fill(false);
  let matches = 0;
  for (let i = 0; i < a.length; i++) {
    const start = Math.max(0, i - Math.floor(dist));
    const end = Math.min(i + Math.floor(dist) + 1, b.length);
    for (let j = start; j < end; j++) {
      if (bM[j] || a[i] !== b[j]) continue;
      aM[i] = true; bM[j] = true; matches++;
      break;
    }
  }
  if (matches === 0) return 0;
  let transpositions = 0;
  let k = 0;
  for (let i = 0; i < a.length; i++) {
    if (!aM[i]) continue;
    while (!bM[k]) k++;
    if (a[i] !== b[k]) transpositions++;
    k++;
  }
  return (matches / a.length + matches / b.length + (matches - transpositions / 2) / matches) / 3;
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

interface Prepared { id: string; normName: string; normId: string; digitsName: string[]; digitsId: string[] }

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
      const it: Prepared = { id: c.id, normName, normId, digitsName: digitRuns(normName), digitsId: digitRuns(normId) };
      const i = this.items.length;
      this.items.push(it);
      if (it.normName !== "" && !this.exact.has(it.normName)) this.exact.set(it.normName, i);
      for (const text of [it.normName, it.normId]) {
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

  private search(target: string, minScore: number): Match | null {
    const exact = this.exact.get(target);
    if (exact !== undefined) return { id: (this.items[exact] as Prepared).id, score: 1 };
    const votes = new Map<number, number>();
    const tokens = target.split(" ");
    for (const t of tokens) {
      const keys = [weakKey(t) && tokens.length > 1 ? "" : t, t.length >= 4 ? `^${t.slice(0, 3)}` : ""];
      for (const k of keys) {
        if (k === "") continue;
        for (const i of this.byKey.get(k) ?? []) votes.set(i, (votes.get(i) ?? 0) + 1);
      }
    }
    // The candidates sharing the most words come first; far fewer than the guide, but never zero for a real match.
    const ranked = Array.from(votes).sort((x, y) => y[1] - x[1]).slice(0, 120);
    let best: Match | null = null;
    const dt = digitRuns(target);
    for (const [i] of ranked) {
      const it = this.items[i] as Prepared;
      // A score that cannot reach the bar or beat the best so far is not worked out (the string measures are the cost).
      const floor = Math.max(minScore, best?.score ?? 0);
      const byName = it.normName === "" ? 0 : scoreWithDigits(target, it.normName, it.digitsName, dt, floor);
      const byId = scoreWithDigits(target, it.normId, it.digitsId, dt, floor);
      const score = Math.max(byName, byId);
      if (score >= minScore && (best === null || score > best.score)) best = { id: it.id, score };
      if (score === 1) break;
    }
    return best;
  }
}

/**
 * [target] against [other]; [dt] is [target]'s digit runs. When the digits differ the score is capped below [floor]
 * at most, and then the cap is all a caller can use: it is returned without the string measures (the same answer).
 */
function scoreWithDigits(target: string, other: string, otherDigits: string[], dt: string[] = digitRuns(target), floor = 0): number {
  if (target === "" || other === "") return 0;
  if (target === other) return 1;
  const cap = same(dt, otherDigits) ? 1 : dt.length > 0 && otherDigits.length > 0 ? DIGIT_MISMATCH_CAP : DIGIT_MISSING_CAP;
  if (cap < floor) return 0;
  return Math.min(cap, Math.max(jaroWinkler(target, other), tokenDice(target, other)));
}
