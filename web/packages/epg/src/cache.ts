import { normalize, QueryVariants } from "@skmate/core";
import { isQuotaError, MemoryKv, prefixRange, type GuideKv, type KeyRange } from "./kv";
import { GuideData, type GuideBacking, type ProgrammeTable } from "./store";
import type { GuideSink } from "./sync";
import type { Programme } from "./xmltv";
import { breathe } from "./yielder";
import { BRIEF_BUDGET, BRIEF_SPARE, Briefs, DESC_MAX, groupOf, SLOT_MS, slotOf, TAIL_BUDGET, wholeText } from "./briefs";

/*
 * The guide kept in IndexedDB, as the Android app keeps it in its database: every day the viewer chose (Settings ›
 * days of guide kept, 7 by default), written while the guide downloads and read back a few hours at a time.
 *
 * Memory stays a function of the screen, not of the catalogue (Android EpgViewModel's row cache): what is on and the
 * next day are in memory for the home screen, the lists and the player; the grid asks for the hours it scrolls to,
 * and hours it has left are dropped again. Descriptions, the bulk of a guide, stay on disk except for what is on soon.
 *
 * Layout, one IndexedDB store of string keys (pid = playlist, gen = the download that wrote it):
 *   m|pid                          GuideMeta: links, logos, which blocks hold rows
 *   b|pid|gen|block|seq            programmes ending in that 6-hour block, from one batch of the download
 *   x|pid|gen|slot|group|seq       descriptions of programmes starting in that 3-hour slot, a quarter of the channels
 *   x|pid|gen|T<slot>|group|0      what the short descriptions of that slot leave out (briefs.ts)
 * A new download writes its own gen, and its last write swaps the meta and drops every other gen at once.
 */

const HOUR = 3_600_000;
export const DAY_MS = 24 * HOUR;
/** Programmes are stored by the 6-hour block they end in: the smallest piece read into memory. */
export const BLOCK_MS = 6 * HOUR;
/** A programme that is over stays stored this long (Android RECENT_PAST_MS)... */
export const STORED_PAST_MS = 6 * HOUR;
/** ...and in memory this long: the grid shows two hours back. */
export const MEMORY_PAST_MS = 3 * HOUR;
/** Always in memory, whatever the grid shows: what is on and the day after (home, lists, player, search). */
export const BASE_AHEAD_MS = 30 * HOUR;
/** Descriptions are in memory for what is on now and starts within this. */
export const NEAR_DESC_MS = 3 * HOUR;
/** The download writes a batch every this many programmes: memory while a week of guide arrives stays small. */
const FLUSH_AT = 5_000;
/** How far ahead a download that had to stay in memory reads. */
const SPILL_AHEAD_MS = 2 * DAY_MS;
/** Records per IndexedDB transaction while a download is written: each is one short task, the remote in between. */
const PUTS_PER_TASK = 6;
/** Description tables kept for the guide's cursor (one is about a megabyte). */
const DESC_TABLES = 2;

export const blockOf = (stop: number): number => Math.floor((stop - 1) / BLOCK_MS);

/** A stored record: channel ids and, at the same index, that channel's flat rows. */
interface Rec { ids: string[]; rows: Array<Array<number | string>> }

export interface GuideMeta {
  v: 3;
  gen: number;
  /** When the guide was downloaded. */
  at: number;
  /** The days kept the download was asked for. */
  days: number;
  links: Array<[string, string]>;
  logos: Array<[string, string]>;
  /** Guide channels that have programmes. */
  ids: string[];
  /** Blocks that hold programmes. */
  blocks: number[];
  /** The last programme's end. */
  until: number;
  /** How far back aired programmes were kept (the archive's depth, 2.6.3); missing: the 6 hours before it. */
  past?: number;
  /** Which channels the links were made for (a fingerprint of their ids): another set links again (2.6.9). */
  chans?: string;
  /** A first guide still downloading when it was kept (#perf): shown at the next start, and downloaded again. */
  partial?: boolean;
  /** Which sources it was asked of (a fingerprint of the viewer's choice): another choice downloads again. */
  srcs?: string;
  /** The guides it was asked of, by address: one turned off since asks for no download, one turned on does. */
  asked?: string[];
  /** Channels no guide knew: only those that are new since are a reason to link again. */
  none?: string[];
  /** The files it was read from as their servers told them (date and mark); "" when they said neither, "!" for one that did not answer. */
  stamps?: Array<[string, string]>;
  /** When the servers last said those files are still the same. */
  seen?: number;
  /** When a newer download was last thrown away for knowing less than this one. */
  tried?: number;
  /** Whether descriptions were written (dropped when the disk was full). */
  desc: boolean;
  /** Descriptions reach this far (missing: a guide from before 2.9.21, which may have none). */
  descTo?: number;
}

const safe = (pid: string) => pid.replace(/\|/g, "_");
const metaKey = (pid: string) => `m|${safe(pid)}`;
/** The playlist's meta alone: as a prefix, "1" also took the metas of "10" and "1@p2". */
const metaOnly = (pid: string): KeyRange => [metaKey(pid), `${metaKey(pid)}\u0000`];
const rowsPrefix = (pid: string) => `b|${safe(pid)}|`;
const descPrefix = (pid: string) => `x|${safe(pid)}|`;

