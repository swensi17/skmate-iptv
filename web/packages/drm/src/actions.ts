import type { KeyName } from "./keys";

/** What a key can do. The words for each are in strings (the same names). */
export type Action =
  | "none" | "list" | "categories" | "programme" | "records" | "menu" | "info" | "favorites" | "recents" | "playlists" | "settings"
  | "lastChannel" | "addFav" | "pause" | "restart" | "aspect" | "audio" | "subs" | "back1" | "ahead1" | "chNext" | "chPrev";

export const ACTIONS: readonly Action[] = [
  "none", "list", "categories", "programme", "records", "menu", "info", "favorites", "recents", "playlists", "settings",
  "lastChannel", "addFav", "pause", "restart", "aspect", "audio", "subs", "back1", "ahead1", "chNext", "chPrev",
];

export type KeyMap = Partial<Record<KeyName, Action>>;

/** Over the picture. OK (the list) and Back stay as they are: with them lost there would be no way to the settings. */
export const DEFAULT_KEYS: KeyMap = {
  up: "chNext", down: "chPrev", left: "menu", right: "info", chUp: "chNext", chDown: "chPrev",
  red: "programme", green: "records", yellow: "menu", blue: "categories",
  menu: "menu", info: "info", guide: "programme", list: "list", last: "lastChannel",
  playPause: "pause", play: "pause", pause: "pause", stop: "restart", rewind: "back1", forward: "ahead1", next: "chNext", prev: "chPrev",
};

/** The keys a viewer can give another job, in the order the settings show them. */
export const FREE_KEYS: readonly KeyName[] = ["red", "green", "yellow", "blue", "left", "right", "up", "down", "info", "menu", "chUp", "chDown", "rewind", "forward", "stop"];

export function actionOf(keys: KeyMap, key: KeyName): Action {
  if (key === "ok") return "list";
  if (key === "back") return "none";
  return keys[key] || DEFAULT_KEYS[key] || "none";
}

/** The keys to name beside [action] in the hints: a coloured one where the remote has them. */
export function keyFor(keys: KeyMap, action: Action, colours: boolean): KeyName | null {
  const order: KeyName[] = colours ? ["red", "green", "yellow", "blue", "menu", "info"] : ["menu", "info"];
  for (let i = 0; i < order.length; i++) if (actionOf(keys, order[i] as KeyName) === action) return order[i] as KeyName;
  return null;
}
