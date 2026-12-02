import type { Key } from "../i18n";

/** The buttons under the picture in the player, in their default order. The person may hide them and move them (Settings › Player). */
export const PLAYER_TILES: ReadonlyArray<{ id: string; label: Key }> = [
  { id: "tb-guide", label: "tbGuide" },
  { id: "tb-list", label: "tbChannels" },
  { id: "tb-history", label: "tbHistory" },
  { id: "tb-prev", label: "tbPrevChannel" },
  { id: "tb-fav", label: "tbFavorite" },
  { id: "tb-rec", label: "tbRecord" },
  { id: "tb-audio", label: "pfAudio" },
  { id: "tb-subs", label: "pfSubtitles" },
  { id: "tb-about", label: "sa_settings_live_key_action_describe" },
  { id: "tb-settings", label: "navSettings" },
  { id: "tb-mini", label: "tbMini" },
  { id: "tb-mv", label: "tbMultiview" },
  { id: "tb-sleep", label: "tbSleep" },
  { id: "tb-full", label: "fullScreen" },
  { id: "tb-aspect", label: "tbAspect" },
];

const KNOWN = PLAYER_TILES.map((x) => x.id);

/** The saved order, cleaned: only known buttons, once each, the ones it does not mention after them in the default order. */
export function fullOrder(order: readonly string[]): string[] {
  const seen = new Set<string>();
  const out: string[] = [];
  for (const id of order) if (KNOWN.includes(id) && !seen.has(id)) { seen.add(id); out.push(id); }
  for (const id of KNOWN) if (!seen.has(id)) out.push(id);
  return out;
}

/** The buttons that can be shown now, in the person's order, without the hidden ones. */
export function arrangeTiles<T extends { id: string }>(tiles: readonly T[], order: readonly string[], off: readonly string[]): T[] {
  const rank = fullOrder(order);
  const at = (id: string) => { const i = rank.indexOf(id); return i < 0 ? rank.length : i; };
  return tiles.map((x, i) => ({ x, i })).filter(({ x }) => !off.includes(x.id)).sort((a, b) => at(a.x.id) - at(b.x.id) || a.i - b.i).map(({ x }) => x);
}

/** The order after [id] moves one place up (-1) or down (1). */
export function moveTile(order: readonly string[], id: string, d: -1 | 1): string[] {
  const list = fullOrder(order), i = list.indexOf(id), j = i + d;
  if (i < 0 || j < 0 || j >= list.length) return list;
  [list[i], list[j]] = [list[j] as string, list[i] as string];
  return list;
}
