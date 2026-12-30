import type { RemoteKey } from "../platform";

/** The two buttons over an ad or an intro, by their focus names. */
export const SKIP = "vod-skip", WATCH = "vod-watch";
export type SkipPress = "leave" | "watch" | "to-leave" | "to-watch" | "controls" | "nothing" | null;

/**
 * What a key does while the buttons stand: OK presses the one the remote is on and never stops the film, ◀ ▶ go between
 * them, ▼ goes to the controls, Back lets the part play. [at]: where the remote is, null: on neither. [shown]: the
 * controls are up. [winding]: a held arrow that wound the film before the buttons came goes on winding. Null: not theirs.
 */
export function skipPress(k: RemoteKey | null, back: boolean, at: string | null, shown: boolean, repeat: boolean, winding: boolean): SkipPress {
  if (back) return "watch";
  if (at === null && shown) return null; // the remote is in the controls
  if (k === "ok") return repeat ? "nothing" : at === WATCH ? "watch" : "leave";
  if (k === "left" || k === "right") return repeat && winding ? null : k === "left" ? "to-leave" : "to-watch";
  if (k === "down") return repeat ? "nothing" : "controls";
  return k === "up" ? "nothing" : null;
}
