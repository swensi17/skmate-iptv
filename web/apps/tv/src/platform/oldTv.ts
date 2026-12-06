/** The package for the oldest Samsung TVs (Tizen 2.4, 2016): `vite build --mode old`. False everywhere else, tests too. */
export const OLD_TV: boolean = typeof __OLD_TV__ !== "undefined" && __OLD_TV__;

/**
 * The TV says it has no internet. The oldest engines report `navigator.onLine === false` on a working connection (it
 * stays false until the network changes once), so there the word is not believed: a failed channel is "no signal",
 * never a false "no internet".
 */
export const offlineNow = (): boolean => !OLD_TV && typeof navigator !== "undefined" && navigator.onLine === false;
