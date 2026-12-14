import { OLD_TV } from "../platform/oldTv";
import { TEXT_BASE } from "../state/look";

/** The scale the row's two text lines are really drawn at for the chosen text size. */
export const textScale = (fontSize: number): number => Math.max(60, Math.min(140, fontSize)) / 100 * (OLD_TV ? 1 : TEXT_BASE);

/** The height a row needs for the name, the programme and its bar: they must never run into the next row. */
export const rowNeed = (k: number): number => Math.ceil(59 * k + 18);

/** A row of a list with its own count of rows: its text shrinks to what the row holds. */
export const textFit = (pitch: number, k: number): number => (pitch - 18) / (59 * k);
