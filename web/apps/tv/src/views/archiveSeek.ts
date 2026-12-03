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
