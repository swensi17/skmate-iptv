/** The package for the oldest Samsung TVs (Tizen 2.4, 2016): `vite build --mode old`. False everywhere else, tests too. */
export const OLD_TV: boolean = typeof __OLD_TV__ !== "undefined" && __OLD_TV__;
