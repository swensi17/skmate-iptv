import type { Look } from "./guideLook";

/*
 * Where the bubble of the looks' switch stands. Choosing a look may open another screen with a switch of its own: the
 * bubble there starts from where it was last seen, not from nowhere.
 */
let seen: Look | null = null;

/** The cell under the bubble: the one the remote is on, otherwise the look in use. */
export const bubbleAt = (looks: readonly Look[], now: Look, focused: Look | null): number =>
  Math.max(0, looks.indexOf(focused && looks.indexOf(focused) >= 0 ? focused : now));

/** The look a switch just opened draws the bubble on first. */
export const bubbleFrom = (looks: readonly Look[], now: Look): Look => (seen && looks.indexOf(seen) >= 0 ? seen : now);

export const bubbleSeen = (look: Look | null): void => { seen = look; };

/** Moved by its own width and by nothing else, so a move lays nothing out. Right to left the cells go the other way. */
export const bubbleShift = (at: number, rtl: boolean): string => `translateX(${(rtl && at ? -at : at) * 100}%)`;
