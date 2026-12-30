import type { Channel } from "@skmate/core";

/** What the player's list opens on, and the row the search comes back to: both follow the channel that plays (#6504). */

interface Cat { key: string; channels: readonly Channel[]; head?: boolean }

const has = (list: readonly Channel[], id: string): boolean => list.some((c) => c.id === id);
/** The same channels, in whatever order they stand. */
const same = (a: readonly Channel[], b: readonly Channel[]): boolean => {
  if (a.length !== b.length) return false;
  const ids = new Set(b.map((x) => x.id));
  return a.every((x) => ids.has(x.id));
};

/**
 * The channels the list opens with in the category [key]. A channel found by a search plays from the list of what was
 * found, and that list stood under the name of a category it is not: the category itself is shown.
 */
export function panelList(plays: readonly Channel[], playing: Channel, key: string, cats: readonly Cat[]): readonly Channel[] {
  if (cats.some((c) => !c.head && same(c.channels, plays))) return plays;
  const cat = cats.find((c) => !c.head && c.key === key);
  return cat && has(cat.channels, playing.id) ? cat.channels : plays;
}

/** The row of the search to stand on: the one left from, or the channel gone to since then. */
export const backRow = (row: string | null, opened: string | null, plays: string | null): string | null =>
  (row !== null && opened !== null && plays !== null && plays !== opened ? `c${plays}` : row);

/** The channel the player was left on, for the search under it. */
export const leftOn: { id: string | null } = { id: null };
