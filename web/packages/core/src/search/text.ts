const APOSTROPHES = "'’‘ʻʼ`´";
const BREVE = "̆";

/**
 * Whether [ch] (one code point) is part of a word. Letters of scripts with case are told by their case; letters of
 * scripts without it (Arabic, Hebrew, Devanagari, Bengali, Malayalam, Chinese, Japanese, Korean, Thai…) by being
 * outside the punctuation and symbol blocks. No `\p{L}`: an old TV's engine (Chromium 53) cannot parse it.
 */
function isLetterOrDigit(ch: string): boolean {
  if (ch.toLowerCase() !== ch.toUpperCase() || (ch >= "0" && ch <= "9")) return true;
  const c = ch.codePointAt(0) as number;
  if (c < 0x0370) return c === 0xaa || c === 0xba || (c >= 0xc0 && c !== 0xd7 && c !== 0xf7); // Latin-1: ª º and the letters
  if (c >= 0x2000 && c <= 0x2bff) return false; // punctuation, symbols, arrows, shapes
  if (c >= 0x3000 && c <= 0x303f) return false; // CJK punctuation
  if ((c >= 0xfe30 && c <= 0xfe4f) || (c >= 0xff00 && c <= 0xff0f) || (c >= 0xff1a && c <= 0xff20) || (c >= 0xff3b && c <= 0xff40) || (c >= 0xff5b && c <= 0xff65)) return false;
  if (c >= 0x1f000 && c <= 0x1faff) return false; // emoji
  if (c === 0x060c || c === 0x061b || c === 0x061f || (c >= 0x066a && c <= 0x066d) || c === 0x06d4 || c === 0x0964 || c === 0x0965 || c === 0x05be || c === 0x05c3) return false;
  return true;
}

/** Digits of other scripts (Arabic-Indic, Persian, Devanagari, Bengali, Malayalam, full width) as 0-9. */
const DIGIT_ZEROS = [0x0660, 0x06f0, 0x0966, 0x09e6, 0x0d66, 0xff10];
function asciiDigit(ch: string): string {
  const c = ch.charCodeAt(0);
  for (const z of DIGIT_ZEROS) if (c >= z && c <= z + 9) return String(c - z);
  return ch;
}

/** Arabic letter forms a viewer types without telling apart: hamza-carrying alefs as alef, taa marbuta as haa, alef maqsura as yaa. */
const ARABIC: Record<string, string> = { "أ": "ا", "إ": "ا", "آ": "ا", "ٱ": "ا", "ة": "ه", "ى": "ي", "ؤ": "و", "ئ": "ي" };

/** Accents and vowel points: dropped, so "café" and "cafe", "جَزيرة" and "جزيرة" are one search. */
function isMark(ch: string): boolean {
  const c = ch.charCodeAt(0);
  return (c >= 0x0300 && c <= 0x036f) || (c >= 0x1ab0 && c <= 0x1aff) || (c >= 0x20d0 && c <= 0x20ff)
    || (c >= 0x064b && c <= 0x065f) || c === 0x0670 || c === 0x0640 // Arabic vowel marks and the tatweel stretch
    || (c >= 0x0591 && c <= 0x05bd) || c === 0x05bf || c === 0x05c1 || c === 0x05c2 || c === 0x05c4 || c === 0x05c5 || c === 0x05c7 // Hebrew points
    || c === 0x3099 || c === 0x309a; // Japanese voicing marks (が and か are one search)
}

/**
 * Text of plain ASCII and Russian letters (nearly every channel name and programme title), with the quotes and dashes a
 * guide writes: nothing in it is an accent or needs taking apart, so two replacements do what the loop below does.
 */
const PLAIN = /^[\u0000-\u007f\u0430-\u044f\u00a0\u00ab\u00bb\u2013\u2014\u201c-\u201e\u2026]*$/;
const PLAIN_APOSTROPHES = /['`]/g;
const PLAIN_GAPS = /[^0-9a-z\u0430-\u044f]+/g;

/** Lower case, ё as е, no accents, no apostrophes, digits of every script as 0-9, one space between words; any alphabet. */
export function normalize(s: string): string {
  const lower = s.toLowerCase().replace(/ё/g, "е");
  if (PLAIN.test(lower)) return lower.replace(PLAIN_APOSTROPHES, "").replace(PLAIN_GAPS, " ").trim();
  // NFKD: full-width Latin and digits, ligatures and circled numbers are read as their plain letters too.
  const decomposed = lower.normalize("NFKD");
  let out = "";
  let pendingSpace = false;
  for (const ch of decomposed) {
    if (isMark(ch)) {
      // NFD splits й into и + breve and ў into у + breve; those are letters of their own, not accents.
      if (ch === BREVE && out.length > 0) {
        const last = out[out.length - 1];
        if (last === "и") out = out.slice(0, -1) + "й";
        else if (last === "у") out = out.slice(0, -1) + "ў";
      }
      continue;
    }
    if (APOSTROPHES.includes(ch)) continue;
    if (isLetterOrDigit(ch)) {
      if (pendingSpace && out.length > 0) out += " ";
      pendingSpace = false;
      out += ARABIC[ch] ?? asciiDigit(ch);
    } else {
      pendingSpace = true;
    }
  }
  return out;
}

/** The words of a normalized string. */
export function words(normalized: string): string[] {
  return normalized === "" ? [] : normalized.split(" ");
}
