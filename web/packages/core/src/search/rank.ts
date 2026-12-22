import { words } from "./text";

export const Rank = { EXACT: 0, PREFIX: 1, WORD_PREFIX: 2, SUBSTRING: 3, FUZZY: 4, OTHER: 5 } as const;
export const FUZZY_MIN_WORD = 4;

/** Typos allowed in a word of a given length: one from four letters, two from eight. */
export function allowedEdits(len: number): number {
  return len >= 8 ? 2 : len >= FUZZY_MIN_WORD ? 1 : 0;
}

// The three rows of the distance table, kept between calls: a search asks for it tens of thousands of times in a row, and
// three new arrays each time kept a TV busy clearing them away.
let rowA: number[] = [], rowB: number[] = [], rowC: number[] = [];

/** Edit distance counting a swap of two neighbours as one edit, cut off at max + 1. */
export function damerauLevenshtein(a: string, b: string, max = Number.MAX_SAFE_INTEGER): number {
  if (a === b) return 0;
  if (Math.abs(a.length - b.length) > max) return max + 1;
  if (a.length === 0) return b.length;
  if (b.length === 0) return a.length;
  let prevPrev = rowA, prev = rowB, cur = rowC;
  for (let j = 0; j <= b.length; j++) prev[j] = j;
  for (let i = 1; i <= a.length; i++) {
    cur[0] = i;
    let rowMin = i;
    for (let j = 1; j <= b.length; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      let d = Math.min((prev[j] as number) + 1, (cur[j - 1] as number) + 1, (prev[j - 1] as number) + cost);
      if (i > 1 && j > 1 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1]) {
        d = Math.min(d, (prevPrev[j - 2] as number) + 1);
      }
      cur[j] = d;
      if (d < rowMin) rowMin = d;
    }
    if (rowMin > max) return max + 1;
    const t = prevPrev;
    prevPrev = prev;
    prev = cur;
    cur = t;
  }
  return prev[b.length] as number;
}

function prefixDistance(q: string, w: string, max: number): number {
  if (w.length <= q.length) return max + 1;
  return damerauLevenshtein(q, w.slice(0, Math.min(w.length, q.length + max)), max);
}

function allWordsPrefix(nameWords: string[], qs: readonly string[]): boolean {
  return qs.length > 1 && qs.every((q) => nameWords.some((w) => w.startsWith(q)));
}

/**
 * Word endings dropped before a query word is compared (longest first): Russian, Ukrainian and Belarusian case and
 * number endings, and the plural and gender endings of the Latin-script languages, so "футбола", "новостей",
 * "movies" and "noticias" find "Футбол", "Новости", "Movie" and "Noticia". Only from a word of five letters, and the
 * stem left is at least four, so short words are compared whole.
 */
const ENDINGS = [
  "иями", "ями", "ами", "ого", "его", "ому", "ему", "ыми", "ими", "ией", "иях",
  "ов", "ев", "ей", "ой", "ий", "ый", "ая", "яя", "ое", "ее", "ые", "ие", "ам", "ям", "ах", "ях", "ом", "ем", "ую", "юю", "ію", "ів", "ям",
  "а", "я", "ы", "и", "у", "ю", "е", "о", "і", "ї", "ь",
  "ies", "es", "s", "en", "er", "e", "a", "o",
];

/** [w] without its ending, or [w] itself when nothing is to be dropped. */
export function stem(w: string): string {
  if (w.length < 5) return w;
  for (const e of ENDINGS) {
    if (w.length - e.length >= 4 && w.endsWith(e)) return w.slice(0, -e.length);
  }
  return w;
}

function allWordsFuzzy(nameWords: string[], v: Asked): boolean {
  if (v.words.length === 0) return false;
  return v.words.every((q, i) => {
    const max = allowedEdits(q.length);
    const base = v.stems[i] as string;
    return nameWords.some(
      (w) => w.startsWith(q) || (base !== q && w.startsWith(base))
        || (max > 0 && (damerauLevenshtein(q, w, max) <= max || prefixDistance(q, w, max) <= max)),
    );
  });
}

/** A spelling of the query with its words and their stems, worked out once for the thousands of names it is held against. */
interface Asked { text: string; words: string[]; stems: string[] }
let askedOf: readonly string[] | null = null;
let asked: Asked[] = [];
function askedFor(variants: readonly string[]): Asked[] {
  if (variants !== askedOf || variants.length !== asked.length) {
    asked = variants.map((text) => { const ws = words(text); return { text, words: ws, stems: ws.map(stem) }; });
    askedOf = variants;
  }
  return asked;
}

/** How well a name answers the typed text: the smaller the better, null when it does not at all. */
export function score(normalizedName: string, variants: readonly string[], nameWords: string[] = words(normalizedName)): number | null {
  let best: number | null = null;
  for (const a of askedFor(variants)) {
    const v = a.text;
    let s: number | null;
    if (normalizedName === v) s = Rank.EXACT;
    else if (normalizedName.startsWith(v)) s = Rank.PREFIX;
    else if (nameWords.some((w) => w.startsWith(v))) s = Rank.WORD_PREFIX;
    else if (normalizedName.includes(v)) s = Rank.SUBSTRING;
    else if (allWordsPrefix(nameWords, a.words)) s = Rank.WORD_PREFIX;
    else if (allWordsFuzzy(nameWords, a)) s = Rank.FUZZY;
    else s = null;
    if (s !== null && (best === null || s < best)) best = s;
    if (best === Rank.EXACT) break;
  }
  return best;
}
