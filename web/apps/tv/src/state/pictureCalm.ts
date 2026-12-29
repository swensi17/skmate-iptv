/*
 * The guide lets the picture go first: while a channel opens or has run dry, the next piece of the guide is not asked
 * for, so the line and the TV's processor belong to the stream. Told by the video elements' own events, which Samsung's
 * player gives through its stand-in element as well.
 */

/** A channel that never opens does not hold the guide back for longer than this. */
const LONGEST_MS = 20_000;
let since = 0;
let waiting: Array<() => void> = [];
let watching = false;

function free(): void {
  since = 0;
  const list = waiting;
  waiting = [];
  list.forEach((f) => f());
}

function watch(): void {
  if (watching || typeof document === "undefined" || typeof document.addEventListener !== "function") return;
  watching = true;
  const busy = () => { since = Date.now(); };
  for (const n of ["loadstart", "waiting"]) document.addEventListener(n, busy, true);
  for (const n of ["playing", "pause", "error", "ended", "emptied", "abort"]) document.addEventListener(n, free, true);
}

/** Resolves at once, or as soon as the picture goes on. */
export function pictureCalm(now = Date.now()): Promise<void> | void {
  watch();
  if (since === 0 || now < since || now - since >= LONGEST_MS) return undefined;
  return new Promise<void>((ok) => {
    const timer = setTimeout(ok, LONGEST_MS - (now - since));
    waiting.push(() => { clearTimeout(timer); ok(); });
  });
}
watch();
