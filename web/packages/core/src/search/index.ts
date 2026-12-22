import { normalize, words } from "./text";
import { QueryVariants } from "./variants";
import { score } from "./rank";

export { normalize, words } from "./text";
export * from "./layouts";
export { QueryVariants, MAX_VARIANTS } from "./variants";
export { Rank, score, allowedEdits, damerauLevenshtein, FUZZY_MIN_WORD, stem } from "./rank";

export interface Ranked<T> { item: T; rank: number }

/**
 * Names normalized once, searched many times: a playlist of thousands of channels is searched on every
 * key press, and a TV's processor is far slower than a laptop's, so the per-name work is done up front.
 */
export class SearchIndex<T> {
  private readonly names: string[];
  private readonly parts: string[][];
  /** Many items share a name (a week of programmes): a name is held against the query once, not once per item. */
  private readonly repeats: boolean;

  constructor(private readonly items: readonly T[], nameOf: (item: T) => string, ready?: { names: string[]; parts: string[][]; distinct: number }) {
    if (ready) { this.names = ready.names; this.parts = ready.parts; this.repeats = ready.distinct < items.length * 0.8; return; }
    this.names = new Array<string>(items.length);
    this.parts = new Array<string[]>(items.length);
    const known = new Map<string, { name: string; parts: string[] }>();
    for (let i = 0; i < items.length; i++) SearchIndex.prepare(items[i] as T, i, nameOf, known, this.names, this.parts);
    this.repeats = known.size < items.length * 0.8;
  }

  /** How well the item at [at] answers; [seen] keeps the answers of names met before in this search. */
  private rankAt(at: number, variants: readonly string[], seen: Map<string, number | null> | null): number | null {
    const name = this.names[at] as string;
    if (!seen) return score(name, variants, this.parts[at] as string[]);
    let rank = seen.get(name);
    if (rank === undefined) { rank = score(name, variants, this.parts[at] as string[]); seen.set(name, rank); }
    return rank;
  }

  /** A name met again (a programme title repeats all week) is normalised once, and shares its words. */
  private static prepare<T>(item: T, i: number, nameOf: (item: T) => string, known: Map<string, { name: string; parts: string[] }>, names: string[], parts: string[][]): void {
    const raw = nameOf(item);
    let k = known.get(raw);
    if (!k) { const name = normalize(raw); k = { name, parts: words(name) }; known.set(raw, k); }
    names[i] = k.name;
    parts[i] = k.parts;
  }

  /**
   * The same index made in short slices, [pause] awaited after each [sliceMs] of work: a week of programmes is
   * hundreds of thousands of titles, and normalising them in one go froze an old TV for seconds. Null when [cancelled].
   */
  static async build<T>(items: readonly T[], nameOf: (item: T) => string, pause: () => Promise<void>, opts: { sliceMs?: number; cancelled?: () => boolean } = {}): Promise<SearchIndex<T> | null> {
    const names = new Array<string>(items.length);
    const parts = new Array<string[]>(items.length);
    const known = new Map<string, { name: string; parts: string[] }>();
    const clock = (): number => (typeof performance !== "undefined" ? performance.now() : Date.now());
    const budget = opts.sliceMs ?? 8;
    let i = 0;
    while (i < items.length) {
      if (opts.cancelled?.()) return null;
      const t0 = clock();
      do { SearchIndex.prepare(items[i] as T, i, nameOf, known, names, parts); i++; } while (i < items.length && clock() - t0 < budget);
      if (i < items.length) await pause();
    }
    return new SearchIndex(items, nameOf, { names, parts, distinct: known.size });
  }

  /**
   * The same result as [search], worked out in short slices: [pause] is awaited after each [sliceMs] of work, so the screen
   * and the remote stay alive while thousands of names are read (a TV takes seconds for one pass). Resolves null when
   * [cancelled] turns true (another query was asked meanwhile).
   */
  async searchSliced(query: string, pause: () => Promise<void>, opts: { sliceMs?: number; cancelled?: () => boolean; limit?: number } = {}): Promise<Ranked<T>[] | null> {
    const variants = QueryVariants.of(query);
    if (variants.all.length === 0) return [];
    const clock = (): number => (typeof performance !== "undefined" ? performance.now() : Date.now());
    const budget = opts.sliceMs ?? 8;
    const hits: Array<{ at: number; rank: number }> = [];
    const seen = this.repeats ? new Map<string, number | null>() : null;
    let at = 0;
    while (at < this.names.length) {
      if (opts.cancelled?.()) return null;
      const t0 = clock();
      do {
        const rank = this.rankAt(at, variants.all, seen);
        if (rank !== null) hits.push({ at, rank });
        at++;
      } while (at < this.names.length && clock() - t0 < budget); // at least one name per turn, so a zero budget still ends
      if (at < this.names.length) await pause();
    }
    if (opts.cancelled?.()) return null;
    hits.sort((a, b) => a.rank - b.rank || a.at - b.at);
    return hits.slice(0, opts.limit ?? Number.MAX_SAFE_INTEGER).map(({ at: i, rank }) => ({ item: this.items[i] as T, rank }));
  }

  /** Items whose name answers the query, best matches first, ties keep their original order. */
  search(query: string, limit = Number.MAX_SAFE_INTEGER): Ranked<T>[] {
    const variants = QueryVariants.of(query);
    if (variants.all.length === 0) return [];
    const hits: Array<{ at: number; rank: number }> = [];
    const seen = this.repeats ? new Map<string, number | null>() : null;
    for (let at = 0; at < this.names.length; at++) {
      const rank = this.rankAt(at, variants.all, seen);
      if (rank !== null) hits.push({ at, rank });
    }
    hits.sort((a, b) => a.rank - b.rank || a.at - b.at);
    return hits.slice(0, limit).map(({ at, rank }) => ({ item: this.items[at] as T, rank }));
  }
}

/** One-off search without keeping an index. */
export function searchBy<T>(items: readonly T[], query: string, nameOf: (item: T) => string): Ranked<T>[] {
  return new SearchIndex(items, nameOf).search(query);
}
