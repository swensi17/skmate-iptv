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
/** All of them together, in characters: about 1.5 MB of memory while a guide arrives, a fifth of that stored packed. */
export const BRIEF_BUDGET = 800_000;
/** The fallback kept beside the full ones, in case the store turns out full. */
export const BRIEF_SPARE = 300_000;

export type FlatRows = Map<string, Array<number | string>>;
type Slot = { chars: number; groups: Map<number, FlatRows> };

/**
 * Short descriptions of what is on and coming, within a fixed size. What does not go in is the far end of the day, never
 * all of them: a TV whose store was full once showed no description at all from then on (#5032, #5047, #5053).
 */
export class Briefs {
  private readonly slots = new Map<number, Slot>();
  private chars = 0;
  /** Programmes starting from here on have none. */
  until: number;

  /** [back]: how much earlier what is on now aired in the guide (Settings › guide time shift). */
  constructor(private readonly now: number, private readonly budget = BRIEF_BUDGET, private readonly back = 0) { this.until = now + BRIEF_AHEAD_MS; }

  add(id: string, p: Programme): void {
    if (!p.desc || p.stop <= this.now - this.back || p.start >= this.until) return;
    const text = p.desc.length > BRIEF_MAX ? `${p.desc.slice(0, BRIEF_MAX - 1)}…` : p.desc;
    const at = slotOf(p.start);
    // What is on now stays whatever its size; the rest gives way from the far end.
    while (this.chars + text.length > this.budget) {
      let last = -Infinity;
      this.slots.forEach((_, k) => { if (k > last) last = k; });
      const far = Math.max(last, at);
      if (far <= slotOf(this.now)) { if (p.start > this.now) return; break; }
      this.chars -= this.slots.get(far)?.chars ?? 0;
      this.slots.delete(far);
      this.until = far * SLOT_MS;
      if (p.start >= this.until) return;
    }
    let slot = this.slots.get(at);
    if (!slot) this.slots.set(at, (slot = { chars: 0, groups: new Map() }));
    const g = groupOf(id);
    let rows = slot.groups.get(g);
    if (!rows) slot.groups.set(g, (rows = new Map()));
    const flat = rows.get(id);
    if (flat) flat.push(p.start, text); else rows.set(id, [p.start, text]);
    slot.chars += text.length;
    this.chars += text.length;
  }

  get size(): number { return this.chars; }

  /** The records, the nearest hours first. */
  records(): Array<{ slot: number; group: number; rows: FlatRows }> {
    const out: Array<{ slot: number; group: number; rows: FlatRows }> = [];
    this.slots.forEach((s, slot) => s.groups.forEach((rows, group) => out.push({ slot, group, rows })));
    return out.sort((a, b) => a.slot - b.slot || a.group - b.group);
  }
}
