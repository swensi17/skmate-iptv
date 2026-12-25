/** Scripts written right to left or with joined letters (Hebrew, Arabic, the Indic ones, Thai, Georgian and up to Khmer). */
const JOINED = /[\u0590-\u1fff\ufb1d-\ufdff\ufe70-\ufeff]/;

/**
 * The parts of the clock's lines that roll in on their own: letters, or the whole line where a letter apart from its
 * neighbours loses its shape and its place (an Arabic date stood back to front, in single letters).
 */
export const rollPieces = (text: string): string[] => (JOINED.test(text) ? [text] : Array.from(text));
