/**
 * Adaptive motion, the web counterpart of the Android MotionPrefs. The page's root says `data-motion="on"` or `"off"`,
 * and the style sheets need no more: "off" stops every transition and animation (tokens.css). It is off when the viewer
 * turned animations off, and, unless they asked for them always, where this device was seen dropping frames in them (the
 * app decides that, over several openings: platform/smooth.ts).
 */
export type MotionSetting = "auto" | "on" | "off";

export function applyMotion(setting: MotionSetting, throttled: boolean, root: HTMLElement = document.documentElement): boolean {
  const off = setting === "off" || (setting === "auto" && throttled);
  root.setAttribute("data-motion", off ? "off" : "on");
  root.setAttribute("data-motion-pref", setting); // what the viewer chose: "auto" may be stopped by the page
  return !off;
}

/** A frame was dropped. Above 33.4, which is every frame of a TV that draws its pages 30 times a second. */
const LONG_FRAME_MS = 36;
/** One frame like this is seen by anybody. */
const STALL_MS = 100;
/** Not a frame: the page was put away in the middle. */
const ASLEEP_MS = 1000;
/** Shorter than this there are too few frames to tell. */
const SHORTEST_MS = 80;
/** How long frames are listened to after a press. Everything that moves for it is over by then; an idle TV draws no frame for this. */
const LISTEN_MS = 700;
const PRESSES = ["keydown", "mousedown", "touchstart", "touchend"];
const ENDS = ["transitionend", "animationend"];

/** True when frames were dropped between [start] and [end]; null when these [frames] do not tell. */
export function roughRun(frames: readonly number[], start: number, end: number): boolean | null {
  if (end - start < SHORTEST_MS || frames.length === 0 || (frames[0] as number) > start) return null;
  let long = 0, seen = 0, stalled = false;
  for (let i = 1; i < frames.length; i++) {
    const from = frames[i - 1] as number, gap = (frames[i] as number) - from;
    // The frame it began in is the work of the press itself: it would be there with nothing moving.
    if (from < start || from >= end) continue;
    if (gap > ASLEEP_MS) return null;
    seen++;
    if (gap > LONG_FRAME_MS) long++;
    if (gap > STALL_MS) stalled = true;
  }
  return seen === 0 ? null : stalled || long >= 2;
}

/**
 * Looks at the frames of the page's own animations, told by their end, and tells [onRun] of each whether it dropped some.
 * What else is slow is not held against them: the work of the press itself, a list being read with nothing moving.
 */
export function watchFrames(
  onRun: (rough: boolean) => void,
  raf: (cb: (t: number) => void) => number = requestAnimationFrame,
  page: Pick<EventTarget, "addEventListener" | "removeEventListener"> = document,
  now: () => number = () => performance.now(),
): () => void {
  let frames: number[] = [], ended: Array<{ start: number; end: number }> = [];
  let judged = 0, until = 0, running = false, stopped = false;
  const stop = () => {
    stopped = true;
    PRESSES.forEach((e) => page.removeEventListener(e, onPress, true));
    ENDS.forEach((e) => page.removeEventListener(e, onEnd, true));
  };
  const judge = () => {
    for (const { start, end } of ended) {
      if (start < judged) continue; // several things that moved together are one animation
      const rough = roughRun(frames, start, end);
      if (rough === null) continue;
      judged = end;
      onRun(rough);
    }
    ended = [];
  };
  const tick = (t: number) => {
    if (stopped) return;
    frames.push(t);
    if (ended.length > 0) judge();
    if (t > until) { running = false; frames = []; return; }
    raf(tick);
  };
  function onPress() {
    until = now() + LISTEN_MS;
    if (frames.length > 240) frames = frames.slice(-120); // a key held for long
    if (!running) { running = true; raf(tick); }
  }
  function onEnd(e: Event) {
    const ms = ((e as TransitionEvent).elapsedTime || 0) * 1000;
    if (running && ms >= SHORTEST_MS) { const end = now(); ended.push({ start: end - ms, end }); }
  }
  PRESSES.forEach((e) => page.addEventListener(e, onPress, true));
  ENDS.forEach((e) => page.addEventListener(e, onEnd, true));
  return stop;
}
