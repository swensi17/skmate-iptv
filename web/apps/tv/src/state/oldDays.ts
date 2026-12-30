import type { Channel } from "@skmate/core";

/**
 * A TV with little room keeps a day of what has aired; the archive goes back a week, and its older programmes had no
 * names there (#6434). An aired programme is its time and title alone, some 30 bytes packed, and only channels with an
 * archive need it: the older days are kept as far as there is room for them beside everything else.
 */
const DAY_MS = 86_400_000;
const MB = 1024 * 1024;
/** A channel's day packed: 40 programmes of 32 bytes, more than measured on titles that never repeat. */
export const DAY_BYTES = 40 * 32;
/** What a TV with little room stores in any case: three days of every channel, and the short descriptions. */
const baseOf = (channels: number): number => channels * 3 * DAY_BYTES + MB;
/** The older days never take more than this, and never more than a quarter of what is left over. */
const MOST = 2 * MB;
/** Past this share of the room the store is made anew before each download (noRoom in epg/kv.ts). */
const CALM = 0.45;

/** Bytes the older days may take. An engine that does not tell its room gets none: there is nothing to reckon with. */
export function oldRoom(room: { usage: number; quota: number } | null, channels: number): number {
  if (!room) return 0;
  const base = baseOf(channels);
  const spare = (room.quota - room.usage - base) / 4;
  const calm = room.quota * CALM - room.usage - base;
  // Under that share now: it stays under. Over it with the guide alone: the store is made anew in any case.
  return Math.max(0, Math.min(MOST, spare, calm > 0 ? calm : Infinity));
}

/** How far back the archive's programmes are kept, all channels alike; [least] is what is kept in any case. */
export function oldPast(channels: ReadonlyArray<Pick<Channel, "catchupDays">>, bytes: number, least: number): number {
  for (let days = 7; days > 1; days--) {
    let weight = 0, deep = false;
    for (const c of channels) {
      const own = Math.min(days, c.catchupDays ?? 0);
      if (own >= days) deep = true;
      if (own > 1) weight += (own - 1) * DAY_BYTES;
    }
    if (deep && weight <= bytes) return Math.max(least, days * DAY_MS);
  }
  return least;
}

/** The store was full with them once: this TV goes on without them, as before. */
const KEY = "skmate.guideOldDays";
export const oldDaysOff = (): boolean => { try { return localStorage.getItem(KEY) === "0"; } catch { return true; } };
export const dropOldDays = (): void => { try { localStorage.setItem(KEY, "0"); } catch { /* read as off */ } };
