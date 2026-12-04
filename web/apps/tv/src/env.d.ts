/// <reference types="vite/client" />

/** The web app's version, from package.json (set at build time). */
declare const __APP_VERSION__: string;
/** When this build was made, ms since 1970: a later build is an update. */
declare const __APP_BUILD__: number;
/** The package for the oldest Samsung TVs (Tizen 2.4): `vite build --mode old`. */
declare const __OLD_TV__: boolean;
/** SkMate's TMDB key, put in at build time (vite.config.ts tmdbKey); "" without one. */
declare const __SKMATE_TMDB_KEY__: string;