/**
 * The gens under [prefix] older than [gen]: what a finished download drops. A newer one may still be writing (a
 * second window of the app downloading the same guide) and is left alone; it drops this one when it finishes.
 * Gens are millisecond times, all of 13 digits, so their text sorts as their number does.
 */
function olderThan(prefix: string, gen: number): KeyRange[] {
  return [[prefix, `${prefix}${gen}|`]];
}

function pack(m: Map<string, Array<number | string>>): Rec {
  const rec: Rec = { ids: [], rows: [] };
  m.forEach((rows, id) => { rec.ids.push(id); rec.rows.push(rows); });
  return rec;
}

function isRec(v: unknown): v is Rec {
  const r = v as Rec | null;
  return !!r && Array.isArray(r.ids) && Array.isArray(r.rows);
}

/**
 * Takes the programmes of a download ([syncGuides]'s sink) and writes them in batches under a new gen; [commit]
 * makes them the guide, [abort] throws them away. A full disk costs the far descriptions, not the guide.
 */
export class GuideWriter implements GuideSink {
  private blocks = new Map<number, Map<string, Array<number | string>>>();
  private descs = new Map<string, Map<string, Array<number | string>>>();
  private seq = 0;
  private count = 0;
  private withDesc = true;
  private briefs: Briefs;
  /** What the short descriptions leave out; none while whole ones are kept. */
  private tails: Briefs | null = null;
  private swept = false;
  private readonly ids = new Set<string>();
  private readonly blockSet = new Set<number>();
  private until = 0;
  /** Programmes written so far (tests, logs). */
  written = 0;

  /** How far back the download kept aired programmes; written into the meta. */
  past = STORED_PAST_MS;
  /** See [GuideMeta.chans]. */
  chans = "";
  /** See [GuideMeta.srcs]. */
  srcs = "";
  /** What else is noted of this download (see [GuideMeta]). */
  more: Pick<GuideMeta, "asked" | "none" | "stamps"> = {};
  /**
   * Descriptions are stored only for programmes touching this span: they are most of what a guide weighs on a TV's
   * disk. Titles and times are stored for every day. All of them by default.
   */
  descFrom = -Infinity;
  descUntil = Infinity;

  /** The store took no more: what was written of this download and the rest of it are in memory (see [spill]). */
  spilled: MemoryKv | null = null;
  private readonly disk: GuideKv;

  constructor(private kv: GuideKv, private readonly pid: string, readonly gen: number = Date.now()) { this.disk = kv; this.briefs = new Briefs(gen, BRIEF_SPARE); }

  /** A TV with little room: only short descriptions of the hours ahead, within a fixed size (see [Briefs]). */
  brief(back = 0, budget?: number): void {
    this.withDesc = false;
    // A size given is all there is: a fifth of it goes to the rests.
    this.briefs = new Briefs(this.gen, budget === undefined ? BRIEF_BUDGET : budget * 0.8, back);
    this.tails = budget !== undefined || this.kv.persistent ? new Briefs(this.gen, budget === undefined ? TAIL_BUDGET : budget * 0.2, back, true) : null;
  }

  /** The store took neither the whole descriptions nor the short ones: the next guide is to bring short ones alone. */
  lost = false;

  /** Where this download's rows are now: the store it was given, or the memory it had to move to. */
  get store(): GuideKv { return this.kv; }

  add(id: string, p: Programme): void {
    if (this.spilled && p.start >= this.gen + SPILL_AHEAD_MS) return;
    const block = blockOf(p.stop);
    let rows = this.blocks.get(block);
    if (!rows) this.blocks.set(block, (rows = new Map()));
    const flat = rows.get(id);
    if (flat) flat.push(p.start, p.stop, p.title); else rows.set(id, [p.start, p.stop, p.title]);
    this.briefs.add(id, p);
    this.tails?.add(id, p);
    if (this.withDesc && p.desc && p.stop > this.descFrom && p.start < this.descUntil) {
      const key = `${slotOf(p.start)}|${groupOf(id)}`;
      let d = this.descs.get(key);
      if (!d) this.descs.set(key, (d = new Map()));
      const text = p.desc.length > DESC_MAX ? `${p.desc.slice(0, DESC_MAX - 1)}…` : p.desc;
      const list = d.get(id);
      if (list) list.push(p.start, text); else d.set(id, [p.start, text]);
    }
    this.ids.add(id);
    this.blockSet.add(block);
    if (p.stop > this.until) this.until = p.stop;
    this.count++;
  }

  get full(): boolean { return this.count >= FLUSH_AT; }

