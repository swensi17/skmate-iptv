/*
 * A site's player says "error" or "the end" in the middle of a film too: YouTube cuts some viewers off about a minute in.
 * That is no end: the next film must not begin on its own (#6596).
 */
/** The clocks of a site and of its player differ by seconds: this near its length a film is over. */
const NEAR_S = 15;

/** [at] of [length] seconds is the end of the film. A length nobody told is believed. */
export const atEnd = (at: number, length: number): boolean => !(length > 0) || at >= length - Math.max(3, Math.min(NEAR_S, length * .05));

export type AfterStop = "ended" | "again" | "next" | "failed";
/**
 * What to do when the player stopped by itself. [begun]: its picture has been seen; [said]: it called it the end;
 * [again]: this film was opened anew once already; [more]: another player has the same film.
 */
export function afterStop(x: { begun: boolean; said: boolean; at: number; length: number; again: boolean; more: boolean }): AfterStop {
  if (x.begun && (x.said || x.length > 0) && atEnd(x.at, x.length)) return "ended";
  if (x.begun && !x.again) return "again";
  return x.more ? "next" : "failed";
}
