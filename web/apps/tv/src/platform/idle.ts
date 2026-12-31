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
