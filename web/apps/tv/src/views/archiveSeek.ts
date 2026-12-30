/**
 * The timeline's ◀ ▶ (Android PlayerHud.kt, ArchiveSeekStepTest): a single press moves the viewer's step (Settings ›
 * Шаг перемотки эфира); held, or pressed fast (≤ 450 ms apart), the step grows, never below it. Offsets are seconds
 * back from live.
 */
export const MIN_OFFSET_SEC = 60;
export const QUICK_PRESS_MS = 450;

/** Settings › Шаг перемотки эфира: the steps offered (Android SeekSteps.LIVE_REWIND_CHOICES) and the one by default. */
export const LIVE_REWIND_CHOICES = [10, 15, 30, 60, 120] as const;
export const DEFAULT_LIVE_REWIND_SEC = 30;

/** The viewer's step, one of the choices (anything else, as from an old backup, is the default). */
export function liveRewindStepOf(s: { liveRewindStep?: number }): number {
  const v = s.liveRewindStep;
  return typeof v === "number" && (LIVE_REWIND_CHOICES as readonly number[]).includes(v) ? v : DEFAULT_LIVE_REWIND_SEC;
}

/** A press's step: the viewer's [base] at first, growing as the presses come quickly, never below [base]. */
export function archiveStepSec(level: number, base = 10): number {
  return Math.max(base, level >= 35 ? 600 : level >= 20 ? 300 : level >= 10 ? 120 : level >= 5 ? 60 : level >= 2 ? 30 : 10);
}

/**
 * Where a press goes from [from]: back, no deeper than the archive keeps ([reach]) and at least a minute from live;
 * forward, live itself (0) once less than a minute would be left. A held key ([held]) stops at that last minute: going
 * live is a press of its own, not where a wind that ran on a moment too long ends up.
 */
export function archiveSeekTarget(from: number, step: number, back: boolean, reach: number, held = false): number {
  if (back) return from >= reach ? from : Math.min(reach, Math.max(MIN_OFFSET_SEC, from + step));
  const to = from - step;
  if (to >= MIN_OFFSET_SEC) return to;
  return held ? Math.min(from, MIN_OFFSET_SEC) : 0;
}

/**
 * Seconds behind live at the moment [now]: a recording's by its own place ([from] + [position], less the live picture's
 * own lag), the live picture's as measured. [now] must be the real time: the controls' clock stands still while they are
 * hidden, and a rewind pressed after ten minutes without them counted from ten minutes ago.
 */
export function behindAt(now: number, place: { from: number; position: number; lag: number } | null, measured: number): number {
  return place ? Math.max(0, (now - place.lag - (place.from + place.position)) / 1000) : measured;
}

/**
 * With nothing on the picture ◀ ▶ wind it: a film with an end, what is watched behind the air already (an archive, or the
 * air opened behind its edge), and with "Left and right rewind live TV" on the air too. A live picture that only fell
 * behind by the clock, as after a slow opening or a stall, is still the air: it went by its seconds, and past twelve of
 * them the arrows wound with the setting off (#6576).
 */
export function arrowsWind(x: { film: boolean; on: boolean; behind: boolean; canScrub: boolean; guided: boolean }): boolean {
  return x.film || ((x.on || x.behind) && x.canScrub && x.guided);
}

/**
 * The moment a recording really starts at when asked for [target]: an Xtream panel's address carries the minute only
 * (`start=2021-01-01:00-00`), so what is on screen is the start of that minute, up to 59 s before the moment asked for.
 */
export const openedAt = (url: string, target: number): number => (/\d{4}-\d\d-\d\d:\d\d-\d\d(?!-?\d)/.test(url) ? Math.floor(target / 60_000) * 60_000 : target);

/**
 * Where the next piece of the archive starts once one has run out at [at]. A piece is asked for as long as its programme
 * ([stop]) and ends a moment short of it: counted from there, the next one was the programme's last minute over again
 * (an address goes by whole minutes), so what followed began with the end of what had just been seen.
 */
