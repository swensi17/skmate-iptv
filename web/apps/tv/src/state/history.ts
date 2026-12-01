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

/**
 * Finds the channels the history's keys stand for in this playlist. A key without a tvg-id holds the stream address,
 * and many providers put a fresh token into it at every download: the exact key is then gone, the last channel was
 * not found and the oldest one with a lasting key started instead (webOS 6, #1875). Such a key goes to the one
 * channel of that name at the same provider, as favourites do (migrateFavorites); never one key to several channels.
 */
export function historyResolver(channels: readonly Channel[]): (key: string) => Channel | undefined {
  const byKey = new Map<string, Channel>();
  let byName: Map<string, Channel[]> | null = null;
  for (const c of channels) if (!byKey.has(channelKey(c))) byKey.set(channelKey(c), c);
  return (key) => {
    const exact = byKey.get(key);
    if (exact) return exact;
    const cut = key.lastIndexOf("|http");
    if (cut <= 0) return undefined; // a tvg-id key: only as it is
    if (!byName) { byName = new Map(); for (const c of channels) { const l = byName.get(c.name); if (l) l.push(c); else byName.set(c.name, [c]); } }
    const host = hostOf(key.slice(cut + 1));
    const same = byName.get(key.slice(0, cut))?.filter((c) => hostOf(c.url) === host);
    return same && same.length === 1 ? same[0] : undefined;
  };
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
