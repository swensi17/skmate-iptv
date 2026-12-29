/**
 * The speed of a film or a series. It holds from episode to episode of one series and goes with it: the next film
 * plays at 1. Every episode opens a player of its own, so it is kept here, as the sleep timer is.
 */
export const SPEEDS: readonly number[] = [0.5, 0.75, 1, 1.25, 1.5, 1.75, 2];

let kept: { of: string; rate: number } | null = null;
export const vodSpeed = (of: string): number => (kept && kept.of === of ? kept.rate : 1);
export const setVodSpeed = (of: string, rate: number): void => { kept = rate === 1 ? null : { of, rate }; };

/** Players that were told a speed in this run and went on at their own: it is not offered on them again. */
const refused = new Set<string>();
export const speedRefused = (engine: string): boolean => refused.has(engine);
export const refuseSpeed = (engine: string): void => { refused.add(engine); };

/** Samsung's own player draws beside the page and takes no speed from it; the others are the page's <video>, and the app's player on a computer does. */
const ownSpeed = (): boolean => typeof window !== "undefined" && !!(window as unknown as { webapis?: { avplay?: { setSpeed?: unknown } } }).webapis?.avplay?.setSpeed;
export const speedOffered = (engine: string | null, durationMs: number): boolean =>
  engine !== null && (engine !== "avplay" || ownSpeed()) && durationMs > 0 && !speedRefused(engine);

/** How long the picture runs before it is judged. */
export const SPEED_LOOK_MS = 4_000;

/**
 * Whether the picture runs at [rate]: a TV's decoder may take the number and play on at 1. [mediaMs] of the film went by
 * in [wallMs]. Nearer to 1 than to what was asked is a refusal.
 */
export const speedHolds = (rate: number, mediaMs: number, wallMs: number): boolean =>
  rate === 1 || wallMs <= 0 || Math.abs(mediaMs / wallMs - rate) <= Math.abs(mediaMs / wallMs - 1);
