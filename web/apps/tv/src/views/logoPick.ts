import type { Channel } from "@skmate/core";
import type { GuideData } from "@skmate/epg";
import { GUIDE_LOGO, pictures, type Pictures } from "../state/logoPictures";
import type { LogoSource } from "../state/settings";

type Two = [string | undefined, string | undefined];

/**
 * The two logos a channel tries, the first in front. What the viewer chose for the channel by hand (an address, a
 * picture, the guide's logo) goes before everything; then the picture of the folder of logos; then the playlist, or the
 * guide when it is chosen in Settings › Channel logo source (#4639). A picture still being read: nothing yet, or the
 * playlist's would be loaded for a moment and thrown away.
 */
export function logosOf(c: Channel, data: Pick<GuideData, "logoOf">, source: LogoSource | undefined, from: Pictures = pictures): Two {
  const guide = data.logoOf(c.id);
  if (c.ownLogo) return [c.logo, guide];
  if (c.logoPick === GUIDE_LOGO && guide) return [guide, c.logo];
  const usual: Two = source === "guide" ? [guide, c.logo] : [c.logo, guide];
  // A picture that is not on this device (the settings came from another one) leaves the channel its usual logo.
  let own = c.logoPick && c.logoPick !== GUIDE_LOGO ? from.mine(c.logoPick) : null;
  if (own === null) own = from.folder(c);
  if (own === undefined) return [undefined, undefined];
  return own === null ? usual : [own, usual[0] ?? usual[1]];
}

/** The logo to show where only one is tried. */
export function logoOf(c: Channel, data: Pick<GuideData, "logoOf">, source: LogoSource | undefined, from: Pictures = pictures): string | undefined {
  const [first, second] = logosOf(c, data, source, from);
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
