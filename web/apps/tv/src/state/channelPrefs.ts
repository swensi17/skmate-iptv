import { useEffect, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { favKey } from "./favorites";
import { scoped } from "./scope";

/*
 * Channels the viewer hid from the long-press menu (Android: "Hide channel", LiveViewModel.hideChannel; they come back in
 * Settings > Categories). Kept per profile under the channel's own key (favKey: name and stream, the same channel and no
 * other) with its name beside it, so the page that shows them again can say which they are. Only a finger's menu reaches
 * it for now (the TV's menu has no such row), but what is saved is the same on every layout.
 */
const KEY = "skmate.hiddenChannels.v1";

/** favKey -> the name the channel had when it was hidden. */
export type HiddenChannels = Record<string, string>;

export function loadHidden(): HiddenChannels {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "null") as unknown;
    if (!raw || typeof raw !== "object" || Array.isArray(raw)) return {};
    const out: HiddenChannels = {};
    for (const [k, v] of Object.entries(raw as Record<string, unknown>)) if (typeof v === "string") out[k] = v;
    return out;
  } catch { return {}; }
}

export function saveHidden(h: HiddenChannels): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(h)); } catch { /* kept for this session only */ }
}

export function withHidden(h: HiddenChannels, c: Channel): HiddenChannels {
  const k = favKey(c);
  return h[k] === c.name ? h : { ...h, [k]: c.name };
}

export function withoutHidden(h: HiddenChannels, key: string): HiddenChannels {
  if (!(key in h)) return h;
  const next = { ...h };
  delete next[key];
  return next;
}

/** [channels] without the hidden ones; the same array when none is hidden. */
export function dropHidden<T extends Channel>(channels: readonly T[], h: HiddenChannels): readonly T[] {
  if (Object.keys(h).length === 0) return channels;
  return channels.filter((c) => !(favKey(c) in h));
}

// One store for the whole page: a row's menu hides, the settings page shows again, the App filters its lists.
let current: HiddenChannels | null = null;
const listeners = new Set<(h: HiddenChannels) => void>();
const read = (): HiddenChannels => (current ??= loadHidden());
function put(next: HiddenChannels): void {
  if (next === current) return;
  current = next;
  saveHidden(next);
  listeners.forEach((fn) => fn(next));
}

export const hiddenChannels = {
  get: read,
  hide: (c: Channel): void => put(withHidden(read(), c)),
  show: (key: string): void => put(withoutHidden(read(), key)),
  showAll: (): void => put({}),
};

/** The hidden channels, drawn again when they change. */
export function useHiddenChannels(): HiddenChannels {
  const [h, setH] = useState(read);
  useEffect(() => { listeners.add(setH); setH(read()); return () => { listeners.delete(setH); }; }, []);
  return h;
}

// "Remove from History" (Android's channel menu inside History): the App owns the list, so it hands over the function.
let remover: ((key: string) => void) | null = null;
export const setRecentRemover = (fn: ((key: string) => void) | null): void => { remover = fn; };
export const removeFromRecent = (key: string): void => { remover?.(key); };
