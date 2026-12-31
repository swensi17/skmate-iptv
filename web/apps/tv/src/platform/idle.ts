/** The first screen has settled a little by then on an engine that cannot say when it is idle. */
const SETTLE_MS = 800;
/** A busy start (a long guide) is not waited out: the first channel may be opened any moment. */
const MOST_MS = 2_500;

/** The channels are on their way still: a first screen without them (the wizard, the settings) is waited for no longer. */
const LIST_MS = 3_000;

const started = (): boolean => !!document.getElementById("app")?.firstChild;
const listed = (): boolean => !!document.querySelector('[data-focus^="ch-"]');

/** [run] once the app has drawn its first screen, the channels in it, and has a free moment: the big libraries never compete with them. */
export function afterFirstScreen(run: () => void, drawn = started, full = listed): void {
  let since = 0;
  const look = (): void => {
    if (!since && drawn()) since = Date.now();
    if (!since || (!full() && Date.now() - since < LIST_MS)) { setTimeout(look, 100); return; }
    if (typeof requestIdleCallback === "function") requestIdleCallback(run, { timeout: MOST_MS }); else setTimeout(run, SETTLE_MS);
  };
  look();
}

/** No key and no touch for this long: the viewer reads or has put the remote down. */
export const QUIET_MS = 2_500;
const INPUT = ["keydown", "pointerdown", "touchstart", "wheel", "mousemove"];

/** [run] in a free moment once the remote has been silent for [QUIET_MS]; each press starts the wait anew. Returns what calls it off. */
export function whenQuiet(run: () => void, on: Pick<Window, "addEventListener" | "removeEventListener"> = window): () => void {
  let last = Date.now(), over = false;
  let timer: ReturnType<typeof setTimeout> | undefined;
  const heard = (): void => { last = Date.now(); };
  const stop = (): void => { over = true; clearTimeout(timer); INPUT.forEach((k) => on.removeEventListener(k, heard, true)); };
  const look = (): void => {
    if (over) return;
    const left = QUIET_MS - (Date.now() - last);
    if (left > 0) timer = setTimeout(look, left);
    else if (typeof requestIdleCallback === "function") requestIdleCallback(() => { if (Date.now() - last < QUIET_MS) look(); else go(); });
    else go();
  };
  const go = (): void => { if (over) return; stop(); run(); };
  INPUT.forEach((k) => on.addEventListener(k, heard, { capture: true, passive: true }));
  look();
  return stop;
}
