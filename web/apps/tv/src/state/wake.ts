/**
 * The TV woke up after a sleep: a Samsung or LG set turned off with the remote keeps the app in memory, frozen, and
 * on power-on it runs on from where it stood. A live channel then played what it had buffered at switch-off, minutes
 * or hours behind the broadcast (#1645). Two signs of a sleep, either is enough:
 *  - the page was hidden (visibilitychange) and is shown again after [minSleepMs] or more;
 *  - the clock jumped: a timer that runs every [TICK_MS] finds far more time gone than that (the TV froze the app
 *    without hiding the page first).
 * [onWake] is called once per sleep. Returns the function that stops watching.
 */
export const TICK_MS = 5_000;

export interface WakeEnv {
  now(): number;
  hidden(): boolean;
  onVisibility(fn: () => void): () => void;
  every(ms: number, fn: () => void): () => void;
}

const browserEnv = (): WakeEnv => ({
  now: () => Date.now(),
  hidden: () => typeof document !== "undefined" && document.hidden === true,
  onVisibility: (fn) => {
    if (typeof document === "undefined") return () => undefined;
    document.addEventListener("visibilitychange", fn);
    return () => document.removeEventListener("visibilitychange", fn);
  },
  every: (ms, fn) => { const id = setInterval(fn, ms); return () => clearInterval(id); },
});

export function watchWake(onWake: () => void, minSleepMs: number, env: WakeEnv = browserEnv()): () => void {
  let hiddenAt = env.hidden() ? env.now() : 0;
  let lastTick = env.now();
  let wokeAt = 0;
  const wake = (at: number) => {
    if (at - wokeAt < minSleepMs) return; // one sleep, one wake: the two signs of the same sleep call once
    wokeAt = at;
    onWake();
  };
  const stopVisibility = env.onVisibility(() => {
    const at = env.now();
    if (env.hidden()) { hiddenAt = at; return; }
    if (hiddenAt > 0 && at - hiddenAt >= minSleepMs) wake(at);
    hiddenAt = 0;
    lastTick = at;
  });
  const stopTick = env.every(TICK_MS, () => {
    const at = env.now();
    if (!env.hidden() && at - lastTick >= TICK_MS + minSleepMs) wake(at);
    lastTick = at;
  });
  return () => { stopVisibility(); stopTick(); };
}

/**
 * The page went behind another screen and stayed there for [afterMs]: [onAway]; shown again after that: [onBack], once
 * each. A look at the TV's own menu shorter than that changes nothing. With 0 it is called at once, on the event itself:
 * a TV may freeze the page before any timer runs.
 */
export function watchAway(onAway: () => void, onBack: () => void, afterMs: number, env: Pick<WakeEnv, "hidden" | "onVisibility"> = browserEnv()): () => void {
  let timer: ReturnType<typeof setTimeout> | undefined;
  let gone = false;
  const look = () => {
    clearTimeout(timer);
    if (env.hidden()) { if (gone) return;
      const leave = () => { gone = true; onAway(); };
      if (afterMs > 0) timer = setTimeout(leave, afterMs); else leave();
      return;
    }
    if (gone) { gone = false; onBack(); }
  };
  const stop = env.onVisibility(look);
  look();
  return () => { stop(); clearTimeout(timer); if (gone) { gone = false; onBack(); } };
}
