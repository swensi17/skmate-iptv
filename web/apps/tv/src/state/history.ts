import type { Channel } from "@skmate/core";
import { channelKey } from "./favorites";
import { scoped } from "./scope";

const KEY = "skmate.history.v1";
export const MAX_RECENT = 50;

/** [key] goes to the front of the list; an earlier entry of it is dropped, the list is capped. */
export function pushRecent(list: readonly string[], key: string, max = MAX_RECENT): string[] {
  return [key, ...list.filter((k) => k !== key)].slice(0, max);
}

const hostOf = (url: string): string => { try { return new URL(url).host; } catch { return ""; } };
const pathOf = (url: string): string => { try { const u = new URL(url); return u.host + u.pathname; } catch { return url; } };

/**
 * The key a watched channel is remembered by: its name with its stream address, this channel and no other. The
 * channel key (a tvg-id when there is one) is shared by the HD, SD and +2 copies and, at some providers, by whole
 * groups: "Last channel" then started the first channel of that tvg-id, another one than was watched (webOS 6.6).
 */
export const historyKey = (c: Channel): string => `${c.ownName ?? c.name}|${c.url}`;

/**
 * Finds the channels the history's keys stand for in this playlist. A key without a tvg-id holds the stream address,
 * and many providers put a fresh token into it at every download: the exact key is then gone, the last channel was
 * not found and the oldest one with a lasting key started instead (webOS 6, #1875). Such a key goes to the one
 * channel of that name at the same provider, as favourites do (migrateFavorites); never one key to several channels.
 */
const RESOLVERS = new WeakMap<readonly Channel[], (key: string) => Channel | undefined>();

export function historyResolver(channels: readonly Channel[]): (key: string) => Channel | undefined {
  // One per list: the recent channels are worked out again after every channel played, and reading every key of a
  // playlist of thousands each time was a pause as the player closed.
  let r = RESOLVERS.get(channels);
  if (!r) { r = makeResolver(channels, false); RESOLVERS.set(channels, r); }
  return r;
}

/** The same for a key known to be of this very playlist: its provider may have moved to another address meanwhile. */
const OWN = new WeakMap<readonly Channel[], (key: string) => Channel | undefined>();
export function ownResolver(channels: readonly Channel[]): (key: string) => Channel | undefined {
  let r = OWN.get(channels);
  if (!r) { r = makeResolver(channels, true); OWN.set(channels, r); }
  return r;
}

/** Whether [key] holds the stream of [c], whatever token follows the address. */
export function sameStream(key: string, c: Channel): boolean {
  const cut = key.lastIndexOf("|http");
  return key === historyKey(c) || (cut > 0 && pathOf(key.slice(cut + 1)) === pathOf(c.url));
}

function makeResolver(channels: readonly Channel[], own: boolean): (key: string) => Channel | undefined {
  // Each table is made when a key first needs it: with nothing watched yet there is nothing to look up.
  let byKey: Map<string, Channel> | null = null;
  let byOld: Map<string, Channel> | null = null;
  let byName: Map<string, Channel[]> | null = null;
  const table = (keyOf: (c: Channel) => string) => {
    const m = new Map<string, Channel>();
    for (const c of channels) { const k = keyOf(c); if (!m.has(k)) m.set(k, c); }
    return m;
  };
  return (key) => {
    const exact = (byKey ??= table(historyKey)).get(key) ?? (byOld ??= table(channelKey)).get(key); // the second: entries kept before 2.8.2
    if (exact) return exact;
    const cut = key.lastIndexOf("|http");
    if (cut <= 0) return undefined; // a tvg-id key: only as it is
    if (!byName) { byName = new Map(); for (const c of channels) { const n = c.ownName ?? c.name, l = byName.get(n); if (l) l.push(c); else byName.set(n, [c]); } }
    const url = key.slice(cut + 1);
    const host = hostOf(url);
    const named = byName.get(key.slice(0, cut));
    if (!named) { // kept under the name the viewer gave the channel (up to 2.9.16): the one channel at that very address
      const here = channels.filter((c) => c.url === url);
      return here.length === 1 ? here[0] : undefined;
    }
    const same = named.filter((c) => hostOf(c.url) === host);
    if (same.length === 1) return same[0];
    if (own && same.length === 0) return named.length === 1 ? named[0] : undefined;
    // Several of that name there: the one at the same address, only its token changed.
    const path = pathOf(url);
    const at = same.filter((c) => pathOf(c.url) === path);
    return at.length === 1 ? at[0] : undefined;
  };
}

/** [keys] without every entry that stands for [c] (its older addresses too). */
export function withoutRecent(channels: readonly Channel[], keys: readonly string[], c: Channel): string[] {
  const find = historyResolver(channels);
  return keys.filter((k) => find(k)?.id !== c.id);
}

/** The recently watched channels that are still in the playlist, the latest first. */
export function recentChannels(channels: readonly Channel[], keys: readonly string[]): Channel[] {
  const find = historyResolver(channels);
  const out: Channel[] = [];
  const seen = new Set<string>();
  for (const k of keys) { const c = find(k); if (c && !seen.has(c.id)) { seen.add(c.id); out.push(c); } }
  return out;
}

export function loadHistory(): string[] {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "[]") as unknown;
    return Array.isArray(raw) ? raw.filter((x): x is string => typeof x === "string").slice(0, MAX_RECENT) : [];
  } catch {
    return [];
  }
}

export function saveHistory(list: readonly string[]): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(list)); } catch { /* not remembered */ }
}
