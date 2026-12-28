/** The posters of Films and Series on a phone or tablet: how many to a row, and how tall a poster and a row are. */
export interface PosterGrid { perRow: number; posterH: number; rowH: number }

/** The gap between two cards; the same as in screens.css (compact .poster-row). */
export const POSTER_GAP = 10;
/** The narrowest card: three to a row on a phone held upright. */
const MIN_CARD = 104;

/** [width]: of the list, its side margins left out. [fs]: the font size setting, the text under a poster grows by it. */
export function posterGrid(width: number, fs: number): PosterGrid {
  const perRow = Math.max(2, Math.min(8, Math.floor((width + POSTER_GAP) / (MIN_CARD + POSTER_GAP))));
  const posterH = Math.floor(((width - (perRow - 1) * POSTER_GAP) / perRow) * 1.5);
  // Two lines of the name (14 px) and one of the rating (13 px), the space over them and under the row.
  const text = Math.ceil((2 * 14 * 1.25 + 13 * 1.3) * fs);
  return { perRow, posterH, rowH: posterH + text + 22 };
}

/** A phone: whole rows only where little is left over; a wide gap between posters looks broken, a cut row says there is more. */
export function phoneRows(rowH: number, height: number): number {
  const whole = wholeRows(rowH, height);
  return whole - rowH <= 24 ? whole : rowH;
}

/** A row's height so that the list of [height] holds whole rows only: what is left over goes between them. */
export const wholeRows = (rowH: number, height: number): number => (height > rowH ? Math.floor(height / Math.floor(height / rowH)) : rowH);
