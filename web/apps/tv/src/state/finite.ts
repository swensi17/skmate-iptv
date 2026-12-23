/*
 * A film opened as a channel: playlists of a "media library" (a TorrServer, a home server) write films with no mark of
 * their own, so they play as live channels. One with an end is wound by the arrows like any film; a live stream must
 * never pass for one: many TVs give a live channel a finite, growing length, some the length of its window.
 */

/** An address that names a file with a beginning and an end. */
const FILE = /\.(mp4|m4v|mkv|avi|mov|webm|wmv|mpg|mpeg)(\?|#|$)/i;
/** Shorter than this it is a window of a live stream as likely as a clip. */
const MIN_S = 60;
/** How long the TV's own length must stand still while the picture moves: longer than any piece of a live stream. */
export const STANDS_MS = 12_000;
/** The same with most of a film still ahead: a live stream opens near its end. */
export const STANDS_SOON_MS = 3_000;
const AHEAD_S = 600;

export interface FiniteLook {
  /** What the element says, in seconds. */
  duration: number;
  at: number;
  engine: string | null;
  url: string;
  /** The guide says what is on now: a real channel, whatever its length. */
  guided: boolean;
}

export class FiniteWatch {
  private live = false;
  private seen = 0;
  private since = 0;
  private from = 0;
  private known = false;

  /** The length of a stream with an end, in seconds, or null: live, or not known yet. */
  look(x: FiniteLook, now: number): number | null {
    const d = x.duration;
    if (this.live) return null;
    // Samsung's own player knows the length only after a moment, and says "endless" until then.
    if (!Number.isFinite(d)) { if (d === Infinity && x.engine !== "avplay") this.live = true; return null; }
    if (!(d >= MIN_S)) return null;
    // hls.js read the playlist itself: only one that says it is over has a length.
    if (x.engine === "hlsjs" || FILE.test(x.url)) return d;
    if (x.guided) return null;
    if (this.seen === 0) { this.seen = d; this.since = now; this.from = x.at; return null; }
    if (Math.abs(d - this.seen) > 0.5 || x.at > d + 1) { this.live = true; return null; }
    const stood = x.at > this.from ? now - this.since : 0;
    if (stood >= (d - x.at > AHEAD_S ? STANDS_SOON_MS : STANDS_MS)) this.known = true;
    return this.known ? d : null; // known, it stays so when it is wound back
  }
}
