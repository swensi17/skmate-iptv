import type { Programme } from "./xmltv";

const HOUR = 3_600_000;
/** Descriptions lie in records by the 3-hour slot they start in, a quarter of the channels each. */
export const SLOT_MS = 3 * HOUR;
export const DESC_GROUPS = 4;
export const slotOf = (start: number): number => Math.floor(start / SLOT_MS);
export function groupOf(id: string): number {
  let h = 0;
  for (let i = 0; i < id.length; i++) h = (h * 31 + id.charCodeAt(i)) | 0;
  return (h >>> 0) % DESC_GROUPS;
}

/** How far ahead short descriptions are taken when they all go in. */
export const BRIEF_AHEAD_MS = 24 * HOUR;
/** A short description, for a TV with little room: the first sentences. */
export const BRIEF_MAX = 320;
/** And of what starts later than three hours from now: a sentence or two. A guide is read again within half a day. */
export const BRIEF_FAR = 160;
/**
 * All of them together, in characters, a text that repeats counted once: 4 MB of memory at most while a guide arrives,
 * under 1 MB stored packed. 1253 channels with a day ahead take 1.4-1.7 million; 800 000 reached one hour (#5286).
 */
export const BRIEF_BUDGET = 2_000_000;
/** On the TVs of 2014-2016. */
export const BRIEF_BUDGET_OLD = 1_000_000;
/** The fallback kept beside the full ones, in case the store turns out full. */
export const BRIEF_SPARE = 700_000;

/** [desc] of a programme starting at [start], cut to what is kept of it. Cut again, it stays the same. */
export function briefText(desc: string, start: number, now: number): string {
  const max = start > now + SLOT_MS ? BRIEF_FAR : BRIEF_MAX;
  return desc.length > max ? `${desc.slice(0, max - 1)}…` : desc;
}

/**
 * What a short description leaves out, for the window that tells the whole of it (#6137): kept apart, of what is on and
 * starts within these hours, and never read into memory but for the one programme asked about.
 */
export const TAIL_AHEAD_MS = 9 * HOUR;
/** All the rests together, in characters; on the TVs of 2014-2016 they come out of [BRIEF_BUDGET_OLD]. */
export const TAIL_BUDGET = 400_000;
/** A description is kept whole up to this length (#883: shown in full now); only a runaway text is cut. */
export const DESC_MAX = 3000;

/** The rest of [desc] after [briefText], a mark first (a copy of its own: a mere slice would hold the whole text); "" when nothing was cut. */
export function tailText(desc: string, start: number, now: number): string {
  const max = start > now + SLOT_MS ? BRIEF_FAR : BRIEF_MAX;
  return desc.length > max && start < now + TAIL_AHEAD_MS ? `…${desc.slice(max - 1, DESC_MAX)}` : "";
}
/** The two together again. */
export const wholeText = (brief: string, tail: string): string => brief.slice(0, -1) + tail.slice(1);
/** What a download on another thread sends of [desc] when short ones are kept: no more than is stored. */
export const sentText = (desc: string, start: number, now: number): string => (start < now + TAIL_AHEAD_MS ? desc.slice(0, DESC_MAX) : briefText(desc, start, now));

export type FlatRows = Map<string, Array<number | string>>;
type Slot = { chars: number; own: string[]; groups: Map<number, FlatRows> };

/**
 * Short descriptions of what is on and coming, within a fixed size. What does not go in is the far end of the day, never
 * all of them: a TV whose store was full once showed no description at all from then on (#5032, #5047, #5053).
 */
export class Briefs {
  private readonly slots = new Map<number, Slot>();
  private chars = 0;
  /** Each text once: series and the HD twin of a channel repeat theirs, half of a guide. */
  private readonly texts = new Map<string, string>();
  /** Programmes starting from here on have none. */
  until: number;

  /**
   * [back]: how much earlier what is on now aired in the guide (Settings › guide time shift).
   * [tails]: keeps [tailText] instead, and nothing past the budget, not even of what is on.
   */
  constructor(private readonly now: number, private readonly budget = BRIEF_BUDGET, private readonly back = 0, private readonly tails = false) { this.until = now + BRIEF_AHEAD_MS; }

  add(id: string, p: Programme): void {
    if (!p.desc || p.stop <= this.now - this.back || p.start >= this.until) return;
    const cut = (this.tails ? tailText : briefText)(p.desc, p.start, this.now);
    if (cut === "") return;
    const known = this.texts.get(cut);
    const text = known ?? cut, more = known === undefined ? text.length : 0;
    const at = slotOf(p.start);
    // What is on now stays whatever its size; the rest gives way from the far end.
    while (more > 0 && this.chars + more > this.budget) {
      let last = -Infinity;
      this.slots.forEach((_, k) => { if (k > last) last = k; });
      const far = Math.max(last, at);
      if (far <= slotOf(this.now)) { if (this.tails || p.start > this.now) return; break; }
      const gone = this.slots.get(far);
      if (gone) { this.chars -= gone.chars; gone.own.forEach((x) => this.texts.delete(x)); }
      this.slots.delete(far);
      this.until = far * SLOT_MS;
      if (p.start >= this.until) return;
    }
    let slot = this.slots.get(at);
    if (!slot) this.slots.set(at, (slot = { chars: 0, own: [], groups: new Map() }));
    const g = groupOf(id);
    let rows = slot.groups.get(g);
    if (!rows) slot.groups.set(g, (rows = new Map()));
    const flat = rows.get(id);
    if (flat) flat.push(p.start, text); else rows.set(id, [p.start, text]);
    if (more > 0) { slot.chars += more; slot.own.push(text); this.texts.set(text, text); }
    this.chars += more;
  }

  get size(): number { return this.chars; }

  /** The records, the nearest hours first. */
  records(): Array<{ slot: number; group: number; rows: FlatRows }> {
    const out: Array<{ slot: number; group: number; rows: FlatRows }> = [];
    this.slots.forEach((s, slot) => s.groups.forEach((rows, group) => out.push({ slot, group, rows })));
    return out.sort((a, b) => a.slot - b.slot || a.group - b.group);
  }
}
