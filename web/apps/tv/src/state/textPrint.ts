/** What is remembered of a text instead of the text itself: megabytes of a playlist stayed in memory only to be compared. */
export interface TextPrint { long: number; hash: number }

const SEED = 0x811c9dc5;
const walk = (text: string, from: number, to: number, seed: number): number => {
  let h = seed;
  for (let i = from; i < to; i++) h = Math.imul(h ^ text.charCodeAt(i), 0x01000193);
  return h;
};
/** So much is read at once: a few milliseconds on an old TV. */
const PIECE = 200_000;

/** The print of [text], read in pieces with the keys let in between them. */
export async function printOf(text: string): Promise<TextPrint> {
  let h = SEED;
  for (let at = 0; at < text.length; at += PIECE) {
    if (at > 0) await new Promise<void>((r) => { setTimeout(r, 0); });
    h = walk(text, at, Math.min(text.length, at + PIECE), h);
  }
  return { long: text.length, hash: h };
}
/** Whether [was] is of this very text; it is read through only when it is as long. */
export const samePrint = (was: TextPrint, text: string): boolean => was.long === text.length && walk(text, 0, text.length, SEED) === was.hash;
