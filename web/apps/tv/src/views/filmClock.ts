import { hms } from "./PlayerChrome";

/** 1:05:09 or 5:09. Apart from the film player, so that a page showing a time does not bring the player with it. */
export function clockOf(ms: number): string {
  return hms(ms);
}
