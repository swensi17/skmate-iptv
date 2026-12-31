/**
 * Whether the animations go smoothly here (Android MotionWatch, the same rule). One opening of the app gives one answer
 * at the most, three slow ones hours apart turn them off, and what was decided is seen at the next opening: nothing
 * changes before the viewer's eyes. The first playlist being read says nothing of the TV, and it cost strong ones their
 * animations for good. Kept on this device beside the settings; the viewer's own choice in Settings is above it.
 */
export const ROUGH_KEY = "skmate.motionRough";

const HOUR = 3_600_000, DAY = 24 * HOUR;
/** What makes any TV drop frames for a while, and how long after it there is still something to do. */
const TAIL_MS = { download: 60_000, channel: 5_000, video: 0 };
export type Work = keyof typeof TAIL_MS;
/** Just come on screen; just installed or updated. */
const SETTLE_MS = 10_000, NEW_MS = DAY;
/** So many animations are one look at the TV (some 30 frames), slow with half of them rough; so many looks are an answer. */
const RUNS = 4, SLOW_RUNS = 2, LOOKS = 3, SLOW_LOOKS = 2;
/** Slow answers that turn them off. Two answers of one evening are one: the same guide being read, the same busy network. */
const ENOUGH = 3, APART_MS = 3 * HOUR;
/** They are tried again after three days, then six, twelve, and twenty four from then on. */
const TRY_AGAIN_MS = 3 * DAY, LONGEST = 3;

/** [slow] answers, the last at [at]; off since [off] (0: on); tried [tries] times since; the version here and since when. */
export interface Seen { slow: number; at: number; off: number; tries: number; v: string; since: number }
const NOTHING: Seen = { slow: 0, at: 0, off: 0, tries: 0, v: "", since: 0 };

/** What is remembered once this opening's answer is in. A smooth one takes a slow one back. */
export function after(m: Seen, slow: boolean, now: number): Seen {
  if (m.off > 0 || Math.abs(now - m.at) < APART_MS) return m;
  if (slow) return { ...m, slow: Math.min(ENOUGH, m.slow + 1), at: now, off: m.slow + 1 >= ENOUGH ? now : 0 };
  return m.slow <= 1 ? { ...m, slow: 0, at: now, tries: 0 } : { ...m, slow: m.slow - 1, at: now };
}
/** An opening: maybe the day to try again. One slow answer ends the trial, two smooth ones and the TV is trusted again. */
export function opened(m: Seen, now: number, version: string): Seen {
  const known = m.v === version ? m : { ...m, v: version, since: now };
  const due = known.off > 0 && now - known.off >= TRY_AGAIN_MS * Math.pow(2, Math.min(known.tries, LONGEST));
  return due ? { ...known, slow: ENOUGH - 1, off: 0, tries: known.tries + 1 } : known;
}

const held: Record<Work, number> = { download: 0, channel: 0, video: 0 };
const until: Record<Work, number> = { download: 0, channel: 0, video: 0 };
const WORKS = Object.keys(TAIL_MS) as Work[];
const clock = (): number => performance.now();
/** [work] goes on until the returned function is called: nothing seen meanwhile, or right after, counts. */
export function busy(work: Work): () => void {
  let on = true;
  held[work]++;
  return () => { if (on) { on = false; held[work]--; until[work] = clock() + TAIL_MS[work]; } };
}
export function during<T>(work: Work, done: Promise<T>): Promise<T> {
  const free = busy(work);
  done.then(free, free);
  return done;
}
/** A stream ran dry or came back: a moment's work, nobody may say when it is over. */
const hiccup = (): void => { until.channel = Math.max(until.channel, clock() + TAIL_MS.channel); };

let seen: Seen = NOTHING, offNow = false;
let runs: boolean[] = [], looks: boolean[] = [], answered = false, shownAt = 0;

function read(): Seen {
  try {
    const x = JSON.parse(localStorage.getItem(ROUGH_KEY) ?? "null") as Partial<Seen> | null;
    if (!x || typeof x !== "object") return NOTHING;
    const n = (v: unknown) => (typeof v === "number" && isFinite(v) && v >= 0 ? v : 0);
    return { slow: n(x.slow), at: n(x.at), off: n(x.off), tries: n(x.tries), v: typeof x.v === "string" ? x.v : "", since: n(x.since) };
  } catch { return NOTHING; } // what the first version of this kept is not read: a browser's name, no JSON
}
function keep(next: Seen): void {
  if (next === seen) return;
  seen = next;
  try { localStorage.setItem(ROUGH_KEY, JSON.stringify(next)); } catch { /* found out again next time */ }
}
const versionHere = (): string => (typeof __APP_VERSION__ === "undefined" ? "" : __APP_VERSION__);

/** The app comes on screen, at its start or back from behind another one. */
export function openMotion(now: number = Date.now(), version: string = versionHere()): void {
  runs = []; looks = []; answered = false; shownAt = clock();
  seen = read();
  keep(opened(seen, now, version));
  offNow = seen.off > 0;
}
/** They dropped frames here on several days: off, from the first frame of this opening. */
export const motionRough = (): boolean => offNow;
/** The viewer asked to follow the device again: it is looked at anew. */
export function forgetRough(): void {
  keep({ ...NOTHING, v: seen.v, since: seen.since });
  offNow = false;
  runs = []; looks = []; answered = false;
}
/** One animation ended, [rough] or not (ui motion.ts watchFrames). */
export function motionRun(rough: boolean, now: number = Date.now()): void {
  const t = clock(), age = now - seen.since;
  const fair = t - shownAt >= SETTLE_MS && !(age >= 0 && age < NEW_MS) && WORKS.every((w) => held[w] === 0 && t >= until[w]);
  if (seen.off > 0 || answered) return;
  if (!fair) { runs = []; return; }
  runs.push(rough);
  if (runs.length < RUNS) return;
  looks.push(runs.filter(Boolean).length >= SLOW_RUNS);
  runs = [];
  if (looks.length < LOOKS) return;
  const slow = looks.filter(Boolean).length;
  looks = [];
  if (slow > 0 && slow < SLOW_LOOKS) return; // neither: looked at again
  answered = true;
  keep(after(seen, slow > 0, now));
}
/** The pictures of the page that ran dry, whichever player shows them; [onOpen] when the app is back on screen. */
export function watchOpenings(onOpen: () => void): () => void {
  const DRY = ["waiting", "stalled", "playing"];
  const back = () => { if (!document.hidden) { openMotion(); onOpen(); } };
  DRY.forEach((e) => document.addEventListener(e, hiccup, true));
  document.addEventListener("visibilitychange", back);
  return () => { DRY.forEach((e) => document.removeEventListener(e, hiccup, true)); document.removeEventListener("visibilitychange", back); };
}
