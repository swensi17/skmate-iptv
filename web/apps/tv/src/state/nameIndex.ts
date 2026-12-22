import { SearchIndex, type Channel } from "@skmate/core";

/**
 * The channel names normalised for search, once per channel list. Search made its own index every time it opened: on a
 * TV with thousands of channels that froze the screen for a moment before Search appeared. Now the index is made once,
 * in short slices while the app is idle after the playlist arrives ([warmNameIndex]), and every search after that
 * (the Search screen, the search box over a channel list) takes it ready.
 */
const made = new WeakMap<readonly Channel[], SearchIndex<Channel>>();
const making = new WeakSet<readonly Channel[]>();

const byName = (c: Channel): string => c.name;

/** The index of [channels], made now if the background has not made it yet. */
export function nameIndex(channels: readonly Channel[]): SearchIndex<Channel> {
  let ix = made.get(channels);
  if (!ix) { ix = new SearchIndex(channels, byName); made.set(channels, ix); }
  return ix;
}

/** [nameIndex] without a pause on the screen: a list met for the first time is read in slices, [pause] between them. */
export async function nameIndexSliced(channels: readonly Channel[], pause: () => Promise<void>): Promise<SearchIndex<Channel>> {
  if (!made.has(channels)) {
    const ix = await SearchIndex.build(channels, byName, pause);
    if (ix && !made.has(channels)) made.set(channels, ix);
  }
  return nameIndex(channels);
}

/** Makes the index of [channels] in the background, a few milliseconds at a time; a list already made is left alone. */
export function warmNameIndex(channels: readonly Channel[], pause: () => Promise<void> = () => new Promise((r) => { setTimeout(r, 16); })): void {
  if (channels.length === 0 || made.has(channels) || making.has(channels)) return;
  making.add(channels);
  void SearchIndex.build(channels, byName, pause, { sliceMs: 6, cancelled: () => made.has(channels) }).then((ix) => {
    making.delete(channels);
    if (ix && !made.has(channels)) made.set(channels, ix);
  });
}
