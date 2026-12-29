import type { Movie, Show } from "@skmate/core";
import { scoped } from "./scope";

/** The films and shows the viewer marked as favourites, per profile and playlist: only their ids, the newest first. */
const KEY = "skmate.vodFavorites.v1";
const KEEP = 500;

export const filmMarkOf = (place: string, kind: "movie" | "series", id: string): string => `${place}|${kind}|${id}`;

export function loadFilmMarks(): string[] {
  try {
    const v = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "[]") as unknown;
    return Array.isArray(v) ? v.filter((x): x is string => typeof x === "string") : [];
  } catch { return []; }
}

export const isMarked = (marks: readonly string[], place: string, kind: "movie" | "series", id: string): boolean => marks.indexOf(filmMarkOf(place, kind, id)) >= 0;

/** Marks or unmarks; the marks as they are now. */
export function toggleFilmMark(place: string, kind: "movie" | "series", id: string): string[] {
  const k = filmMarkOf(place, kind, id), was = loadFilmMarks();
  const next = was.indexOf(k) >= 0 ? was.filter((x) => x !== k) : [k, ...was].slice(0, KEEP);
  try { localStorage.setItem(scoped(KEY), JSON.stringify(next)); } catch { /* storage full: the mark is just not kept */ }
  return next;
}

/** [items] that are marked, the last marked first. */
export function markedOf<T extends Movie | Show>(items: readonly T[], marks: readonly string[], placeOf: (id: string) => string, kind: "movie" | "series"): T[] {
  const at = new Map<string, number>();
  marks.forEach((m, i) => at.set(m, i));
  const rank = (i: T) => at.get(filmMarkOf(placeOf(i.id), kind, i.id));
  return items.filter((i) => rank(i) !== undefined).sort((a, b) => (rank(a) as number) - (rank(b) as number));
}
