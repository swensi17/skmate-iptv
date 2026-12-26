import { ACTIONS, FREE_KEYS, RARE, type Action, type KeyMap } from "./actions";
import type { DrmHost } from "./contract";
import type { KeyName } from "./keys";
import { ACCENTS, THEME_ORDER } from "./theme";

/** The design's own settings. The viewer's channels, favourites and the rest are the app's and are never copied here. */
export interface Prefs {
  /** Rows on a page. */
  lines: number;
  /** While a list is open the picture stays whole under it, or goes to a small window. */
  picture: "full" | "window";
  /** The list's side. */
  side: "left" | "right";
  /** theme.ts: the theme; the accent, the chosen row and the programme's colour are 0 for the theme's own. */
  palette: number;
  accent: number;
  cursor: number;
  sub: number;
  /** How dark the lists are over the picture, percent. */
  dim: number;
  /** Left and right in a list: to the categories and the programme, or a page back and on. */
  arrows: "go" | "page";
  logos: boolean;
  /** The channels' numbers. */
  numbers: boolean;
  /** What is on now, after the channel's name. */
  programme: boolean;
  /** Seconds the channel's info stays. */
  info: number;
  keys: KeyMap;
  /** Rare keys this remote has pressed (actions.ts, RARE). */
  seen: KeyName[];
}

/** What the design opened with in 2.9.20: whoever used it then and changed nothing keeps that look. */
export const FIRST_LOOK = '{"lines":25,"picture":"window","side":"right","palette":0}';

export const LINES = [10, 12, 14, 16, 18, 20, 22, 25];
export const DIMS = [55, 65, 75, 85, 100];
export const INFO_SECONDS = [3, 5, 8, 12];

export const defaults = (): Prefs => ({ lines: 16, picture: "full", side: "left", palette: 4, accent: 0, cursor: 0, sub: 0, dim: 75, arrows: "go", logos: true, numbers: true, programme: true, info: 5, keys: {}, seen: [] });

const oneOf = <T>(v: unknown, list: readonly T[], or: T): T => (list.indexOf(v as T) >= 0 ? (v as T) : or);

/** Reads what was kept; anything unknown or damaged falls back to the usual value, one by one. */
export function parsePrefs(raw: string | null): Prefs {
  const d = defaults();
  let o: Record<string, unknown> = {};
  try { const v = JSON.parse(raw || "{}") as unknown; if (v && typeof v === "object") o = v as Record<string, unknown>; } catch { /* the usual ones */ }
  const keys: KeyMap = {};
  const kept = (o.keys && typeof o.keys === "object" ? o.keys : {}) as Record<string, unknown>;
  FREE_KEYS.forEach((k) => { if (ACTIONS.indexOf(kept[k] as Action) >= 0) keys[k] = kept[k] as Action; });
  return {
    lines: oneOf(o.lines, LINES, d.lines), picture: oneOf(o.picture, ["full", "window"] as const, d.picture), side: oneOf(o.side, ["left", "right"] as const, d.side),
    palette: oneOf(o.palette, THEME_ORDER, d.palette), accent: ACCENTS[o.accent as number] ? (o.accent as number) : 0,
    cursor: oneOf(o.cursor, [1, 2, 3], 0), sub: oneOf(o.sub, [1, 2, 3], 0), dim: oneOf(o.dim, DIMS, d.dim), arrows: oneOf(o.arrows, ["go", "page"] as const, d.arrows),
    logos: o.logos !== false, numbers: o.numbers !== false, programme: o.programme !== false, info: oneOf(o.info, INFO_SECONDS, d.info), keys,
    seen: Array.isArray(o.seen) ? RARE.filter((k) => (o.seen as unknown[]).indexOf(k) >= 0) : [],
  };
}

export function makePrefs(host: Pick<DrmHost, "loadPrefs" | "savePrefs">) {
  const kept = host.loadPrefs();
  let now = parsePrefs(kept);
  // Written down at once: a later version may open with another look, and this viewer has got used to this one.
  if (kept === null) host.savePrefs(JSON.stringify(now));
  return {
    get: (): Prefs => now,
    set(patch: Partial<Prefs>): void {
      now = Object.assign({}, now, patch);
      host.savePrefs(JSON.stringify(now));
    },
  };
}
export type PrefsStore = ReturnType<typeof makePrefs>;
