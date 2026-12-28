import type { KeyName } from "./keys";

/** What a key can do. The words for each are in strings (the same names). */
export type Action =
  | "none" | "list" | "all" | "chMenu" | "guide" | "search" | "categories" | "programme" | "records" | "menu" | "info" | "favorites" | "recents" | "playlists" | "settings"
  | "lastChannel" | "addFav" | "pause" | "restart" | "aspect" | "audio" | "subs" | "mini" | "back1" | "ahead1" | "chNext" | "chPrev";

export const ACTIONS: readonly Action[] = [
  "none", "list", "all", "favorites", "recents", "categories", "programme", "records", "guide", "search", "info", "chMenu", "menu", "playlists", "settings",
  "lastChannel", "addFav", "pause", "restart", "aspect", "audio", "subs", "mini", "back1", "ahead1", "chNext", "chPrev",
];

/** "okHold": OK kept down. */
export type JobKey = KeyName | "okHold";
export type KeyMap = Partial<Record<JobKey, Action>>;

/** Over the picture. Back stays as it is, and held down it opens the settings whatever the other keys were given. */
export const DEFAULT_KEYS: KeyMap = {
  ok: "list", okHold: "chMenu", up: "chNext", down: "chPrev", left: "menu", right: "info", chUp: "chNext", chDown: "chPrev",
  red: "programme", green: "records", yellow: "menu", blue: "categories",
  menu: "menu", info: "info", guide: "guide", list: "list", last: "lastChannel",
  playPause: "pause", play: "pause", pause: "pause", stop: "restart", rewind: "back1", forward: "ahead1", next: "chNext", prev: "chPrev",
};

/** The keys a viewer can give another job, in the order the settings show them. */
export const FREE_KEYS: readonly JobKey[] = ["ok", "okHold", "red", "green", "yellow", "blue", "left", "right", "up", "down", "info", "menu", "chUp", "chDown", "rewind", "forward", "stop"];

export function actionOf(keys: KeyMap, key: JobKey): Action {
  if (key === "back") return "none";
  return keys[key] || DEFAULT_KEYS[key] || "none";
}

/** Keys not every remote has: they are named on the screen once this one is known to have them. */
export const RARE: readonly KeyName[] = ["red", "green", "yellow", "blue", "menu", "info", "guide"];

/** The key to name beside [action] in the hints: one the remote has, or none. */
export function keyFor(keys: KeyMap, action: Action, colours: boolean, seen: readonly KeyName[]): KeyName | null {
  const order = RARE.filter((k, i) => (colours && i < 4) || seen.indexOf(k) >= 0);
  for (let i = 0; i < order.length; i++) if (actionOf(keys, order[i] as KeyName) === action) return order[i] as KeyName;
  return null;
}
