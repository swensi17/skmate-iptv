/**
 * The timeline's ◀ ▶ (Android PlayerHud.kt, ArchiveSeekStepTest): a single press moves 10 s; held, or pressed fast
 * (≤ 450 ms apart), the step grows. Offsets are seconds back from live.
 */
export const MIN_OFFSET_SEC = 60;
export const QUICK_PRESS_MS = 450;

export function archiveStepSec(level: number): number {
  return level >= 35 ? 600 : level >= 20 ? 300 : level >= 10 ? 120 : level >= 5 ? 60 : level >= 2 ? 30 : 10;
}

/**
 * Where a press goes from [from]: back, no deeper than the archive keeps ([reach]) and at least a minute from live;
 * forward, live itself (0) once less than a minute would be left.
 */
export function archiveSeekTarget(from: number, step: number, back: boolean, reach: number): number {
  if (back) return from >= reach ? from : Math.min(reach, Math.max(MIN_OFFSET_SEC, from + step));
  const to = from - step;
  return to < MIN_OFFSET_SEC ? 0 : to;
}

/** Presses closer than this are one hold (a TV repeats a held key every 30-100 ms). */
export const HOLD_GAP_MS = 250;

/**
 * Held ◀ ▶, as a video site's scrubber: slow at first, then faster the longer the key stays down. Seconds of the
 * programme moved per second held; it counts time, not the key's repeats, so every TV moves at the same pace.
 */
export function holdSpeed(heldMs: number): number {
  return heldMs < 1_000 ? 30 : heldMs < 2_500 ? 90 : heldMs < 4_500 ? 300 : heldMs < 7_000 ? 900 : 1_800;
}

/** The seconds one repeat of a held key moves: the speed for how long it is held, over the time since the last one. */
export function holdStepSec(heldMs: number, sinceLastMs: number): number {
  return (holdSpeed(heldMs) * Math.min(HOLD_GAP_MS, Math.max(0, sinceLastMs))) / 1000;
}

/** How much of the archive the timeline shows while seeking: a few programmes either side, not a whole week. */
export const SEEK_WINDOW_MS = 3 * 3_600_000;

/**
 * The span the seeking timeline shows: it ends at live, and once the dot goes deeper than its first tenth it slides
 * back with it, so the dot never leaves the bar. Never earlier than the archive reaches.
 */
export function seekWindow(watching: number, now: number, reachMs: number, span = SEEK_WINDOW_MS): { from: number; to: number } {
  const w = reachMs > 0 ? Math.min(span, reachMs) : span;
  let from = now - w;
  if (watching < from + w * 0.1) from = watching - w * 0.1;
  if (reachMs > 0) from = Math.max(from, now - reachMs);
  return { from, to: from + w };
}

/** Where on [from, to] a value lies, 0..1. */
export const fracIn = (t: number, from: number, to: number): number => Math.max(0, Math.min(1, (t - from) / Math.max(1, to - from)));

/** The starts of the programmes inside [from, to] (not at its ends), as shares of it: the marks on the timeline. */
export function programmeMarks(list: ReadonlyArray<{ start: number }>, from: number, to: number): number[] {
  const out: number[] = [];
  for (const p of list) if (p.start > from && p.start < to) out.push(fracIn(p.start, from, to));
  return out;
}
