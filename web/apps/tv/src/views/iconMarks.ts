import { setIconMarks } from "@skmate/ui";
import { SET_ICONS } from "./settingsIcons";

/**
 * The shared icons (packages/ui icons.ts names) drawn with the Solar marks of settingsIcons.ts, as the Android app's
 * OwnTVIcon draws every mark since 2.7.8: the same file, so the two apps cannot drift. A name is its mark in capitals
 * unless listed here; the two without a Solar mark (fullscreen_exit, stop) keep their older glyph.
 */
const SAME_AS: Record<string, string> = {
  settings: "GEAR", edit: "PENCIL", plus: "ADD", record: "REC", fast_forward: "FORWARD", fullscreen: "EXPAND",
  // The side menu's names (StageIcon).
  gear: "GEAR", tv: "LIVE_TV", favorite_fill: "FAVORITE", pause_fill: "PAUSE",
};

export function solarMark(name: string) {
  return SET_ICONS[SAME_AS[name] ?? name.toUpperCase()];
}

export function installIconMarks(): void {
  setIconMarks(solarMark);
}
