/**
 * Where the archive was left, per channel (Android 2.8.7 LiveViewModel archiveResume): opening the same programme from
 * the archive again carries on from that minute instead of its start. Kept once a minute, the moment rounded to it.
 */

const KEY = "skmate.archiveResume.v1";
/** Channels kept: the oldest go first beyond this, so the record stays small. */
const KEEP = 200;
/** A programme left in its first minute or last two starts over: there is nothing to carry on from. */
export const RESUME_MIN_INTO_MS = 60_000;
export const RESUME_MIN_LEFT_MS = 120_000;

type Store = Pick<Storage, "getItem" | "setItem">;
const local = (): Store | null => { try { return typeof localStorage === "undefined" ? null : localStorage; } catch { return null; } };

function read(store: Store | null): Record<string, number> {
  try {
    const o = JSON.parse(store?.getItem(KEY) ?? "{}") as unknown;
    return o && typeof o === "object" && !Array.isArray(o) ? (o as Record<string, number>) : {};
  } catch { return {}; }
}

/** Notes that [channelId]'s archive was being watched at [ms] (rounded down to the minute). */
export function keepArchivePlace(channelId: string, ms: number, store: Store | null = local()): void {
  if (!store || !isFinite(ms)) return;
  const all = read(store);
  delete all[channelId];
  all[channelId] = Math.floor(ms / 60_000) * 60_000;
  // Numeric ids come first in an object whatever their age: the one just kept must not be the one dropped.
  const ids = Object.keys(all).filter((id) => id !== channelId);
  for (let i = 0; i < ids.length + 1 - KEEP; i++) delete all[ids[i] as string];
  try { store.setItem(KEY, JSON.stringify(all)); } catch { /* storage full: it starts from the beginning next time */ }
}

/** The moment to start [programme] of [channelId] at: where it was left, unless that is at its very start or end. */
export function resumeMoment(channelId: string, programme: { start: number; stop: number }, store: Store | null = local()): number {
  const left = read(store)[channelId];
  const inside = typeof left === "number" && left >= programme.start + RESUME_MIN_INTO_MS && left <= programme.stop - RESUME_MIN_LEFT_MS;
  return inside ? left : programme.start;
}

/**
 * The wall-clock moment each archive address starts at, when it is not its programme's start (a rewind, a resumed
 * programme): the player counts the place it shows from it.
 */
export const SCRUB_FROM = new Map<string, number>();

/**
 * What to do when the moment asked for has the very address that plays now (a programme's start over again, a rewind within
 * an Xtream minute): opening it "again" changed nothing. [goal] and [now] are seconds into the piece.
 */
export function sameAddress(goal: number, now: number, canSeek: boolean): "seek" | "reopen" | "stay" | "next" {
  if (Math.abs(goal - now) < 1) return "stay";
  return canSeek ? "seek" : goal < now ? "reopen" : "next";
}
