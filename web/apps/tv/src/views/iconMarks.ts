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
  gear: "GEAR", tv: "LIVE_TV", pause_fill: "PAUSE",
};

/** The heart of a favourite: the same outline closed and filled whole. */
const HEART = [{ d: `${SET_ICONS.FAVORITE?.[0]?.d ?? ""}C3.85 14.83 5.16 15.88 6.524 17Z`, full: 1, line: 1.5 }];

export function solarMark(name: string) {
  if (name === "favorite_fill") return HEART;
  return SET_ICONS[SAME_AS[name] ?? name.toUpperCase()];
}

export function installIconMarks(): void {
  setIconMarks(solarMark);
}
