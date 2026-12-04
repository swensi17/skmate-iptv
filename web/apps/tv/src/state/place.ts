/**
 * Where the viewer was when the app reloaded itself (an update, cleared memory, a restored backup): the menu's section
 * and the settings page open, so the app comes back there instead of Home. Kept in sessionStorage, which lives only
 * as long as the app is running: a real start (the TV switched on, the app opened again) starts as set in
 * Settings › Startup. A reload that starts over on purpose (another profile, the TV off for long) forgets it first.
 */
export interface Place {
  section: string;
  guideAsLive: boolean;
  /** The settings page open, "" for the list, null when Settings was closed. */
  sheet: string | null;
}

const KEY = "skmate.place.v1";

type Store = Pick<Storage, "getItem" | "setItem" | "removeItem">;
const session = (): Store | null => {
  try { return typeof sessionStorage === "undefined" ? null : sessionStorage; } catch { return null; }
};

export function savePlace(p: Place, store: Store | null = session()): void {
  try { store?.setItem(KEY, JSON.stringify(p)); } catch { /* no place to keep it */ }
}

export function loadPlace(store: Store | null = session()): Place | null {
  try {
    const p = JSON.parse(store?.getItem(KEY) ?? "null") as Partial<Place> | null;
    if (!p || typeof p.section !== "string") return null;
    return { section: p.section, guideAsLive: p.guideAsLive === true, sheet: typeof p.sheet === "string" ? p.sheet : null };
  } catch {
    return null;
  }
}

export function forgetPlace(store: Store | null = session()): void {
  try { store?.removeItem(KEY); } catch { /* nothing kept */ }
}