  async flush(): Promise<void> {
    if (this.count === 0) return;
    const seq = this.seq++;
    const pid = safe(this.pid);
    const rows: Array<[string, unknown]> = [];
    const descs: Array<[string, unknown]> = [];
    this.blocks.forEach((m, b) => rows.push([`b|${pid}|${this.gen}|${b}|${seq}`, pack(m)]));
    this.descs.forEach((m, k) => descs.push([`x|${pid}|${this.gen}|${k}|${seq}`, pack(m)]));
    this.written += this.count;
    this.blocks = new Map();
    this.descs = new Map();
    this.count = 0;
    const put = async () => {
      const all = this.withDesc ? rows.concat(descs) : rows;
      for (let i = 0; i < all.length; i += PUTS_PER_TASK) {
        if (i > 0) await breathe();
        await this.kv.write(all.slice(i, i + PUTS_PER_TASK));
      }
    };
    try {
      await put();
    } catch (e) {
      if (!isQuotaError(e)) throw e;
      // The disk is full. First what nobody reads goes (sweep), and the batch is tried again.
      if (!this.swept) {
        this.swept = true;
        await this.sweep();
        try { await put(); return; } catch (again) { if (!isQuotaError(again)) throw again; }
      }
      if (!this.withDesc) {
        // Short descriptions wait for the end, the rows alone did not fit beside the guide kept: on into memory with them.
        if (this.spilled) throw e;
        await this.spill();
        await this.kv.write(rows);
        return;
      }
      // Still full: the whole descriptions go (the old guide's too), the short ones follow at the end ([commit]).
      this.withDesc = false;
      try { await this.kv.write(rows, [prefixRange(descPrefix(this.pid))]); } catch (last) {
        if (!isQuotaError(last) || this.spilled) throw last;
        await this.spill();
        await this.kv.write(rows);
      }
    }
  }

  /**
   * Not even the programmes fit: the download goes on into memory instead of failing (it was started over with fewer
   * days, up to three downloads in a row, and the viewer read "not enough space" meanwhile). Two days ahead at most.
   */
  private async spill(): Promise<void> {
    const memory = new MemoryKv();
    const rows: Array<[string, unknown]> = [];
    const last = blockOf(this.gen + SPILL_AHEAD_MS);
    const own = `${rowsPrefix(this.pid)}${this.gen}|`;
    await this.disk.scan(own, (k, v) => { if (Number(k.slice(own.length).split("|")[0]) <= last) rows.push([k, v]); });
    await memory.write(rows);
    this.spilled = memory;
    this.kv = memory;
    if (this.until > this.gen + SPILL_AHEAD_MS) this.until = this.gen + SPILL_AHEAD_MS;
    await this.disk.write([], [prefixRange(own), prefixRange(`${descPrefix(this.pid)}${this.gen}|`)]).catch(() => undefined);
  }

  /**
   * Room on a full disk (a Tizen 10 set said QuotaExceededError at every download and never had a guide): the rows of
   * downloads that never finished (the TV switched off halfway leaves them, nothing dropped them since), and the
   * guides of the other playlists, which are downloaded again when one is opened. The stored guide of this playlist
   * and this download stay.
   */
  private async sweep(): Promise<void> {
    const current = await readGuideMeta(this.kv, this.pid).catch(() => null);
    const drops: KeyRange[] = [];
    for (const p of [rowsPrefix(this.pid), descPrefix(this.pid)]) {
      const keep = current && current.gen < this.gen ? current.gen : null;
      if (keep === null) drops.push([p, `${p}${this.gen}|`]);
      else drops.push([p, `${p}${keep}|`], [`${p}${keep}|\uffff`, `${p}${this.gen}|`]);
      // A gen after this one may be another window's download still running: left alone.
    }
    for (const kind of ["b|", "x|"]) {
      const own = `${kind}${safe(this.pid)}|`;
      drops.push([kind, own], [`${own}\uffff`, `${kind}\uffff`]);
    }
    const meta = metaKey(this.pid);
    drops.push(["m|", meta], [`${meta}\u0000`, "m|\uffff"]);
    await this.kv.write([], drops);
  }

  /**
   * What is written so far as a guide that can be read (not stored as the playlist's guide): with nothing stored yet,
   * the first source's channels are shown while the next sources still download. Call after [flush].
   */
  draft(links: Map<string, string>, logos: Map<string, string>, at: number, days: number): GuideMeta {
    return this.metaOf(links, logos, at, days);
  }

  private metaOf(links: Map<string, string>, logos: Map<string, string>, at: number, days: number): GuideMeta {
    const usedLogos: Array<[string, string]> = [];
    // Not Array.from: the oldest TVs have none of their own, and ten thousand links through the stand-in's iterator held
    // the remote for half a second, every few seconds of a first download.
    const epgs = new Set<string>();
    const pairs: Array<[string, string]> = [];
    links.forEach((epg, id) => { pairs.push([id, epg]); epgs.add(epg); });
    logos.forEach((url, id) => { if (epgs.has(id)) usedLogos.push([id, url]); });
    return {
      v: 3, gen: this.gen, at, days, links: pairs, logos: usedLogos,
      ids: Array.from(this.ids), blocks: Array.from(this.blockSet).sort((a, b) => a - b), until: this.until, desc: this.withDesc,
      descTo: this.withDesc ? Math.min(this.descUntil, this.until) : 0,
      past: this.past, chans: this.chans, srcs: this.srcs, ...this.more,
    };
  }

