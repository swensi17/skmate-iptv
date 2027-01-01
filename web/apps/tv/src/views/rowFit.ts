import { OLD_TV } from "../platform/oldTv";
import { TEXT_BASE } from "../state/look";

/** The scale the row's two text lines are really drawn at for the chosen text size. */
export const textScale = (fontSize: number): number => Math.max(60, Math.min(140, fontSize)) / 100 * (OLD_TV ? 1 : TEXT_BASE);

/** The height a row needs for the name, the programme and its bar: they must never run into the next row. */
export const rowNeed = (k: number): number => Math.ceil(59 * k + 18);

/** A row of a list with its own count of rows: its text shrinks to what the row holds. */
export const textFit = (pitch: number, k: number): number => (pitch - 18) / (59 * k);

/**
 * The same where every size in a row is a plain one (the list over the picture, and all lists of the light build, which has
 * no CSS variables): the whole row drawn at [zoom]. [tight]: too low for the programme, the name alone stays.
 */
export function rowZoom(pitch: number, k: number): { zoom: number; tight: boolean } {
  const tight = pitch < 92 * 0.7;
  const need = tight ? Math.max(70, 26 * 1.3 * k + 8) : Math.max(92, rowNeed(k));
  return { zoom: Math.floor(Math.min(1.2, pitch / need) * 1000) / 1000, tight };
}

/** The size of the number and the archive days in a row that may not grow: past the usual size they grow no more than its name does. */
export const markScale = (k: number, line: number, row: number): number =>
  k <= TEXT_BASE ? k : Math.min(k, Math.max(TEXT_BASE, k * line / Math.min(1, row)));

/** The text of a channel tile [height] high whose picture is drawn at [scale]: the chosen size, or as much of it as the tile holds. */
export const tileText = (height: number, scale: number, fontSize: number): number =>
  Math.min(Math.max(60, Math.min(140, fontSize)) / 100, Math.max(0.6, (height - 22 - 94 * scale) / (43.3 * scale)));

/** Lines of the name and of the programme in that tile, [text] being [tileText]: the name first, each up to two, only whole lines. [mark]: the playlist's name stands under them. */
export function tileLines(height: number, scale: number, text: number, mark = false): { name: 1 | 2; prog: 1 | 2 } {
  const room = height - 23 - (94 + (mark ? 20.5 : 0)) * scale, name = 21.6 * scale * text, prog = 20.8 * scale * text;
  const two = room >= 2 * name + prog + 2;
  return { name: two ? 2 : 1, prog: two && room >= 2 * name + 2 * prog + 2 ? 2 : 1 };
}
