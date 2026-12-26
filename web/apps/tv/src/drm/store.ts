import { scoped } from "../state/scope";

/** The design's own settings: one string, in the backup with the rest of the app's (every key that begins with `skmate.`). */
const PREFS = "skmate.drm.v1";
/** The category the last channel was opened from, a playlist each. */
const PLACE = "skmate.drm.place.v1";

/** What the design opened with in 2.9.20 (prefs.ts, FIRST_LOOK): the package itself is fetched only with the design. */
export const FIRST_LOOK = '{"lines":25,"picture":"window","side":"right","palette":0}';

/** Nothing kept, but a channel was opened from this design before: the viewer knows it from 2.9.20, when nothing was written down until changed. */
export function loadDrmPrefs(): string | null {
  try {
    const kept = localStorage.getItem(scoped(PREFS));
    if (kept !== null) return kept;
    const place = scoped(`${PLACE}.`);
    for (let i = 0; i < localStorage.length; i++) if ((localStorage.key(i) || "").indexOf(place) === 0) return FIRST_LOOK;
  } catch { /* storage off */ }
  return null;
}
export function saveDrmPrefs(text: string): void { try { localStorage.setItem(scoped(PREFS), text); } catch { /* storage off: until the app closes */ } }

export interface DrmPlace { id: string; category: string }
export const drmPlace = {
  load(playlist: string): DrmPlace | null {
    try {
      const p = JSON.parse(localStorage.getItem(scoped(`${PLACE}.${playlist}`)) ?? "null") as Partial<DrmPlace> | null;
      return p && typeof p.id === "string" && typeof p.category === "string" ? { id: p.id, category: p.category } : null;
    } catch { return null; }
  },
  save(playlist: string, p: DrmPlace): void { try { localStorage.setItem(scoped(`${PLACE}.${playlist}`), JSON.stringify(p)); } catch { /* storage off */ } },
};

/**
 * Starts of the design that did not live long. Two in a row (the TV froze or the app was cut off): the ordinary
 * design opens instead.
 */
const BOOT = "skmate.drmboot";
export const BOOT_SAFE_MS = 15_000;
export const drmBoot = {
  /** Counts a start; false when the design should not be tried. */
  begin(): boolean {
    try {
      const n = Number(localStorage.getItem(BOOT) ?? 0) || 0;
      if (n >= 2) { localStorage.removeItem(BOOT); return false; }
      localStorage.setItem(BOOT, String(n + 1));
    } catch { /* storage off */ }
    return true;
  },
  stood(): void { try { localStorage.removeItem(BOOT); } catch { /* nothing kept */ } },
};