  /**
   * Makes what was written the guide of the playlist, and drops the guide it replaces. When a newer download has
   * finished meanwhile (another window of the app), that one stays the guide and this one is dropped instead.
   */
  async commit(links: Map<string, string>, logos: Map<string, string>, at: number, days: number): Promise<GuideMeta> {
    await this.flush();
    const current = await readGuideMeta(this.kv, this.pid);
    if (current && current.gen > this.gen) { await this.abort(); return current; }
    const write = async () => {
      const meta = this.metaOf(links, logos, at, this.spilled ? Math.min(days, SPILL_AHEAD_MS / DAY_MS) : days);
      await this.kv.write([[metaKey(this.pid), meta]], olderThan(rowsPrefix(this.pid), this.gen).concat(olderThan(descPrefix(this.pid), this.gen)));
      return meta;
    };
    let meta: GuideMeta;
    try { meta = await write(); } catch (e) {
      if (!isQuotaError(e) || this.spilled) throw e;
      this.withDesc = false;
      await this.spill();
      meta = await write();
    }
    if (this.withDesc) return meta;
    const full = await addDescs(this.kv, this.pid, meta, this.briefs.records().map((r): DescPut => [r.slot, `${r.group}|0`, pack(r.rows)]), this.briefs.until);
    this.lost = !full.desc && this.briefs.size > 0;
    if (full.desc) await this.putTails();
    return full;
  }

  /** The rests go in last, the nearest hours first, as many as fit: without them a description is the short one. */
  private async putTails(): Promise<void> {
    for (const r of this.tails?.records() ?? []) {
      await breathe();
      try { await this.kv.write([[`${descPrefix(this.pid)}${this.gen}|T${r.slot}|${r.group}|0`, pack(r.rows)]]); } catch (e) { if (isQuotaError(e)) return; throw e; }
    }
  }

  /**
   * Keeps what is written so far as the playlist's guide while there is no complete one: an app closed during its
   * first download shows these channels at the next start instead of downloading everything again before any shows.
   */
  async keepDraft(links: Map<string, string>, logos: Map<string, string>, at: number, days: number): Promise<void> {
    const current = await readGuideMeta(this.kv, this.pid);
    if (current && !current.partial) return; // a complete guide stays until this one is committed
    await this.kv.write([[metaKey(this.pid), { ...this.metaOf(links, logos, at, days), partial: true }]]).catch((e: unknown) => { if (!isQuotaError(e)) throw e; });
  }

  /** A download that failed or found nothing: what it wrote goes, the old guide stays. */
  async abort(): Promise<void> {
    const pid = safe(this.pid);
    const current = await readGuideMeta(this.kv, this.pid).catch(() => null);
    const drop = current?.partial && current.gen === this.gen ? [metaOnly(this.pid)] : [];
    return this.kv.write([], [prefixRange(`b|${pid}|${this.gen}|`), prefixRange(`x|${pid}|${this.gen}|`), ...drop]);
  }
}

type DescPut = [slot: number, rest: string, rec: unknown];

/**
 * Writes descriptions beside the stored guide [meta], the nearest hours first, as many as the store takes: what does not
 * go in is the far end. Never costs the guide itself.
 */
async function addDescs(kv: GuideKv, pid: string, meta: GuideMeta, puts: readonly DescPut[], until: number): Promise<GuideMeta> {
  let to = until;
  let some = false;
  for (const [slot, rest, rec] of puts) {
    await breathe();
    try { await kv.write([[`${descPrefix(pid)}${meta.gen}|${slot}|${rest}`, rec]]); some = true; } catch (e) {
      if (!isQuotaError(e)) throw e;
      to = Math.min(to, slot * SLOT_MS);
      break;
    }
  }
  // Not one went in: asked again with the next guide, not at every look.
  const full: GuideMeta = { ...meta, desc: some, descTo: some || puts.length === 0 ? to : until };
  await kv.write([[metaKey(pid), full]]).catch((e: unknown) => { if (!isQuotaError(e)) throw e; });
  return full;
}

/** The stored guide of [pid], or null when there is none (or one from an older version). */
export async function readGuideMeta(kv: GuideKv, pid: string): Promise<GuideMeta | null> {
  const m = await kv.get<GuideMeta>(metaKey(pid));
  return m && m.v === 3 && Array.isArray(m.links) && Array.isArray(m.blocks) ? m : null;
}

/** Writes a note into the stored guide's meta; nothing when another download has replaced it meanwhile. */
export async function noteGuide(kv: GuideKv, pid: string, meta: GuideMeta, note: Pick<GuideMeta, "seen" | "tried">): Promise<void> {
  Object.assign(meta, note);
  const now = await readGuideMeta(kv, pid);
  if (now && now.gen === meta.gen) await kv.write([[metaKey(pid), { ...now, ...note }]]);
}

/**
 * The guide [meta] in [from] written into [to] (a store made anew), only what [span] keeps of it. Rejects when that does
 * not fit either; descriptions are copied as far ahead as there is room.
 */
