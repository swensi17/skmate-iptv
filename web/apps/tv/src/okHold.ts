/*
 * A short or a long OK. Some remotes (and WebViews) do not hold the key down: while OK is held they send release and
 * press again and again, so a release counts only when no press follows it at once; otherwise a long OK turned into a
 * short one and the menu could hardly be opened.
 */
export const OK_HOLD_MS = 500;
export const OK_RELEASE_MS = 120;

export function createOkHold(longMs = OK_HOLD_MS, releaseMs = OK_RELEASE_MS) {
  let long: ReturnType<typeof setTimeout> | null = null;
  let release: ReturnType<typeof setTimeout> | null = null;
  let active = false;
  let held = false;
  const stop = () => {
    if (long !== null) clearTimeout(long);
    if (release !== null) clearTimeout(release);
    long = release = null;
    active = false;
  };
  return {
    /** OK went down (or repeats). [onLong] runs once, if it stays down long enough. */
    down(onLong: () => void, repeat = false) {
      if (release !== null) { clearTimeout(release); release = null; return; } // it never really went up
      if (active && (repeat || !held)) return;
      stop();
      active = true;
      held = false;
      long = setTimeout(() => { long = null; held = true; onLong(); }, longMs);
    },
    /** OK went up. False when no press of ours is being followed. [onShort] runs if it was not a long one. */
    up(onShort: () => void): boolean {
      if (!active) return false;
      if (release !== null) clearTimeout(release);
      release = setTimeout(() => { release = null; const was = held; stop(); if (!was) onShort(); }, releaseMs);
      return true;
    },
    cancel: stop,
  };
}
