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
/** The first two come sooner, without the error screen: a line that blinked is back in a few seconds. */
export const QUICK_REVIVES = 2;
/** [limited]: the server refused a channel that had played, as one that counts viewings does. Asked rarely, it lets go. */
export const reviveWait = (back: number, limited = false): number =>
  limited ? (back === 0 ? 8_000 : LIMITED_MS) : back === 0 ? 3_000 : back < QUICK_REVIVES ? 8_000 : REVIVE_MS;
const LIMITED_MS = 30_000;

/** How often the picture's clock is looked at. */
export const WATCH_MS = 2_500;
/** The clock stands this many looks in a row (10 s) with no word from the player: frozen. */
const STILL_LOOKS = 4;
/** The clock has to have been seen moving first: some TVs count no time for a live stream at all. */
const MOVED_LOOKS = 3;
/**
 * The picture's own clock, for players that do not say what happens to it: a TV that freezes with no "waiting" left the
 * picture standing for good, and one that goes on with no "playing" was opened again under a picture that plays.
 */
export class PictureWatch {
  private last = -1;
  private moved = 0;
  private still = 0;
  private waited = false;
  /** It was this watch that called the picture frozen, not the player: any movement then says it was wrong. */
  private mine = false;

  /** [at]: the clock now; [waiting]: the player said it waits, and has not said it plays again. */
  look(at: number, waiting: boolean, paused: boolean): "frozen" | "moving" | null {
    const moves = at !== this.last;
    this.last = at;
    // Since the last look the clock went on up to the freeze: that says nothing of now.
    const began = waiting && !this.waited;
    this.waited = waiting;
    if (!waiting) this.mine = false;
    else if (this.mine && moves && !paused) { this.mine = false; this.still = 0; return "moving"; }
    if (began) { this.moved = 0; this.still = 0; return null; }
    if (paused) { this.still = 0; if (waiting) this.moved = 0; return null; }
    if (moves) {
      this.still = 0;
      this.moved++;
      if (!waiting) return null;
      if (this.moved < MOVED_LOOKS) return null;
      return "moving";
    }
    if (waiting) { this.moved = 0; return null; }
    if (this.moved < MOVED_LOOKS || ++this.still < STILL_LOOKS) return null;
    this.still = 0;
    this.moved = 0;
    this.mine = this.waited = true;
    return "frozen";
  }
}

/** So long after a pause a jump back is the TV's doing: it let the stream go meanwhile and opened it from its start. */
const RETURN_MS = 15_000;
const JUMP_BACK_S = 30;
/** Where a recording was paused: played on, it must not begin again (#5886). */
export class PausePlace {
  private at = 0;
  private until = 0;
  pause(at: number): void { this.at = at; this.until = 0; }
  play(now: number): void { this.until = this.at > 0 ? now + RETURN_MS : 0; }
  /** The viewer winds it, or another one opens: the place is of no use. */
  forget(): void { this.at = this.until = 0; }
  /** The place to go back to, when the clock [at] tells that the recording has begun again; else null. */
  look(at: number, now: number): number | null {
    if (!this.until) return null;
    if (now > this.until) { this.forget(); return null; }
    if (at > this.at - JUMP_BACK_S) return null;
    const back = this.at;
    this.forget();
    return back;
  }
}