export async function copyGuide(from: GuideKv, to: GuideKv, pid: string, meta: GuideMeta, span: { days: number; past: number }, now = Date.now()): Promise<GuideMeta> {
  const after = now - span.past, before = now + span.days * DAY_MS;
  const own = `${rowsPrefix(pid)}${meta.gen}|`;
  const rows: Array<[string, unknown]> = [];
  const blocks = new Set<number>();
  await from.scan(own, (k, v) => {
    if (!isRec(v)) return;
    const rec: Rec = { ids: [], rows: [] };
    v.ids.forEach((id, i) => {
      const flat = v.rows[i] ?? [];
      const kept: Array<number | string> = [];
      for (let j = 0; j + 2 < flat.length; j += 3) if ((flat[j + 1] as number) > after && (flat[j] as number) < before) kept.push(flat[j] as number, flat[j + 1] as number, flat[j + 2] as string);
      if (kept.length > 0) { rec.ids.push(id); rec.rows.push(kept); }
    });
    if (rec.ids.length > 0) { rows.push([k, rec]); blocks.add(Number(k.slice(own.length).split("|")[0])); }
  });
  for (let i = 0; i < rows.length; i += PUTS_PER_TASK) { await breathe(); await to.write(rows.slice(i, i + PUTS_PER_TASK)); }
  const kept: GuideMeta = { ...meta, days: Math.min(meta.days, span.days), past: Math.min(meta.past ?? STORED_PAST_MS, span.past), until: Math.min(meta.until, before), blocks: Array.from(blocks).sort((a, b) => a - b), desc: false };
  await to.write([[metaKey(pid), kept]]);
  if (!meta.desc) return kept;
  const from0 = `${descPrefix(pid)}${meta.gen}|`;
  const puts: DescPut[] = [];
  await from.scan(from0, (k, v) => {
    const rest = k.slice(from0.length), cut = rest.indexOf("|"), slot = Number(rest.slice(0, cut));
    if ((slot + 1) * SLOT_MS > now && slot * SLOT_MS < before) puts.push([slot, rest.slice(cut + 1), v]);
  });
  return addDescs(to, pid, kept, puts.sort((a, b) => a[0] - b[0]), Math.min(meta.descTo ?? before, before));
}

/** Forgets the stored guide of [pid] entirely. */
export function clearStoredGuide(kv: GuideKv, pid: string): Promise<void> {
  return kv.write([], [metaOnly(pid), prefixRange(rowsPrefix(pid)), prefixRange(descPrefix(pid))]);
}

/** Sorts a channel's programmes by start where pieces met out of order, and drops the same programme twice. */
function tidy(list: Programme[]): Programme[] {
  let sorted = true;
  for (let i = 1; i < list.length; i++) if ((list[i] as Programme).start < (list[i - 1] as Programme).start) { sorted = false; break; }
  const src = sorted ? list : list.slice().sort((a, b) => a.start - b.start);
  let dup = false;
  for (let i = 1; i < src.length && !dup; i++) {
    const p = src[i] as Programme;
    for (let j = i - 1; j >= 0 && (src[j] as Programme).start === p.start; j--) if ((src[j] as Programme).title === p.title) { dup = true; break; }
  }
  if (!dup) return src;
  const out: Programme[] = [];
  for (const p of src) {
    let seen = false;
    for (let j = out.length - 1; j >= 0 && (out[j] as Programme).start === p.start; j--) if ((out[j] as Programme).title === p.title) { seen = true; break; }
    if (!seen) out.push(p);
  }
  return out;
}

/** How many channels' joined lists go from one snapshot to the next: those on screen, not every channel looked through. */
const JOINED_KEPT = 500;
interface Joined { parts: Programme[][]; list: Programme[] }

/**
 * The blocks in memory as one table of channels. A channel's pieces are joined when it is first asked for: joining
 * all twenty thousand each time the grid read some hours held the remote for a third of a second on a TV. A channel
 * whose pieces are the same as before keeps its very list, so its row is not drawn anew.
 */
class JoinedProgrammes implements ProgrammeTable {
  private made = new Map<string, Programme[]>();
  constructor(private pieces: ReadonlyArray<Map<string, Programme[]>>, private readonly kept: Map<string, Joined>) {}

  get(id: string): Programme[] | undefined {
    const had = this.made.get(id);
    if (had) return had;
    const parts: Programme[][] = [];
    for (const m of this.pieces) { const l = m.get(id); if (l) parts.push(l); }
    if (parts.length === 0) return undefined;
    const was = this.kept.get(id);
    let list: Programme[];
    if (was && was.parts.length === parts.length && was.parts.every((x, i) => x === parts[i])) list = was.list;
    else {
      let all = parts[0] as Programme[];
      for (let i = 1; i < parts.length; i++) all = all.concat(parts[i] as Programme[]);
      list = tidy(all);
      if (was || this.kept.size < JOINED_KEPT) this.kept.set(id, { parts, list });
    }
    this.made.set(id, list);
    return list;
  }

  has(id: string): boolean { return this.made.has(id) || this.pieces.some((m) => m.has(id)); }

