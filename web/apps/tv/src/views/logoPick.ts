import type { Channel } from "@skmate/core";
import type { GuideData } from "@skmate/epg";
import type { LogoSource } from "../state/settings";

/**
 * The two places a channel's logo may come from, the one to try first in front (Settings › Channel logo source): the
 * playlist, or the guide when it is chosen (#4639). A logo the viewer gave the channel is always first.
 */
export function logosOf(c: Channel, data: Pick<GuideData, "logoOf">, source: LogoSource | undefined): [string | undefined, string | undefined] {
  const guide = data.logoOf(c.id);
  return source === "guide" && !c.ownLogo ? [guide, c.logo] : [c.logo, guide];
}

/** The logo to show where only one is tried. */
export function logoOf(c: Channel, data: Pick<GuideData, "logoOf">, source: LogoSource | undefined): string | undefined {
  const [first, second] = logosOf(c, data, source);
  return first ?? second;
}

/**
 * The logo a row tries now: [own] first (see logosOf), else [guide]; one that did not load is passed over for the next.
 * All of them failed: the last one tried (the row then shows its badge).
 */
export function pickLogo(own: string | undefined, guide: string | undefined, broken: readonly string[]): string | undefined {
  return [own, guide].find((u): u is string => !!u && !broken.includes(u)) ?? (own ?? guide);
}

/** The host of a logo address, never its login, port or path (it goes into a report): empty for anything not http(s). */
export function hostOfLogo(url: string): string {
  return /^https?:\/\/(?:[^/?#]*@)?([^/?#:@]+)/i.exec(url)?.[1] ?? "";
}
