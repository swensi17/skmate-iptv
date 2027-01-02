import type { Settings } from "./settings";

/*
 * The ways to see the channels and what is on them, in the order of the switch (Android ChannelsLook.kt): tiles, the
 * list, the list with the programme beside it, the grid by the hours. They are kept by the three settings older than
 * the switch, so what a viewer chose before is still chosen.
 */
export type Look = "tiles" | "list" | "columns" | "grid";
export const LOOKS: readonly Look[] = ["tiles", "list", "columns", "grid"];

type Kept = Pick<Settings, "liveOpensIn" | "threeColumns" | "channelView" | "channelLines">;

/** The looks offered here: three columns need a wide screen. */
export const looksFor = (narrow: boolean): readonly Look[] => (narrow ? LOOKS.filter((x) => x !== "columns") : LOOKS);

/** How the channels are drawn when they are not the grid. */
export const channelsLook = (s: Kept, narrow = false): Look => (s.threeColumns && !narrow ? "columns" : s.channelView === "tiles" ? "tiles" : "list");

export const lookOf = (s: Kept, narrow = false): Look => (s.liveOpensIn === "guide" ? "grid" : channelsLook(s, narrow));

/** [look] chosen. The grid leaves the channels as they were; out of the tiles the rows are again what they were, long or short. */
export function withLook<T extends Kept>(s: T, look: Look): T {
  if (look === "grid") return { ...s, liveOpensIn: "guide" };
  const tiles = s.channelView === "tiles";
  return {
    ...s, liveOpensIn: "list", threeColumns: look === "columns",
    ...(look === "tiles" ? (tiles ? {} : { channelView: "tiles", channelLines: s.channelView }) : tiles ? { channelView: s.channelLines } : {}),
  };
}
