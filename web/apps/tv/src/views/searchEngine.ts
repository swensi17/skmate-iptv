import { hasArchive, SearchIndex, type Channel } from "@skmate/core";
import type { GuideData, Programme } from "@skmate/epg";
import type { ProgrammeHit } from "../state/programmeSearch";

/*
 * The search of a finger-driven screen (SearchCompact). A weak tablet is 15 to 30 times slower than a laptop, and a playlist of
 * 3700 channels with a guide of a hundred thousand programmes is searched with typos allowed, so nothing here runs as one long
 * task: the names are indexed in small shards, a query scans the shards one slice at a time, and between slices the page gets
 * its frames and its taps. A new query makes the old one stale; a stale scan stops at its next slice.
 */

const clock = (): number => (typeof performance !== "undefined" ? performance.now() : Date.now());

/** How long one slice of work may run before the page is given a turn (ms). A slower device simply does fewer shards per slice. */
export const SLICE_MS = 10;
export const SHARD = 250;

export const tick = (): Promise<void> => new Promise((resolve) => { setTimeout(resolve, 0); });

interface Wrapped<T> { item: T; at: number }
export interface Hit<T> { item: T; rank: number; at: number }

/** A search index cut into shards, built (and, for a growing list, fed) a slice at a time. */
export class ShardedIndex<T> {
  readonly items: T[];
  private readonly shards: Array<SearchIndex<Wrapped<T>>> = [];
  private built = 0;
  private sealed: boolean;

  /** [items]: the whole list (indexed from the start), or null for a list that [produce] fills slice by slice and then seals. */
  constructor(
    items: readonly T[] | null,
    private readonly nameOf: (item: T) => string,
    private readonly produce: ((budgetMs: number) => void) | null = null,
    private readonly size = SHARD,
  ) {
    this.items = items ? items.slice() : [];
    this.sealed = items !== null;
  }

  get shardCount(): number { return this.shards.length; }
  /** Every item is indexed and the list will not grow. */
  get done(): boolean { return this.sealed && this.built >= this.items.length; }

  push(item: T): void { this.items.push(item); }
  seal(): void { this.sealed = true; }

  /** Indexes shards for about [budgetMs]. A growing list is indexed in full shards only, until it is sealed. */
  build(budgetMs: number): void {
    const t0 = clock();
    if (this.produce && !this.sealed) this.produce(budgetMs / 2);
    while (this.built < this.items.length && (this.sealed || this.items.length - this.built >= this.size)) {
      const from = this.built;
      const to = Math.min(this.items.length, from + this.size);
      const part: Array<Wrapped<T>> = [];
      for (let i = from; i < to; i++) part.push({ item: this.items[i] as T, at: i });
      this.shards.push(new SearchIndex(part, (w) => this.nameOf(w.item)));
      this.built = to;
      if (clock() - t0 >= budgetMs) break;
    }
  }

  /** Scans the shards from [from] for about [budgetMs], adding what answers [query] to [hits]; returns the next shard to scan. */
  scan(query: string, from: number, hits: Array<Hit<T>>, budgetMs: number): number {
    const t0 = clock();
    let s = from;
    while (s < this.shards.length) {
      for (const r of (this.shards[s] as SearchIndex<Wrapped<T>>).search(query)) hits.push({ item: r.item.item, rank: r.rank, at: r.item.at });
      s++;
      if (clock() - t0 >= budgetMs) break;
    }
    return s;
  }
}

/** The best matches first, ties in list order. Resolves null when [stale] became true (a newer query took over). */
export async function searchSharded<T>(ix: ShardedIndex<T>, query: string, stale: () => boolean, budgetMs = SLICE_MS): Promise<Array<Hit<T>> | null> {
  const hits: Array<Hit<T>> = [];
  let from = 0;
  for (;;) {
    ix.build(budgetMs / 2);
    from = ix.scan(query, from, hits, budgetMs / 2);
    if (ix.done && from >= ix.shardCount) break;
    await tick();
    if (stale()) return null;
  }
  hits.sort((a, b) => a.rank - b.rank || a.at - b.at);
  return hits;
}

/** Builds the whole index in the background, a slice at a time; stops at the next slice once [stale] says so (the work done is kept). */
export async function warm<T>(ix: ShardedIndex<T>, stale: () => boolean, budgetMs = SLICE_MS): Promise<boolean> {
  while (!ix.done) {
    ix.build(budgetMs);
    if (ix.done) break;
    await tick();
    if (stale()) return false;
  }
  return true;
}

