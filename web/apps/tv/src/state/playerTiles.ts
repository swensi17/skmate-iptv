import type { IconName } from "@skmate/ui";
import type { Key } from "../i18n";
import { canExit } from "../platform";
import { desktop, desktopWith } from "./desktop";

/** The buttons under the picture in the player, in their default order. The person may hide them and move them (Settings › Player). */
export const PLAYER_TILES: ReadonlyArray<{ id: string; label: Key; icon: IconName }> = [
  { id: "tb-guide", label: "tbGuide", icon: "epg" },
  { id: "tb-list", label: "tbChannels", icon: "list" },
  { id: "tb-history", label: "tbHistory", icon: "history" },
  { id: "tb-prev", label: "tbPrevChannel", icon: "skip_previous" },
  { id: "tb-fav", label: "tbFavorite", icon: "favorite" },
  { id: "tb-rec", label: "tbRecord", icon: "record" },
  { id: "tb-audio", label: "pfAudio", icon: "volume_high" },
  { id: "tb-subs", label: "pfSubtitles", icon: "info" },
  { id: "tb-about", label: "sa_settings_live_key_action_describe", icon: "info" },
  { id: "tb-search", label: "navSearch", icon: "search" },
  { id: "tb-library", label: "tbLibrary", icon: "movies" },
  { id: "tb-settings", label: "navSettings", icon: "settings" },
  { id: "tb-mini", label: "tbMini", icon: "pip" },
  { id: "tb-mv", label: "tbMultiview", icon: "grid" },
  { id: "tb-sleep", label: "tbSleep", icon: "clock" },
  { id: "tb-full", label: "fullScreen", icon: "fullscreen" },
  { id: "tb-aspect", label: "tbAspect", icon: "aspect" },
  { id: "tb-exit", label: "sa_common_exit", icon: "power" },
];

/** Picture in picture: a browser and a tablet have it, a TV does not. */
export const canPip = (): boolean => desktop() === null && typeof document !== "undefined" && (document as unknown as { pictureInPictureEnabled?: boolean }).pictureInPictureEnabled === true;

/**
 * The buttons this device can have at all. Record and full screen are the Windows app's; offered on a TV, they were
 * chosen and never came (webOS 25, #4861).
 */
export function tilesHere(app = desktop() !== null, pip = canPip(), exit = canExit()): string[] {
  return KNOWN.filter((id) => (id === "tb-rec" ? app && (desktop() === null || desktopWith("record") !== null) : id === "tb-full" ? app : id === "tb-mv" ? desktop() === null : id === "tb-mini" ? pip : id === "tb-exit" ? exit : true));
}

const KNOWN = PLAYER_TILES.map((x) => x.id);

/** The saved order, cleaned: only known buttons, once each, the ones it does not mention after them in the default order. */
export function fullOrder(order: readonly string[]): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const id of order) if (KNOWN.includes(id) && !seen.has(id)) { seen.add(id); out.push(id); }
  for (const id of KNOWN) if (!seen.has(id)) out.push(id);
  return out;
}

/** Kept among the hidden ones once every button is off: one that comes with a later version stays off as well (#5513). */
const ALL_OFF = "*";

/** The hidden buttons after [id] is shown or hidden on a device that has the buttons of [here]. */
export function toggleTile(off: readonly string[], id: string, show: boolean, here: readonly string[] = KNOWN): string[] {
  const rest = (off.includes(ALL_OFF) ? KNOWN.concat(off.filter((x) => !KNOWN.includes(x))) : off).filter((x) => x !== id && x !== ALL_OFF);
  if (show) return rest;
  const next = [...rest, id];
  return here.every((x) => next.includes(x)) ? [...next, ALL_OFF] : next;
}

/** Whether [id] is hidden by the viewer. */
export const tileOff = (off: readonly string[], id: string): boolean => off.includes(ALL_OFF) || off.includes(id);

/** The buttons that can be shown now, in the person's order, without the hidden ones. */
export function arrangeTiles<T extends { id: string }>(tiles: readonly T[], order: readonly string[], off: readonly string[]): T[] {
  const rank = fullOrder(order);
  const at = (id: string) => { const i = rank.indexOf(id); return i < 0 ? rank.length : i; };
  return tiles.map((x, i) => ({ x, i })).filter(({ x }) => !tileOff(off, x.id)).sort((a, b) => at(a.x.id) - at(b.x.id) || a.i - b.i).map(({ x }) => x);
}

/**
 * The cards before the watched channels, in the person's order: the guide and the history, and the channel list once it
 * was put before the guide. That row is the first one OK opens, so a list moved to the front is under the cursor there too.
 */
export function leadTiles(order: readonly string[], off: readonly string[]): string[] {
  const rank = fullOrder(order), list = rank.indexOf("tb-list") < rank.indexOf("tb-guide") && !tileOff(off, "tb-list");
  return rank.filter((id) => id === "tb-guide" || id === "tb-history" || (id === "tb-list" && list));
}

/** The order after [id] moves one place up (-1) or down (1) among the buttons of [here]; the others are stepped over. */
export function moveTile(order: readonly string[], id: string, d: -1 | 1, here: readonly string[] = KNOWN): string[] {
  const list = fullOrder(order), i = list.indexOf(id);
  let j = i + d;
  while (j >= 0 && j < list.length && !here.includes(list[j] as string)) j += d;
  if (i < 0 || j < 0 || j >= list.length) return list;
  list.splice(i, 1);
  list.splice(j, 0, id);
  return list;
}