  forEach(each: (list: Programme[], id: string) => void): void {
    this.ids().forEach((id) => each(this.get(id) as Programme[], id));
  }

  get size(): number { return this.ids().size; }

  set(id: string, list: Programme[]): this { this.whole(); this.made.set(id, list); return this; }
  delete(id: string): boolean { this.whole(); return this.made.delete(id); }

  private ids(): Set<string> {
    const ids = new Set<string>();
    this.pieces.forEach((m) => m.forEach((_l, id) => ids.add(id)));
    this.made.forEach((_l, id) => ids.add(id));
    return ids;
  }

  /** Changed by hand: from here on a table of its own. */
  private whole(): void { this.ids().forEach((id) => this.get(id)); this.pieces = []; }
}

/**
 * The stored guide of one playlist as it is read: the blocks in memory (already moved by the time shift), the
 * descriptions of what is on soon, and the [GuideData] the screens get. Every change goes through one queue, so a
 * scroll, a shift and the clock never read the same block twice at once.
 */
export class GuideCache {
  private readonly pieces = new Map<number, Map<string, Programme[]>>();
  private readonly blocks: Set<number>;
  /** Blocks looked for, those the guide has nothing in as well: what tells a hole in it from hours not read yet. */
  private asked = new Set<number>();
  private readonly stored: Set<string>;
  private readonly links: Map<string, string>;
  private readonly logos: Map<string, string>;
  private readonly tables = new Map<string, Promise<Map<string, Map<number, string>>>>();
  private near: Programme[] = [];
  private queue: Promise<unknown> = Promise.resolve();
  private closed = false;
  /** See [JoinedProgrammes]. */
  private joined = new Map<string, Joined>();
  /** Hours near now were read in (or moved) since the descriptions were last given out: [refreshNear] has work. */
  nearStale = true;
  /** Programmes in memory now (tests, logs). */
  get inMemory(): number { let n = 0; this.pieces.forEach((m) => m.forEach((l) => { n += l.length; })); return n; }

  constructor(
    private readonly kv: GuideKv, private readonly pid: string, readonly meta: GuideMeta,
    private shiftMin = 0, private days = 7,
  ) {
    this.blocks = new Set(meta.blocks);
    this.stored = new Set(meta.ids);
    this.links = new Map(meta.links);
    this.logos = new Map(meta.logos);
  }

  /** Stops every read still queued (the playlist changed, or a new download replaced this guide). */
  close(): void { this.closed = true; }

  get shift(): number { return this.shiftMin; }

  private run<T>(f: () => Promise<T>): Promise<T> {
    const next = this.queue.then(() => (this.closed ? (false as unknown as T) : f()));
    this.queue = next.catch(() => undefined);
    return next;
  }

  /** The end of what may be shown: the stored guide's end, but no further than the days kept. */
  horizon(now: number): number {
    return Math.min(this.meta.until + this.shiftMin * 60_000, now + this.days * DAY_MS);
  }

  setDays(days: number): void { this.days = days; }

  /**
   * Holds in memory the programmes that reach into each of [ranges] (display time), and nothing else. Resolves
   * true when that changed what is in memory.
   */
  ensure(ranges: ReadonlyArray<[number, number]>, now: number): Promise<boolean> {
    return this.run(async () => {
      const shift = this.shiftMin * 60_000;
      const limit = now + this.days * DAY_MS;
      const wanted = new Set<number>();
      const asked = new Set<number>();
      for (const [from, to] of ranges) {
        const end = Math.min(to, limit) - shift;
        for (let b = Math.floor((from - shift) / BLOCK_MS); b <= blockOf(end + BLOCK_MS); b++) { asked.add(b); if (this.blocks.has(b)) wanted.add(b); }
      }
      let changed = false;
      asked.forEach((b) => { if (!this.blocks.has(b) && !this.asked.has(b)) changed = true; });
      for (const b of Array.from(this.pieces.keys())) if (!wanted.has(b)) { this.pieces.delete(b); changed = true; }
      const missing = Array.from(wanted).filter((b) => !this.pieces.has(b)).sort((a, b) => a - b);
      for (const b of missing) {
        if (this.closed) return false;
        this.pieces.set(b, await this.readBlock(b, now));
        if (b * BLOCK_MS + shift < now + BASE_AHEAD_MS) this.nearStale = true;
        changed = true;
      }
      this.asked = asked;
      return changed;
    });
  }

