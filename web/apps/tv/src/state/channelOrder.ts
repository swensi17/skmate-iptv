import type { Channel } from "@skmate/core";
import { editKey } from "./channelEdits";
import { scoped } from "./scope";

/*
 * The viewer's own order of channels inside a provider group or the favourites (Android: channel menu › Move, kept in
 * content_order per profile and context). All channels, history and catch-up keep the playlist's order.
 */
const KEY = "skmate.channelOrder.v1";

/** The context of the favourites; a provider group's context is its name. */
export const FAV_ORDER = "~fav";

export type ChannelOrder = Record<string, string[]>;

export function loadChannelOrder(): ChannelOrder {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "{}") as unknown;
    const out: ChannelOrder = {};
    if (raw && typeof raw === "object" && !Array.isArray(raw)) {
      for (const [k, v] of Object.entries(raw)) if (Array.isArray(v)) out[k] = v.filter((x): x is string => typeof x === "string");
    }
    return out;
  } catch { return {}; }
}

export function saveChannelOrder(o: ChannelOrder): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(o)); } catch { /* kept for this session only */ }
}

/** A stream's address without what a provider changes at every download (a token in the query). */
const bare = (key: string): string => { const at = key.search(/[?#]/); return at >= 0 ? key.slice(0, at) : key; };

/** The keys that stand alone under their bare address, by it: where several share one, the query says which channel it is. */
function byBare(keys: readonly string[]): Map<string, string> {
  const out = new Map<string, string>(), twice = new Set<string>();
  for (const k of keys) { const b = bare(k); if (out.has(b)) twice.add(b); else out.set(b, k); }
  twice.forEach((b) => out.delete(b));
  return out;
}

/**
 * Which saved key each of [keys] is kept under: its own, else the one of the same address with another token. Without
 * it the viewer's order was gone at the next update of a playlist whose links carry a fresh token.
 */
function savedKeys(keys: readonly string[], order: readonly string[]): Map<string, string> {
  const saved = new Set(order);
  const out = new Map<string, string>();
  let lost = false;
  for (const k of keys) if (saved.has(k)) out.set(k, k); else lost = true;
  if (!lost) return out;
  const here = byBare(keys), there = byBare(order);
  here.forEach((k, b) => { const s = there.get(b); if (s !== undefined && !out.has(k)) out.set(k, s); });
  return out;
}

/** [list] in the saved order; channels the order does not know follow in their own. The same list when none is saved. */
export function orderChannels<T extends Channel>(list: readonly T[], order: readonly string[] | undefined): readonly T[] {
  if (!order || order.length === 0) return list;
  const rank = new Map(order.map((k, i) => [k, i]));
  const saved = savedKeys(list.map(editKey), order);
  return list.map((c, i) => ({ c, i, r: rank.get(saved.get(editKey(c)) ?? "") ?? 1e9 })).sort((a, b) => a.r - b.r || a.i - b.i).map((x) => x.c);
}

/** [order] with the channels that moved to another address kept in their places; the same list when none of them is in it. */
export function followOrder(order: readonly string[] | undefined, moved: ReadonlyMap<string, string>): readonly string[] | undefined {
  if (!order || !order.some((k) => moved.has(k))) return order;
  return Array.from(new Set(order.map((k) => moved.get(k) ?? k)));
}

/**
 * The order to keep after the viewer arranged [shown] (the context's channels on this playlist): keys saved before for
 * channels not here now (another playlist's favourites, hidden ones) stay at the end.
 */
export function mergeOrder(old: readonly string[] | undefined, shown: readonly string[]): string[] {
  const here = new Set(shown);
  savedKeys(shown, old ?? []).forEach((k) => here.add(k)); // the same channels under their former tokens
  return [...shown, ...(old ?? []).filter((k) => !here.has(k))];
}
