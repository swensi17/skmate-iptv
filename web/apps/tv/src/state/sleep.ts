/**
 * The sleep timer of films and series. Every episode opens a player of its own, and a timer kept in it went with the
 * episode: "30 minutes" set in the first one never came. Kept here until it fires, is taken off, or the film is left.
 * "end": the film or the episode on screen plays out, and nothing starts after it.
 */
export type VodSleep = { at: number } | "end" | null;

let sleep: VodSleep = null;
export const vodSleep = (): VodSleep => sleep;
export const setVodSleep = (v: VodSleep): void => { sleep = v; };

/** What the choice in the dialog means: minutes from [now], the end, or off. */
export const sleepFor = (m: number | "end" | null, now: number): VodSleep => (m === null ? null : m === "end" ? "end" : { at: now + m * 60_000 });

/** What is left of it, for the dialog; "end" counts to the end of what plays ([leftMs] when known). */
export const sleepLeft = (s: VodSleep, now: number, leftMs: number): number | null =>
  s === null ? null : s === "end" ? (Number.isFinite(leftMs) ? Math.max(0, leftMs) : null) : s.at - now;