  /**
   * Programmes of the whole stored guide whose title holds [query] in any of its spellings (the typed one, the other
   * keyboard layout, transliterated: `QueryVariants`, as the channel search), read straight from storage and never
   * kept: a search finds a series later in the week or in the archive without a week in memory (#752). A title met
   * again (a series repeats all week) is normalised once. What is on and to come is looked through first, then the
   * archive from the latest day back, each up to [limit]: a common word used it all up on last week's programmes.
   */
  async findTitles(query: string, limit = 300, now = Date.now()): Promise<Array<{ epg: string; programme: Programme }>> {
    const variants = QueryVariants.of(query).all.filter((v) => v.length >= 2);
    const out: Array<{ epg: string; programme: Programme }> = [];
    if (variants.length === 0) return out;
    const seen = new Map<string, boolean>();
    const holds = (title: string): boolean => {
      let hit = seen.get(title);
      if (hit === undefined) { const n = normalize(title); hit = variants.some((v) => n.indexOf(v) >= 0); seen.set(title, hit); }
      return hit;
    };
    const shift = this.shiftMin * 60_000;
    const look = (block: number, most: number) => this.kv.scan(`b|${safe(this.pid)}|${this.meta.gen}|${block}|`, (_k, v) => {
      if (!isRec(v) || out.length >= most) return;
      for (let i = 0; i < v.ids.length && out.length < most; i++) {
        const flat = v.rows[i] ?? [];
        for (let j = 0; j + 2 < flat.length; j += 3) {
          const title = String(flat[j + 2]);
          if (!holds(title)) continue;
          out.push({ epg: v.ids[i] as string, programme: { start: (flat[j] as number) + shift, stop: (flat[j + 1] as number) + shift, title } });
          if (out.length >= most) break;
        }
      }
    });
    const blocks = Array.from(this.blocks).sort((a, b) => a - b);
    const current = blockOf(now - shift + 1);
    for (const b of blocks) if (b >= current && out.length < limit && !this.closed) await look(b, limit);
    const most = out.length + limit;
    for (const b of blocks.reverse()) if (b < current && out.length < most && !this.closed) await look(b, most);
    return out;
  }

  /**
   * All the stored programmes of guide channel [epgId] (display time, sorted), straight from storage and never kept: a
   * channel's programme for the whole archive held those days of every channel in memory (2.9.23).
   */
  async channel(epgId: string, now = Date.now()): Promise<Programme[]> {
    const shift = this.shiftMin * 60_000;
    const after = now - Math.max(MEMORY_PAST_MS, this.meta.past ?? 0), before = this.horizon(now);
    const out: Programme[] = [];
    for (const b of Array.from(this.blocks).sort((x, y) => x - y)) {
      if (this.closed) break;
      if ((b + 1) * BLOCK_MS + shift <= after || b * BLOCK_MS + shift >= before + BLOCK_MS) continue;
      await this.kv.scan(`b|${safe(this.pid)}|${this.meta.gen}|${b}|`, (_k, v) => {
        if (!isRec(v)) return;
        const flat = v.rows[v.ids.indexOf(epgId)] ?? [];
        for (let j = 0; j + 2 < flat.length; j += 3) {
          const start = (flat[j] as number) + shift, stop = (flat[j + 1] as number) + shift;
          if (stop > after && start < before) out.push({ start, stop, title: String(flat[j + 2]) });
        }
      });
    }
    return tidy(out);
  }

  private async readBlock(block: number, now: number): Promise<Map<string, Programme[]>> {
    const shift = this.shiftMin * 60_000;
    // A block asked for is read whole as far back as the guide keeps: the archive's days come with it (2.6.3).
    const after = now - Math.max(MEMORY_PAST_MS, this.meta.past ?? 0);
    const out = new Map<string, Programme[]>();
    await this.kv.scan(`b|${safe(this.pid)}|${this.meta.gen}|${block}|`, (_k, v) => {
      if (!isRec(v)) return;
      for (let i = 0; i < v.ids.length; i++) {
        const id = v.ids[i] as string;
        const flat = v.rows[i] ?? [];
        let list = out.get(id);
        for (let j = 0; j + 2 < flat.length; j += 3) {
          const stop = (flat[j + 1] as number) + shift;
          if (stop <= after) continue;
          if (!list) out.set(id, (list = []));
          list.push({ start: (flat[j] as number) + shift, stop, title: String(flat[j + 2]) });
        }
      }
    });
    return out; // sorted, and rid of a programme met twice, where a channel's pieces are joined
  }

  /** Moves the guide to [minutes] of shift (Settings › guide time shift). True when that changed it. */
  setShift(minutes: number): Promise<boolean> {
    return this.run(async () => {
      const delta = (minutes - this.shiftMin) * 60_000;
      if (delta === 0) return false;
      this.shiftMin = minutes;
      // Tables of their own: a snapshot taken before still reads the old ones.
      Array.from(this.pieces.keys()).forEach((b) => {
        const moved = new Map<string, Programme[]>();
        (this.pieces.get(b) as Map<string, Programme[]>).forEach((list, id) => moved.set(id, list.map((p) => ({ start: p.start + delta, stop: p.stop + delta, title: p.title }))));
        this.pieces.set(b, moved);
      });
      this.near = [];
      this.nearStale = true;
      this.tables.clear();
      return true;
    });
  }

