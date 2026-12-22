/** Picture frozen for this long: the stream is opened again from the first engine. */
export const STALL_RESTART_MS = 15_000;
/** Playing this long without a freeze, a channel starts again from the shortest wait. */
export const STEADY_MS = 60_000;

/**
 * How long the picture may stand frozen before the stream is opened again, after [done] such restarts in a row. The
 * first comes soon; the next ones wait longer, so a weak line gets time to fill its buffer, but they never stop: with
 * one restart in all, a second freeze within a minute stayed on the spinner until the viewer left the channel.
 */
export function stallWait(done: number): number {
  return done <= 0 ? STALL_RESTART_MS : done === 1 ? 30_000 : 60_000;
}

/** A live stream that said it ended (the provider closed the line) has nothing left to wait for: opened again this soon. */
export const ENDED_RESTART_MS = 2_000;
/** A stream that ended or broke by itself is opened again after this long, after [done] such restarts in a row. */
export function brokeWait(done: number): number {
  return done <= 0 ? ENDED_RESTART_MS : stallWait(done - 1);
}
/** A film or a recording that breaks at one place is opened again this many times, then the error is shown. */
export const BROKE_TRIES = 3;

/** A live channel that was playing and then gave up is tried again after this long, this many times (about ten minutes). */
export const REVIVE_MS = 20_000;
export const REVIVES = 15;