export const pieceAfter = (at: number, stop: number): number => (at < stop && stop - at <= PIECE_SHORT_MS ? stop : at);
const PIECE_SHORT_MS = 20_000;

/** Kept off the very end of the archive: the piece is opened a moment after the key, and by then its start had fallen out. */
export const REACH_MARGIN_S = 120;

/** The clock to draw by: its last tick, or the real time once that is older than a tick (it stops under hidden controls). */
export const freshTick = (ticked: number, now: number): number => (Math.abs(now - ticked) < 1_500 ? ticked : now);

/** Between two channels of a held CH+: counted from the channel drawn, so no step waits in line behind a slow one. */
export const HELD_ZAP_MS = 120;
/** A press always steps; a held key's repeat ([rep] > 0) once the last channel has been on screen for a moment. */
export const heldZapDue = (rep: number, sinceLastMs: number): boolean => rep === 0 || sinceLastMs >= HELD_ZAP_MS;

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
export function holdStepSec(heldMs: number, sinceLastMs: number, base = 0): number {
  return (Math.max(base, holdSpeed(heldMs)) * Math.min(HOLD_GAP_MS, Math.max(0, sinceLastMs))) / 1000;
}

/** Share of what is left to live that one press forward, or one second of a held key, may cover. */
const APPROACH = 0.5;
/**
 * Forward, a step slows down as live comes near: at half an hour a second today's last programmes flew by and the
 * archive ended on live (#4405). [spanS] is the time the step stands for: a held key's repeat, or 1 for a press.
 */
export function approachStep(step: number, from: number, base: number, spanS = 1): number {
  return Math.min(step, Math.max(base * spanS, from * APPROACH * spanS));
}

/** How much of the archive the timeline shows while seeking: a few programmes either side, not a whole week. */
export const SEEK_WINDOW_MS = 3 * 3_600_000;

/** How far the timeline turns over when the dot reaches its first tenth: most of a page, a tenth kept on each side. */
export const SEEK_PAGE = 0.8;

/**
 * The span the seeking timeline shows: it ends at live, and once the dot goes deeper than its first tenth the bar turns
 * over a whole page (as a book, not under the dot), so the dot sits near the right end again and moves along a scale
 * that stands still (asked for in the chat: the bar running under the dot was hard to follow). Pages are counted
 * from live, so going forward turns them back the same way. Never earlier than the archive reaches.
 */
export function seekWindow(watching: number, now: number, reachMs: number, span = SEEK_WINDOW_MS): { from: number; to: number } {
  const w = reachMs > 0 ? Math.min(span, reachMs) : span;
  const page = w * SEEK_PAGE;
  const over = now - w + w * 0.1 - watching;
  const turns = over > 0 ? Math.ceil(over / page) : 0;
  let from = now - w - turns * page;
  if (reachMs > 0) from = Math.max(from, now - reachMs);
  return { from, to: from + w };
}

/**
 * Whether the rewind that began at [from] has left the programme it began in: only then does the bar show the
 * programmes beside it. Until then, and once the presses are over, it is the one programme, as in the info (#5544).
 */
export function leftProgramme(list: ReadonlyArray<{ start: number; stop: number }>, from: number, watching: number): boolean {
  const home = list.find((x) => from >= x.start && from < x.stop);
  return !home || watching < home.start || watching >= home.stop;
}

/** Where on [from, to] a value lies, 0..1. */
export const fracIn = (t: number, from: number, to: number): number => Math.max(0, Math.min(1, (t - from) / Math.max(1, to - from)));

/** The starts of the programmes inside [from, to] (not at its ends), as shares of it: the marks on the timeline. */
export function programmeMarks(list: ReadonlyArray<{ start: number }>, from: number, to: number): number[] {
  const out: number[] = [];
  for (const p of list) if (p.start > from && p.start < to) out.push(fracIn(p.start, from, to));
  return out;
}