  /**
   * Gives what is on now and soon its description (the home screen and the lists show it), and takes it from
   * what is no longer soon. True when that changed anything.
   */
  refreshNear(now: number, ahead = NEAR_DESC_MS): Promise<boolean> {
    return this.run(async () => {
      if (!this.meta.desc) return false;
      const shift = this.shiftMin * 60_000;
      const until = now + ahead;
      // The programmes that should carry a description: on now, or starting within [ahead].
      const want = new Map<string, Map<number, Programme>>();
      let earliest = now;
      this.pieces.forEach((m) => m.forEach((list, id) => {
        for (const p of list) {
          if (p.stop <= now || p.start >= until) continue;
          let byStart = want.get(id);
          if (!byStart) want.set(id, (byStart = new Map()));
          // The same programme met twice: the first is the one shown.
          if (byStart.get(p.start - shift)?.title !== p.title) byStart.set(p.start - shift, p);
          if (p.start < earliest) earliest = p.start;
        }
      }));
      const before = this.near;
      const next: Programme[] = [];
      for (let slot = slotOf(earliest - shift); slot <= slotOf(until - shift); slot++) {
        if (this.closed) return false;
        await this.kv.scan(`x|${safe(this.pid)}|${this.meta.gen}|${slot}|`, (_k, v) => {
          if (!isRec(v)) return;
          for (let i = 0; i < v.ids.length; i++) {
            const byStart = want.get(v.ids[i] as string);
            if (!byStart) continue;
            const flat = v.rows[i] ?? [];
            for (let j = 0; j + 1 < flat.length; j += 2) {
              const p = byStart.get(flat[j] as number);
              if (p && !p.desc) { p.desc = String(flat[j + 1]); next.push(p); }
            }
          }
        });
      }
      const keep = new Set(next);
      let changed = next.length > 0;
      for (const p of before) {
        if (p.stop > now && p.start < until) { keep.add(p); next.push(p); continue; }
        if (!keep.has(p) && p.desc !== undefined) { delete p.desc; changed = true; }
      }
      this.near = next;
      this.nearStale = false;
      return changed;
    });
  }

  /** The description of a programme of guide channel [epgId] starting at [start] (display time). */
  describe(epgId: string, start: number): Promise<string | undefined> {
    if (!this.meta.desc) return Promise.resolve(undefined);
    const raw = start - this.shiftMin * 60_000;
    const key = `${slotOf(raw)}|${groupOf(epgId)}`;
    let table = this.tables.get(key);
    if (!table) {
      const read = this.readTable(key);
      table = read;
      this.tables.set(key, read);
      // A read that failed (IndexedDB busy a moment) is not kept: the next look reads again.
      read.catch(() => { if (this.tables.get(key) === read) this.tables.delete(key); });
      if (this.tables.size > DESC_TABLES) this.tables.delete(this.tables.keys().next().value as string);
    }
    return table.then((t) => t.get(epgId)?.get(raw));
  }

  /** The same with what a short description left out, for the one who reads it whole; nothing of it is kept in memory. */
  async describeWhole(epgId: string, start: number): Promise<string | undefined> {
    const brief = await this.describe(epgId, start);
    if (!brief || brief.charAt(brief.length - 1) !== "…") return brief;
    const raw = start - this.shiftMin * 60_000;
    const tail = (await this.readTable(`T${slotOf(raw)}|${groupOf(epgId)}`).catch(() => null))?.get(epgId)?.get(raw);
    return tail ? wholeText(brief, tail) : brief;
  }

  private async readTable(key: string): Promise<Map<string, Map<number, string>>> {
    const out = new Map<string, Map<number, string>>();
    await this.kv.scan(`x|${safe(this.pid)}|${this.meta.gen}|${key}|`, (_k, v) => {
      if (!isRec(v)) return;
      for (let i = 0; i < v.ids.length; i++) {
        const id = v.ids[i] as string;
        let m = out.get(id);
        if (!m) out.set(id, (m = new Map()));
        const flat = v.rows[i] ?? [];
        for (let j = 0; j + 1 < flat.length; j += 2) m.set(flat[j] as number, String(flat[j + 1]));
      }
    });
    return out;
  }

  /**
   * The guide as the screens see it: the blocks in memory joined channel by channel. [onNeed] hears when the grid
   * asks for hours that are not in memory (the owner then calls [ensure] and takes a new snapshot).
   */
  snapshot(now: number, onNeed?: (from: number, to: number) => void): GuideData {
    const backing: GuideBacking = { need: (from, to) => onNeed?.(from, to), describe: (epg, start) => this.describe(epg, start), describeWhole: (epg, start) => this.describeWhole(epg, start), find: (q, limit) => this.findTitles(q, limit), channel: (epg) => this.channel(epg) };
    if (this.joined.size >= JOINED_KEPT) this.joined = new Map();
    const order = Array.from(this.pieces.keys()).sort((a, b) => a - b);
    const merged = new JoinedProgrammes(order.map((b) => this.pieces.get(b) as Map<string, Programme[]>), this.joined);
    const asked = this.asked, shift = this.shiftMin * 60_000;
    const loaded = (from: number, to: number) => {
      for (let b = Math.floor((from - shift) / BLOCK_MS); b <= blockOf(to - shift); b++) if (!asked.has(b)) return false;
      return true;
    };
    return new GuideData(this.links, merged, this.meta.at, this.logos, {
      horizon: this.horizon(now), stored: this.stored, shiftMin: this.shiftMin, backing, loaded,
    });
  }
}
