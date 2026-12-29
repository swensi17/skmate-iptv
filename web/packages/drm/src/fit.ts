/**
 * Where everything stands, worked out from the window alone, so a test can go through every size. One rule for every
 * list: its height is a whole number of rows, and a window beside it ends on the same line; a card over the picture goes to its foot. Nothing is ever cut.
 */
export interface FitWants {
  /** The room inside the screen's safe edges, whole pixels. */
  w: number; h: number;
  /** The app's text size: 1 is the usual one. */
  text: number;
  /** Rows the viewer asked for. */
  lines: number;
  /** As many as that whatever the text size, while they fit: the number of the app's own settings. */
  exact?: boolean;
  window: boolean;
  side: "left" | "right";
  /** How large the window beside a list is: 0 the usual one, 1 and 2 larger (the app's own setting). */
  big?: number;
  /** One page over the whole room, nothing beside it. */
  wide?: boolean;
}
export interface Place { x: number; y: number; w: number; h: number }
export interface Fit {
  em: number;
  /** Higher than wide: the words stand under the list, not beside it. */
  tall: boolean;
  rows: number; row: number;
  list: Place; side: Place; box: Place | null;
  /** The dark column the list lies on, over a picture that stays whole; null where the whole screen is the list's. */
  column: Place | null;
  /** The room of the heading and of the line of keys. */
  across: { x: number; w: number };
  /** From the last row to the line of keys: the same wherever the list ends. */
  gap: number;
}

/**
 * Smaller letters are not read; low windows get fewer rows instead. An Android TV says 960x540 for its 1920x1080 and
 * must hold all 25 rows; a window lower or narrower than that is a phone in the hand, where a point is a point.
 */
const least = (w: number, h: number): { em: number; row: number } => (Math.min(w, h) < 500 ? { em: 13, row: 22 } : { em: 12, row: 19 });
const TEXT_MAX = 1.8, TEXT_MIN = 0.7;
/** The app's text size within reason: smaller letters give more rows, larger ones fewer. */
const sane = (text: number): number => Math.max(TEXT_MIN, Math.min(TEXT_MAX, text || 1));

export function emOf(w: number, h: number, text: number): number {
  const plain = Math.max(least(w, h).em, Math.min(h / 45, w / 26));
  return Math.max(least(w, h).em, Math.min(plain * sane(text), w / 22));
}

/** [foot]: the height of the line of keys, which may take two lines in a narrow window. */
export function fitAll(o: FitWants, foot: number): Fit {
  const em = emOf(o.w, o.h, o.text);
  const text = sane(o.text);
  const px = (n: number): number => Math.round(n * em);
  const tall = o.h > o.w;
  const low = least(o.w, o.h).row;
  const edge = px(0.8), top = px(2.35);
  const area = Math.max(low, o.h - top - foot - px(0.5));
  const inner = o.w - 2 * edge;
  const across = { x: edge, w: inner };
  const row1 = Math.max(low, Math.floor(1.58 * em));
  const count = (room: number): number => Math.max(1, Math.min(o.exact ? o.lines : Math.round(o.lines / text), Math.floor(room / row1)));
  if (o.wide) {
    const all = { x: edge, y: top, w: inner, h: area };
    return { em, tall, rows: 1, row: area, list: all, side: { x: edge, y: top + area, w: inner, h: 0 }, box: null, gap: px(0.2), column: null, across };
  }
  if (tall) {
    let y = top, box: Place | null = null;
    if (o.window) {
      const h = Math.min(Math.round((inner * 9) / 16), Math.round(area * 0.32)), w = Math.min(inner, Math.round((h * 16) / 9));
      box = { x: Math.round((o.w - w) / 2), y, w, h };
      y += h + px(0.5);
    }
    const words = Math.round(area * (o.window ? 0.24 : 0.32)), gap = px(0.6);
    const room = top + area - y - words - gap;
    const rows = count(room), row = Math.floor(room / rows);
    const sy = y + rows * row + gap;
    return { em, tall, rows, row, list: { x: edge, y, w: inner, h: rows * row }, side: { x: edge, y: sy, w: inner, h: top + area - sy }, box, gap: px(0.2), column: null, across };
  }
  const rows = count(area), row = Math.floor(area / rows), high = rows * row;
  const left = o.side === "left";
  if (!o.window) {
    // The picture stays in sight: the list has a column, the words a card at the picture's foot.
    const wide = Math.round(o.w * 0.56), cw = o.w - wide - 4 * edge, ch = Math.min(high, Math.max(Math.round(high * 0.5), px(9)));
    const x = left ? edge : o.w - wide - edge, sy = top + high - ch;
    return {
      em, tall, rows, row, list: { x, y: top, w: wide, h: high }, side: { x: left ? wide + 3 * edge : edge, y: sy, w: cw, h: o.h - edge - sy }, box: null, gap: px(0.2),
      column: { x: x - edge, y: 0, w: wide + 2 * edge, h: o.h }, across: { x, w: wide },
    };
  }
  const big = o.big === 1 || o.big === 2 ? o.big : 0;
  const lw = Math.round(o.w * (0.58 - 0.09 * big)), sw = Math.min(Math.round(o.w * (0.4 + 0.09 * big)), inner - lw - px(0.8));
  const sx = left ? o.w - edge - sw : edge;
  // The window gives way to the words under it where the screen is low.
  const h = Math.min(Math.round((sw * 9) / 16), Math.round(high * 0.6)), w = Math.min(sw, Math.round((h * 16) / 9));
  const box = { x: left ? o.w - edge - w : edge, y: top, w, h }, sy = top + h + px(0.4);
  return { em, tall, rows, row, list: { x: left ? edge : o.w - edge - lw, y: top, w: lw, h: high }, side: { x: sx, y: sy, w: sw, h: top + high - sy }, box, gap: px(0.2), column: null, across };
}
