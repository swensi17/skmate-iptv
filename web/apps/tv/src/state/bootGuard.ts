/**
 * The start plays a channel by itself (Settings › Startup). A set that died on it (#3294, "froze and will not start")
 * would open the same channel again at every start. The mark is kept for the first moments of such a start: found at
 * the next one, the app opens on its channels once instead.
 */
const KEY = "skmate.startplay";
/** A start that stood this long is a good one. */
export const START_SAFE_MS = 20_000;

type Store = Pick<Storage, "getItem" | "setItem" | "removeItem">;
const local = (): Store | null => {
  try { return typeof localStorage === "undefined" ? null : localStorage; } catch { return null; }
};

/** The app is still here, or is being closed by its viewer. */
export function startStood(store: Store | null = local()): void {
  try { store?.removeItem(KEY); } catch { /* nothing kept */ }
}

/** Whether the channel may be started now: false once after a start that was cut off. */
export function mayStartPlaying(store: Store | null = local()): boolean {
  try {
    if (store?.getItem(KEY) === "1") { startStood(store); return false; }
    store?.setItem(KEY, "1");
  } catch { /* storage blocked: as before */ }
  return true;
}
