import type { Settings } from "../state/settings";
import { kinoWords } from "./kinoWords";

/** What is skipped in videos, as the settings and the player offer it: one list, one setting. */
export function skipChoices(): Array<{ v: Settings["skipParts"]; name: string; note?: string }> {
  const W = kinoWords() as Record<string, string>, say = (k: string) => W[k] as string;
  return [
    { v: "auto", name: say("skipAuto") }, { v: "ads", name: say("skipAds") }, { v: "intros", name: say("skipIntros") },
    { v: "ask", name: say("skipAsk") }, { v: "off", name: say("skipOff"), note: say("skipFrom") },
  ];
}
