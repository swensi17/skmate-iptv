import type { Movie } from "@skmate/core";
import { besideAt, type Titled } from "./clipSeries";
import { clipFacts, clipName } from "./clipFacts";
import { askServer, isClip, kinoHall, tubeAll, tubeHere, type KinoItem, type KinoTube } from "./kino";

/** The videos on both sides of one: the same series or show first, then the order of its category. [as] is what the next one is to it. */
export interface Beside { prev: Movie | null; next: Movie | null; as?: "episode" | "part" | "show" | "list" }
const SONG = /lyric|official (?:music )?(?:video|audio)|visuali[sz]er/i;
const read_ = new WeakMap<readonly KinoItem[], Titled[]>();
function titled(list: readonly KinoItem[]): Titled[] {
  let t = read_.get(list);
  if (!t) read_.set(list, t = list.map((x) => { const name = x.kino?.raw ?? x.name; return { id: x.id, name, song: SONG.test(name) }; }));
  return t;
}
const NONE: Beside = { prev: null, next: null };

export function besideOf(list: readonly KinoItem[], id: string): Beside | null {
  const at = list.findIndex((x) => x.id === id);
  if (at < 0) return null;
  const names = titled(list), next = besideAt(names, at, 1), prev = besideAt(names, at, -1);
  return { prev: prev ? (list[prev.at] as Movie) : null, next: next ? (list[next.at] as Movie) : null, ...(next ? { as: next.as } : {}) };
}

/** What plays before and after a channel's video. The next episode may stand anywhere, so the whole list is read; songs go in order and need it only at the end of what is here. */
export async function clipQueue(item: Movie, hall = kinoHall, read: (x: KinoTube) => Promise<void> = (x) => tubeAll(x, (url) => askServer(url.slice(url.lastIndexOf("/") + 1)))): Promise<Beside> {
  if (!isClip(item)) return NONE;
  const tubes = ((await hall()).tubes ?? []).filter((x) => x.count > 0);
  const whole = (x: KinoTube) => tubeHere(x).length >= x.count;
  for (const x of tubes) {
    const here = besideOf(tubeHere(x), item.id);
    if (!here) continue;
    if (whole(x) || (here.next && SONG.test((item as KinoItem).kino?.raw ?? item.name))) return here;
    await read(x).catch(() => undefined);
    return besideOf(tubeHere(x), item.id) ?? here;
  }
  // Begun long ago: it stands deep in a list that is not read yet. Its own channel is asked first.
  const name = clipName(item), channel = name ? (await clipFacts(name).catch(() => null))?.channel : undefined;
  const rest = tubes.filter((x) => !whole(x)).sort((a, b) => Number(b.id === channel) - Number(a.id === channel)).slice(0, 4);
  for (const x of rest) {
    await read(x).catch(() => undefined);
    const here = besideOf(tubeHere(x), item.id);
    if (here) return here;
  }
  return NONE;
}
