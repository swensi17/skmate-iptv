/*
 * Colours that are read whatever accent, theme and focus colour are picked (#5534, #5543: yellow words on a yellow row,
 * light blue on a white one). The same rule as Android's Contrast.kt.
 */
type Rgb = [number, number, number];
const parts = (hex: string): Rgb => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as Rgb;
const hexOf = (c: readonly number[]): string => `#${c.map((v) => `0${Math.round(v).toString(16)}`.slice(-2)).join("")}`.toUpperCase();

/** WCAG relative luminance of a #rrggbb colour. */
export function luminance(hex: string): number {
  const [r, g, b] = parts(hex).map((x) => { const v = x / 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }) as Rgb;
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** The contrast ratio of two colours, 1 to 21. */
export function contrast(a: string, b: string): number {
  const x = luminance(a) + 0.05, y = luminance(b) + 0.05;
  return Math.max(x, y) / Math.min(x, y);
}

const STEPS = 20;
/** [colour] moved towards white or black only as far as it takes to be read on [ground]. */
export function legible(colour: string, ground: string, least = 4.5): string {
  const from = parts(colour), to = contrast("#000000", ground) >= contrast("#FFFFFF", ground) ? 0 : 255;
  for (let i = 0; i <= STEPS; i++) {
    const c = hexOf(from.map((v) => v + (to - v) * i / STEPS));
    if (contrast(c, ground) >= least) return c;
  }
  return to ? "#FFFFFF" : "#000000";
}

/** The ink for bold words on a plate of [colour]: white while it reads, dark on the lighter ones. */
export const inkOn = (colour: string): string => (contrast("#FFFFFF", colour) >= 3 ? "#FFFFFF" : "#16181D");
