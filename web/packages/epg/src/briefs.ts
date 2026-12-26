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

  /** [back]: how much earlier what is on now aired in the guide (Settings › guide time shift). */
  constructor(private readonly now: number, private readonly budget = BRIEF_BUDGET, private readonly back = 0) { this.until = now + BRIEF_AHEAD_MS; }

  add(id: string, p: Programme): void {
    if (!p.desc || p.stop <= this.now - this.back || p.start >= this.until) return;
    const cut = briefText(p.desc, p.start, this.now);
    const known = this.texts.get(cut);
    const text = known ?? cut, more = known === undefined ? text.length : 0;
    const at = slotOf(p.start);
    // What is on now stays whatever its size; the rest gives way from the far end.
    while (more > 0 && this.chars + more > this.budget) {
      let last = -Infinity;
      this.slots.forEach((_, k) => { if (k > last) last = k; });
      const far = Math.max(last, at);
      if (far <= slotOf(this.now)) { if (p.start > this.now) return; break; }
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
