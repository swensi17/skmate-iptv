import { languageIdentity } from "@skmate/player";
import { t } from ".";

/** The languages sound comes in, in the order of the "languageNames" string: Android's list (TrackLanguages.kt) and ours. */
export const TRACK_LANGUAGES = [
  "ara", "ben", "bul", "ces", "dan", "deu", "ell", "eng", "est", "fas", "fin", "fra", "heb", "hin",
  "hrv", "hun", "ind", "ita", "jpn", "kor", "lav", "lit", "mal", "msa", "nld", "nor", "pol", "por",
  "ron", "rus", "slk", "slv", "spa", "srp", "swe", "tha", "tur", "ukr", "vie", "zho",
  "bos", "cat", "kur", "mkd", "pan", "sqi", "tam", "tel", "tgl", "urd",
  "aze", "bel", "eus", "hye", "kat", "kaz", "kir", "mon", "tat", "tgk", "tuk", "uzb",
] as const;

/**
 * A language in the words of the app. Its own table and not the browser's: Intl.DisplayNames came with Chromium 81, and
 * every LG before webOS 22 showed "RUS". One that is not in the table is asked of the browser, else its code stands.
 */
export function languageName(code: string): string {
  const c = code.trim();
  if (!c) return "";
  const own = t("languageNames").split("|")[(TRACK_LANGUAGES as readonly string[]).indexOf(languageIdentity(c))];
  if (own) return own;
  const Names = (Intl as unknown as { DisplayNames?: new (l: string[], o: { type: string }) => { of(c: string): string | undefined } }).DisplayNames;
  if (Names) {
    try { const n = new Names([document.documentElement.lang || "en"], { type: "language" }).of(c); if (n && n.toLowerCase() !== c.toLowerCase()) return n.charAt(0).toUpperCase() + n.slice(1); } catch { /* not a tag it knows */ }
  }
  return c.toUpperCase();
}

/** Every language by its name, for the setting. */
export const languageChoices = (): Array<{ code: string; name: string }> =>
  TRACK_LANGUAGES.map((code) => ({ code, name: languageName(code) })).sort((a, b) => a.name.localeCompare(b.name));
