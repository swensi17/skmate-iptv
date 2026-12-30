import type { Channel } from "@skmate/core";
import { isSportsChannel } from "./guideSport";
import { scoped } from "./scope";

/** What the playlist has of each section that may be empty: an empty one is not in the side menu (#5163). */
export interface Filled { movies: boolean; series: boolean; sport: boolean }
export const ALL_FILLED: Filled = { movies: true, series: true, sport: true };

export const hasSport = (channels: readonly Channel[]): boolean => channels.some((c) => isSportsChannel(c.name) || isSportsChannel(c.group || ""));

/** [section] is shown: it has something, or the viewer wants the empty ones too. */
export const isShown = (section: string, has: Filled, always: boolean): boolean =>
  always || (section === "movies" ? has.movies : section === "series" ? has.series : section === "sport" ? has.sport : true);

/**
 * What the menu had in the last run, by playlist: it opens as it was left, and its items do not come and go while the
 * list is read.
 */
const KEY = "skmate.sections.v1";
export function savedFilled(playlist: string, store: Pick<Storage, "getItem"> = localStorage): Filled | null {
  try {
    const v = JSON.parse(store.getItem(scoped(KEY)) ?? "null") as { of?: string; has?: Partial<Filled> } | null;
    return v && v.of === playlist && v.has ? { movies: !!v.has.movies, series: !!v.has.series, sport: !!v.has.sport } : null;
  } catch { return null; }
}
export function saveFilled(playlist: string, has: Filled, store: Pick<Storage, "setItem"> = localStorage): void {
  try { store.setItem(scoped(KEY), JSON.stringify({ of: playlist, has })); } catch { /* shown as found next time */ }
}

/** A phone's bar has five places, "More" the last of them: these go into it first, as far as needed. */
const BAR_PLACES = 4;
const LEAVES_BAR = ["sport", "series", "movies"];
export function fitBar<T extends readonly [string, ...unknown[]]>(all: readonly T[]): { bar: T[]; more: T[] } {
  const out = LEAVES_BAR.filter((id) => all.some((x) => x[0] === id)).slice(0, Math.max(0, all.length - BAR_PLACES));
  return { bar: all.filter((x) => out.indexOf(x[0]) < 0), more: all.filter((x) => out.indexOf(x[0]) >= 0) };
}
