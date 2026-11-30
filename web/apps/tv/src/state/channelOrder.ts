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

/** [list] in the saved order; channels the order does not know follow in their own. The same list when none is saved. */
export function orderChannels<T extends Channel>(list: T[], order: readonly string[] | undefined): T[] {
  if (!order || order.length === 0) return list;
  const rank = new Map(order.map((k, i) => [k, i]));
  return list.map((c, i) => ({ c, i })).sort((a, b) => (rank.get(editKey(a.c)) ?? 1e9) - (rank.get(editKey(b.c)) ?? 1e9) || a.i - b.i).map((x) => x.c);
}

/**
 * The order to keep after the viewer arranged [shown] (the context's channels on this playlist): keys saved before for
 * channels not here now (another playlist's favourites, hidden ones) stay at the end.
 */
export function mergeOrder(old: readonly string[] | undefined, shown: readonly string[]): string[] {
  const here = new Set(shown);
  return [...shown, ...(old ?? []).filter((k) => !here.has(k))];
}