// ---------------------------------------------------------------------------------------------------------------
// What is indexed, kept while the list it came from stays the same.
// ---------------------------------------------------------------------------------------------------------------

const channelCache = new WeakMap<readonly Channel[], ShardedIndex<Channel>>();
export function channelIndexOf(channels: readonly Channel[]): ShardedIndex<Channel> {
  let ix = channelCache.get(channels);
  if (!ix) { ix = new ShardedIndex(channels, (c) => c.name); channelCache.set(channels, ix); }
  return ix;
}

/** Films or series: one index per list, by name. */
const listCache = new WeakMap<readonly object[], ShardedIndex<never>>();
export function namedIndexOf<T extends { name: string }>(items: readonly T[]): ShardedIndex<T> {
  let ix = listCache.get(items) as ShardedIndex<T> | undefined;
  if (!ix) { ix = new ShardedIndex(items, (x) => x.name); listCache.set(items, ix as unknown as ShardedIndex<never>); }
  return ix;
}

export interface ProgrammeEntry { channel: Channel; programme: Programme }

const programmeCache = new WeakMap<GuideData, WeakMap<readonly Channel[], ShardedIndex<ProgrammeEntry>>>();

/**
 * Every programme that has not ended yet and the ended ones the channel keeps a recording of, of every channel that has a guide,
 * by title (ProgrammeSearch's rule, built in slices). A guide channel shared by several playlist channels is reported once, under the
 * first of them. Built once per guide; a minute going by does not rebuild it.
 */
export function programmeIndexOf(data: GuideData, channels: readonly Channel[], now: number): ShardedIndex<ProgrammeEntry> {
  let byChannels = programmeCache.get(data);
  if (!byChannels) { byChannels = new WeakMap(); programmeCache.set(data, byChannels); }
  const known = byChannels.get(channels);
  if (known) return known;
  const firstOf = new Map<string, Channel>();
  for (const c of channels) {
    const epg = data.links.get(c.id);
    if (epg !== undefined && !firstOf.has(epg)) firstOf.set(epg, c);
  }
  const chans = Array.from(firstOf);
  let next = 0;
  const ix: ShardedIndex<ProgrammeEntry> = new ShardedIndex<ProgrammeEntry>(null, (e) => e.programme.title, (budgetMs) => {
    const t0 = clock();
    while (next < chans.length) {
      const [epg, channel] = chans[next++] as [string, Channel];
      for (const programme of data.programmes.get(epg) ?? []) {
        if (programme.stop > now || hasArchive(channel, programme.start, programme.stop, now)) ix.push({ channel, programme });
      }
      if (clock() - t0 >= budgetMs) return;
    }
    ix.seal();
  }, 400);
  byChannels.set(channels, ix);
  return ix;
}

/** Upcoming soonest first, then the ended ones (recordings), the latest first (ProgrammeSearch's order). */
function order(p: Programme, now: number): number {
  return p.stop > now ? p.start - now : Number.MAX_SAFE_INTEGER / 2 + (now - p.start);
}

/** The programme hits as the TV's ProgrammeSearch reports them: best title first; among equals what is on now, then what comes soonest. */
export function rankProgrammes(hits: ReadonlyArray<Hit<ProgrammeEntry>>, now: number, limit = 200): ProgrammeHit[] {
  return hits
    .map((h) => ({ channel: h.item.channel, programme: h.item.programme, rank: h.rank, live: h.item.programme.start <= now && now < h.item.programme.stop }))
    .sort((a, b) => a.rank - b.rank || Number(b.live) - Number(a.live) || order(a.programme, now) - order(b.programme, now))
    .slice(0, limit);
}

/** The channels a tap on a result may step through: the found channels, then those of the found programmes, each once. */
export function playableOf(live: readonly Channel[], tv: ReadonlyArray<{ channel: Channel }>): Channel[] {
  const seen = new Set<string>();
  const out: Channel[] = [];
  for (const c of live) if (!seen.has(c.id)) { seen.add(c.id); out.push(c); }
  for (const h of tv) if (!seen.has(h.channel.id)) { seen.add(h.channel.id); out.push(h.channel); }
  return out;
}
