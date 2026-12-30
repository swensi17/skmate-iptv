/** The first screen has settled a little by then on an engine that cannot say when it is idle. */
const SETTLE_MS = 800;
/** A busy start (a long guide) is not waited out: the first channel may be opened any moment. */
const MOST_MS = 2_500;

/** [run] once the app has drawn its first screen and has a free moment: the big libraries never compete with that screen. */
export function afterFirstScreen(run: () => void, drawn: () => boolean = () => !!document.getElementById("app")?.firstChild): void {
  const look = (): void => {
    if (!drawn()) { setTimeout(look, 100); return; }
    if (typeof requestIdleCallback === "function") requestIdleCallback(run, { timeout: MOST_MS }); else setTimeout(run, SETTLE_MS);
  };
  look();
}
