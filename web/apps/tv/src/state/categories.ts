import { scoped } from "./scope";

/*
 * Home categories the viewer hid or put in their own order (Android: LiveViewModel hideCategory / moveCategory /
 * restoreCategory, kept in the customization store per profile and media type). The web keeps the provider groups'
 * names; a playlist that no longer has a name simply ignores it.
 */
const KEY = "skmate.liveCategories.v1";

export interface CategoryState { hidden: string[]; order: string[] }

export const EMPTY: CategoryState = { hidden: [], order: [] };

/**
 * The playlist the categories belong to: each keeps its own hidden groups and order (Tizen #1731: arranging one
 * playlist's groups wrote over the other's order, which went back to A–Z). Set by the app for the playlist shown.
 */
let current: string | null = null;
export function setCategoriesPlaylist(id: string | null): void { current = id; }

const keyOf = (playlist: string | null) => scoped(playlist ? `${KEY}.${playlist}` : KEY);

function read(key: string): CategoryState | null {
  const raw = JSON.parse(localStorage.getItem(key) ?? "null") as Partial<CategoryState> | null;
  if (!raw) return null;
  const list = (v: unknown): string[] => (Array.isArray(v) ? v.filter((x): x is string => typeof x === "string") : []);
  return { hidden: list(raw.hidden), order: list(raw.order) };
}

/** This playlist's own state; one never arranged yet starts from the state kept before 2.7.9 (one for all playlists). */
export function loadCategories(playlist: string | null = current): CategoryState {
  try { return (playlist ? read(keyOf(playlist)) : null) ?? read(keyOf(null)) ?? EMPTY; } catch { return EMPTY; }
}

export function saveCategories(s: CategoryState, playlist: string | null = current): void {
  try { localStorage.setItem(keyOf(playlist), JSON.stringify(s)); } catch { /* kept for this session only */ }
}

/** The one that takes the place of [key] once it is hidden: the next in the list, or the one before the last. */
export function besideCategory(keys: readonly string[], key: string): string | null {
  const at = keys.indexOf(key);
  return at < 0 ? null : keys[at + 1] ?? keys[at - 1] ?? null;
}

export function hideCategory(s: CategoryState, name: string): CategoryState {
  return s.hidden.includes(name) ? s : { ...s, hidden: [...s.hidden, name] };
}

/**
 * "All channels" without what the hidden categories hold: one list for the channels screen, the player's panel and the
 * start. A channel that is in a shown category too stays; the same array comes back while nothing is hidden.
 */
export function withoutHidden<C>(channels: readonly C[], groups: ReadonlyArray<{ name: string; channels: readonly C[] }>, s: CategoryState): readonly C[] {
  if (s.hidden.length === 0) return channels;
  const out = new Set<C>();
  for (const g of groups) if (s.hidden.includes(g.name)) for (const c of g.channels) out.add(c);
  if (out.size === 0) return channels;
  for (const g of groups) if (!s.hidden.includes(g.name)) for (const c of g.channels) out.delete(c);
  return channels.filter((c) => !out.has(c));
}

/** [names] without the hidden ones, the saved order first (names it does not know keep their place after them). */
export function arrangeCategories<T extends { name: string }>(items: readonly T[], s: CategoryState): T[] {
  const shown = items.filter((x) => !s.hidden.includes(x.name));
  if (s.order.length === 0) return shown;
  const rank = new Map(s.order.map((n, i) => [n, i]));
  return shown.map((x, i) => ({ x, i })).sort((a, b) => (rank.get(a.x.name) ?? 1e9) - (rank.get(b.x.name) ?? 1e9) || a.i - b.i).map((v) => v.x);
}

/** MoveOrderOverlay.goTo: the carried row goes to [to]; same list when nothing changes. */
export function moveItem<T>(list: readonly T[], from: number, to: number): T[] {
  if (from === to || from < 0 || to < 0 || from >= list.length || to >= list.length) return list.slice();
  const out = list.slice();
  out.splice(to, 0, out.splice(from, 1)[0] as T);
  return out;
}

/** What "Restore to playlist default" would undo (CategoryRestorePlan): hidden ones show again, the order is cleared. */
export function restorePlan(s: CategoryState): { hidden: number; order: boolean } {
  return { hidden: s.hidden.length, order: s.order.length > 0 };
}
export const restoreAll = (): CategoryState => EMPTY;
