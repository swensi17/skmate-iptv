/** Winding through the archive: presses add up to a moment, which is opened once they rest. */
export const SEEK_REST_MS = 1300;
/** Nearer to now than this is live itself. */
export const LIVE_EDGE_MS = 30000;
const DAY = 86400000;

/** Seconds a press moves: [base] at first, more and more the longer the key is held. */
export const heldStep = (base: number, repeats: number): number => base * (repeats < 6 ? 1 : repeats < 16 ? 4 : repeats < 40 ? 12 : 40);

export const clampMoment = (t: number, now: number, days: number): number => Math.max(now - days * DAY + 120000, Math.min(now, t));

/** Digits while a recording plays, as DRM-play has them: seconds to move by. */
export const DIGIT_SEEK: Record<string, number> = { "1": -15, "3": 15, "4": -180, "6": 180, "7": -600, "9": 600 };
