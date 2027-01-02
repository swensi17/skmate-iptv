import type { Channel } from "@skmate/core";
import { historyKey, ownResolver, historyResolver, MAX_RECENT, pushRecent, sameStream } from "./history";
import { ALL_PLAYLISTS } from "./playlists";
import { scoped } from "./scope";

const KEY = "skmate.historyOf.v1";

/**
 * Whose the watched channels are: the playlists each history key was watched in. Two playlists of one provider hold
 * the same names at the same host, and a channel of the one put away came up in the history of the other. Kept beside
 * the history, whose own form stays: a version before this one still reads it. A key with no playlist is from before.
 */
export type Owners = Readonly<Record<string, readonly string[]>>;
export interface Seen { keys: readonly string[]; of: Owners }

/** The playlist [c] stands in: the open one, or the one its id is marked with among all playlists. */
export const playlistOf = (c: Channel, open: string): string => (open === ALL_PLAYLISTS ? c.id.slice(c.id.lastIndexOf("@") + 1) : open);

const PARTS = new WeakMap<readonly Channel[], Map<string, Channel[]>>();
function part(channels: readonly Channel[], open: string, id: string): readonly Channel[] {
  if (open !== ALL_PLAYLISTS) return open === id ? channels : [];
  let m = PARTS.get(channels);
  if (!m) {
    m = new Map();
    for (const c of channels) { const p = playlistOf(c, open), l = m.get(p); if (l) l.push(c); else m.set(p, [c]); }
    PARTS.set(channels, m);
  }
  return m.get(id) ?? [];
}

/** The channel a key stands for: only in the playlists it was watched in; one from before, in any, as it was. */
export function findSeen(channels: readonly Channel[], open: string, key: string, of: readonly string[] | undefined): Channel | undefined {
  if (!of || of.length === 0) return historyResolver(channels)(key);
  for (const id of of) { const c = ownResolver(part(channels, open, id))(key); if (c) return c; }
  // Among all playlists a channel two of them have is shown once, in the earlier one (joinPlaylists).
  const c = open === ALL_PLAYLISTS ? historyResolver(channels)(key) : undefined;
  return c && historyKey(c) === key ? c : undefined;
}

export function recentSeen(channels: readonly Channel[], open: string, seen: Seen): Channel[] {
  const out: Channel[] = [], ids = new Set<string>();
  for (const k of seen.keys) { const c = findSeen(channels, open, k, seen.of[k]); if (c && !ids.has(c.id)) { ids.add(c.id); out.push(c); } }
  return out;
}

const only = (keys: readonly string[], of: Owners): Owners => {
  const out: Record<string, readonly string[]> = {};
  for (const k of keys) if (of[k]) out[k] = of[k] as readonly string[];
  return out;
};

/** [c] was watched in the playlist [open]. */
export function watched(seen: Seen, c: Channel, open: string): Seen {
  const key = historyKey(c), id = playlistOf(c, open), keys = pushRecent(seen.keys, key, MAX_RECENT);
  return { keys, of: only(keys, { ...seen.of, [key]: [id, ...(seen.of[key] ?? []).filter((x) => x !== id)] }) };
}

/** Without [c]. */
export function unwatched(seen: Seen, channels: readonly Channel[], open: string, c: Channel): Seen {
  const keys = seen.keys.filter((k) => findSeen(channels, open, k, seen.of[k])?.id !== c.id);
  return { keys, of: only(keys, seen.of) };
}

/** Keys from before get the playlist they are surely of: the same stream, or the only playlist there is. The same object when there is nothing to say. */
export function claim(seen: Seen, channels: readonly Channel[], open: string, playlists: number): Seen {
  const of: Record<string, readonly string[]> = { ...seen.of };
  let changed = false;
  for (const k of seen.keys) {
    if (of[k]) continue;
    const c = historyResolver(channels)(k);
    if (c && (playlists === 1 || sameStream(k, c))) { of[k] = [playlistOf(c, open)]; changed = true; }
  }
  return changed ? { keys: seen.keys, of } : seen;
}

/** The playlist [id] was deleted: what was watched only in it goes; with no playlist [left], everything. */
export function forgetPlaylist(seen: Seen, channels: readonly Channel[], open: string, id: string, left: number): Seen {
  if (left === 0) return { keys: [], of: {} };
  const of: Record<string, readonly string[]> = {};
  const keys = seen.keys.filter((k) => {
    const mine = seen.of[k];
    if (!mine) { const c = historyResolver(channels)(k); return !c || playlistOf(c, open) !== id; }
    const rest = mine.filter((x) => x !== id);
    if (rest.length > 0) of[k] = rest;
    return rest.length > 0;
  });
  return { keys, of };
}

export function loadOwners(): Owners {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "{}") as Record<string, unknown> | null;
    const out: Record<string, string[]> = {};
    if (raw && typeof raw === "object") for (const k of Object.keys(raw)) { const v = raw[k]; if (Array.isArray(v)) out[k] = v.filter((x): x is string => typeof x === "string"); }
    return out;
  } catch { return {}; }
}

export function saveOwners(of: Owners): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(of)); } catch { /* found by the name again, as before */ }
}
