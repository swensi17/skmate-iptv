/**
 * What was found out about the animations here: they dropped frames (packages/ui motion.ts), so they are off from the
 * first frame of every start after. Kept on the device beside the settings, for the engine it was found on: a TV whose
 * software was renewed is asked again. The viewer's own choice in Settings is above it.
 */
export const ROUGH_KEY = "skmate.motionRough";

const engine = (ua: string): string => /(Chrome|Firefox|Version)\/\d+/.exec(ua)?.[0] ?? "?";
const here = (): string => (typeof navigator === "undefined" ? "" : navigator.userAgent);

export function motionRough(ua: string = here()): boolean {
  try { return localStorage.getItem(ROUGH_KEY) === engine(ua); } catch { return false; }
}
export function rememberRough(ua: string = here()): void {
  try { localStorage.setItem(ROUGH_KEY, engine(ua)); } catch { /* found out again next time */ }
}
/** The viewer asked to follow the device again: it is looked at anew. */
export function forgetRough(): void {
  try { localStorage.removeItem(ROUGH_KEY); } catch { /* nothing was kept */ }
}
