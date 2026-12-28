import type { Channel } from "@skmate/core";

const NUMBERS = new WeakMap<readonly Channel[], ReadonlyMap<string, number>>();

/**
 * Each channel's number: its place in the whole playlist. Worked out once per list and shared: the player's panel, the
 * guide and the search each went through every channel of the playlist again whenever they opened.
 */
export function channelNumbers(channels: readonly Channel[]): ReadonlyMap<string, number> {
  let m = NUMBERS.get(channels);
  if (!m) {
    const made = new Map<string, number>();
    channels.forEach((c, i) => made.set(c.id, i + 1));
    NUMBERS.set(channels, m = made);
  }
  return m;
}

/** The place of each channel in its own group, from one: what the lists show when they are numbered by group. */
export function placesInGroups(channels: readonly Channel[]): ReadonlyMap<string, number> {
  const last = new Map<string, number>(), made = new Map<string, number>();
  channels.forEach((c) => {
    const n = (last.get(c.group ?? "") ?? 0) + 1;
    last.set(c.group ?? "", n);
    made.set(c.id, n);
  });
  return made;
}
