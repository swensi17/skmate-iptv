const APOSTROPHES = "'’‘ʻʼ`´";
const BREVE = "̆";

function isLetterOrDigit(ch: string): boolean {
  return ch.toLowerCase() !== ch.toUpperCase() || (ch >= "0" && ch <= "9");
}

function isMark(ch: string): boolean {
  const c = ch.charCodeAt(0);
  return (c >= 0x0300 && c <= 0x036f) || (c >= 0x1ab0 && c <= 0x1aff) || (c >= 0x20d0 && c <= 0x20ff);
}

/** Only ASCII and the basic Cyrillic а-я (й included: its decomposition is put back together below): nothing to decompose. */
const PLAIN = /^[\u0000-\u007f\u0430-\u044f]*$/;

/** Lower case, ё as е, no accents, no apostrophes, one space between words. */
export function normalize(s: string): string {
  const lower = s.toLowerCase().replace(/ё/g, "е");
  // The usual channel name (Latin, Russian, digits, a bracket or a dash): no accents to take off, so the character loop
  // below is only a slow way to say "keep letters and digits, apostrophes vanish, anything else is one space".
  // It is a measurable part of opening the player on a weak tablet (a copy index of the whole playlist uses it).
  if (PLAIN.test(lower)) return lower.replace(/['\x60]/g, "").replace(/[^a-z0-9\u0430-\u044f]+/g, " ").trim();
  const decomposed = lower.normalize("NFD");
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
      out += ch;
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
