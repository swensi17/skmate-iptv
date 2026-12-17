import { useEffect, useState } from "preact/hooks";

/**
 * A held ▲ ▼: the rows that come into view are drawn as a skeleton (the number, the name, a grey plate for the logo)
 * and fill in once the list stands still. Building a whole row (logo, programme, bar, tags) at every step of a held key
 * is most of a step's time on a TV of 2019, for rows nobody looks at.
 */
export const RUN_QUIET_MS = 220;
/** After the key is let go the rows fill in this soon. */
export const RUN_RELEASE_MS = 60;
/** Filled in by this many at a time, a few milliseconds apart, so a next press is not behind a whole screen of rows. */
const FILL_AT_ONCE = 3;
const FILL_GAP_MS = 16;

interface Timer { set: (cb: () => void, ms: number) => unknown; clear: (h: unknown) => void }

export interface RunGate {
  /** A step of a held key. */
  step(): void;
  /** The key was let go. */
  release(): void;
  isRunning(): boolean;
  /** [cb] once the list stands still; returns the cancel function. */
  wait(cb: () => void): () => void;
}

export function createRunGate(timer: Timer = { set: (cb, ms) => setTimeout(cb, ms), clear: (h) => clearTimeout(h as number) }): RunGate {
  let running = false;
  let handle: unknown = null;
  const waiting: Array<() => void> = [];
  const arm = (f: () => void, ms: number) => { if (handle !== null) timer.clear(handle); handle = timer.set(() => { handle = null; f(); }, ms); };
  const fill = () => {
    running = false;
    waiting.splice(0, FILL_AT_ONCE).forEach((f) => f());
    if (waiting.length > 0) arm(fill, FILL_GAP_MS);
  };
  return {
    step() { running = true; arm(fill, RUN_QUIET_MS); },
    release() { if (running) arm(fill, RUN_RELEASE_MS); },
    isRunning: () => running,
    wait(cb) {
      waiting.push(cb);
      if (!running && handle === null) arm(fill, 0);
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
