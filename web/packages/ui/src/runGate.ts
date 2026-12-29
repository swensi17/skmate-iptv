import { useEffect, useState } from "preact/hooks";

/**
 * A held ▲ ▼: the rows that come into view have their words (the number, the name, the programme) at once, their logo and
 * marks once the list stands still. The programme waited too up to 2.9.27: people read the list as they go and saw grey
 * rows for the whole hold and a third of a second after it, while the programme takes next to no time to draw.
 *
 * Standing still means the key is up, not that steps are far apart: a slow step (a quarter of a second) once counted as
 * a stop, the rows filled in under the held key, and that made the next steps slow as well.
 */
/** No key at all for this long: the key-up was lost (another window took it). */
export const RUN_LOST_MS = 900;
/** After the key is let go the rows fill in this soon: longer than a remote that sends down-up pairs takes between them. */
export const RUN_RELEASE_MS = 180;
/** Filled in by this many at a time, a few milliseconds apart, so a next press is not behind a whole screen of rows. */
const FILL_AT_ONCE = 3;
const FILL_GAP_MS = 16;

interface Timer { set: (cb: () => void, ms: number) => unknown; clear: (h: unknown) => void }

export interface RunGate {
  /** ▲ or ▼ went down: what waits for the list to stand still waits from here on, the rows are still drawn whole. */
  press(): void;
  /** A step of a held key. */
  step(): void;
  /** The key was let go. */
  release(): void;
  isRunning(): boolean;
  /** [cb] once no ▲ ▼ is held (at once when none is); returns the cancel function. */
  wait(cb: () => void): () => void;
}

export function createRunGate(timer: Timer = { set: (cb, ms) => setTimeout(cb, ms), clear: (h) => clearTimeout(h as number) }): RunGate {
  let running = false;
  let down = false;
  let handle: unknown = null;
  const waiting: Array<() => void> = [];
  const arm = (f: () => void, ms: number) => { if (handle !== null) timer.clear(handle); handle = timer.set(() => { handle = null; f(); }, ms); };
  const fill = () => {
    running = false;
    down = false;
    waiting.splice(0, FILL_AT_ONCE).forEach((f) => f());
    if (waiting.length > 0) arm(fill, FILL_GAP_MS);
  };
  return {
    press() { down = true; arm(fill, RUN_LOST_MS); },
    step() { running = true; down = true; arm(fill, RUN_LOST_MS); },
    release() { if (running || down) arm(fill, RUN_RELEASE_MS); },
    isRunning: () => running,
    wait(cb) {
      waiting.push(cb);
      if (!running && !down && handle === null) arm(fill, 0);
      return () => { const i = waiting.indexOf(cb); if (i >= 0) waiting.splice(i, 1); };
    },
  };
}

export const runGate: RunGate = createRunGate();

/** false for a row that came into view under a held key, until the list stands still; then (and otherwise) true. */
export function useSettled(): boolean {
  const [settled, setSettled] = useState(() => !runGate.isRunning());
  useEffect(() => (settled ? undefined : runGate.wait(() => setSettled(true))), [settled]);
  return settled;
}
