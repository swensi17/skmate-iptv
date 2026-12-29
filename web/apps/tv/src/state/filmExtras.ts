import { OLD_TV } from "../platform/oldTv";
import { desktop } from "./desktop";

/*
 * What films and series have beyond a TV's old engine: the collections over the categories and the trailer behind a
 * film's page. The light build has neither, nor do Lite (screens of its own) and a phone (its page is another one).
 */

const phone = (): boolean => typeof document !== "undefined" && document.documentElement.dataset.layout === "compact";

/** Rows of films by what they are, over the categories (state/collections.ts). */
export const picksHere = (): boolean => !phone() && (desktop() !== null || !OLD_TV);

/** The first engine that keeps up with YouTube's player behind a page. */
const TRAILER_ENGINE = 79;
/**
 * The trailer plays where YouTube lets it: its player asks for the address of the page it stands in, and an installed
 * package (file:// on LG and Samsung) has none, so it answers with error 153 there. The site, MSX and a TV's browser do.
 */
export function trailerPlays(at: { protocol: string; ua: string; old: boolean }): boolean {
  if (at.old || !/^https?:$/.test(at.protocol)) return false;
  const chrome = /Chrome\/(\d+)/.exec(at.ua);
  return chrome ? Number(chrome[1]) >= TRAILER_ENGINE : !/web0s|webos|tizen/i.test(at.ua);
}
export const trailerHere = (): boolean => desktop() !== null
  || (typeof location !== "undefined" && !phone() && trailerPlays({ protocol: location.protocol, ua: navigator.userAgent, old: OLD_TV }));

/** The app's own page that holds YouTube's player for an installed package: with an address, as YouTube asks. */
export const TRAILER_PAGE = "https://skmate.uz/trailer/";
/** The page has an address of its own, so YouTube's player stands in it directly. */
export const trailerDirect = (): boolean => desktop() !== null || (typeof location !== "undefined" && /^https?:$/.test(location.protocol));
/** The Trailer button of a film's page: everywhere but on an engine YouTube's player no longer runs in. */
export const trailerButton = (): boolean => desktop() !== null
  || (typeof navigator !== "undefined" && trailerPlays({ protocol: "https:", ua: navigator.userAgent, old: OLD_TV }));
