/**
 * Settings › preview window: usual, large, very large. One set of numbers for every screen a preview stands on (#5787,
 * #5792: only the plain channels list knew the setting; the list over the player, which is what opens from a playing
 * channel, three columns, the guide, the search and the Lite design kept the usual window). Stage px, 16:9.
 * The styles that lay out what is beside the window go by the class `pv-1` / `pv-2` (home.css, player.css, guide.css,
 * screens.css); a test holds them to these.
 */
export type PreviewSize = 0 | 1 | 2;
/** The setting as kept, whatever an old backup says. */
export const previewSizeOf = (s: { previewSize?: number } | undefined): PreviewSize => (s?.previewSize === 1 || s?.previewSize === 2 ? s.previewSize : 0);
/** ` pv-1`, ` pv-2`, or nothing for the usual size. */
export const previewClass = (size: PreviewSize): string => (size ? ` pv-${size}` : "");

export interface Window { x: number; w: number }
/** The channels screen and the list over the player. */
export const HOME_WINDOW: readonly [Window, Window, Window] = [{ x: 882, w: 820.8 }, { x: 666.8, w: 1036 }, { x: 493, w: 1209.8 }];
/** The picture of the player's three columns: right of the programme. */
export const COLS_WINDOW_W: readonly [number, number, number] = [560, 680, 820];
/** The guide's picture; the grid under it starts lower by what the picture has grown. */
export const GUIDE_WINDOW_H: readonly [number, number, number] = [360, 432, 504];

/** Tiles across a list made narrower by a larger window: as wide as before, two at least. */
export const tilesAcross = (usual: number, size: PreviewSize): number => (size === 0 ? usual : Math.max(2, Math.round(usual * ((HOME_WINDOW[size].x - 55.8) / 826.2))));
