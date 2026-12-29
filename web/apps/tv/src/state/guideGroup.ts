import { groupsOf, type Channel } from "@skmate/core";
import { arrangeCategories, loadCategories } from "./categories";
import { isFavorite } from "./favorites";

/** The favourites among the guide's groups; no playlist's group is called so. */
export const FAVORITE_ROWS = "*favorites";
/** The group the guide stands on; null: every channel. */
let chosen: string | null = null;
export const keepGuideGroup = (g: string | null): void => { chosen = g; };

/** The rows of one group out of all the guide's rows. */
export function rowsOf(rows: readonly Channel[], group: string | null, favorites: ReadonlySet<string>): readonly Channel[] {
  if (group === null) return rows;
  return group === FAVORITE_ROWS ? rows.filter((c) => isFavorite(favorites, c)) : rows.filter((c) => c.group === group);
}

/** The groups to choose from, in the viewer's own order and without the hidden ones: those with a row in the guide. */
export function guideGroups(rows: readonly Channel[]): string[] {
  return arrangeCategories(groupsOf(rows), loadCategories()).map((g) => g.name);
}

/** The group the guide opens on: the one left last, unless the channel it opens at is not in it (or it has gone). */
export function openingGroup(channels: readonly Channel[], at: string | null, favorites: ReadonlySet<string>): string | null {
  if (chosen === null) return null;
  const list = rowsOf(channels, chosen, favorites);
  if (list.length === 0 || (at !== null && channels.some((c) => c.id === at) && !list.some((c) => c.id === at))) chosen = null;
  return chosen;
}
