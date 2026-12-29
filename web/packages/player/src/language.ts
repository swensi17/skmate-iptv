/*
 * The language of a track, however a stream writes it: ISO 639-1, 639-2 (both forms), a tag with a region, or only a
 * word in the track's name ("Русский", "Rus", "[English]").
 */

/** ISO 639-2/B ("bibliographic") codes and their 639-2/T forms: broadcast tracks often carry `ger`, `fre`. */
const B_TO_T: Record<string, string> = {
  alb: "sqi", arm: "hye", baq: "eus", bur: "mya", chi: "zho", cze: "ces", dut: "nld", fre: "fra", geo: "kat", ger: "deu",
  gre: "ell", ice: "isl", mac: "mkd", mao: "mri", may: "msa", per: "fas", rum: "ron", slo: "slk", tib: "bod", wel: "cym",
  // Old codes and members of one language that broadcasts still write: the viewer hears no other language.
  scc: "srp", scr: "hrv", mol: "ron", cmn: "zho", arb: "ara", uzn: "uzb", fil: "tgl", pes: "fas", nob: "nor", nno: "nor",
};

/** ISO 639-1 → 639-2/T, what Java's `Locale.isO3Language` gives Android for the two-letter tags. */
const ONE_TO_THREE: Record<string, string> = {
  af: "afr", am: "amh", ar: "ara", az: "aze", be: "bel", bg: "bul", bn: "ben", bo: "bod", bs: "bos", ca: "cat", cs: "ces",
  cy: "cym", da: "dan", de: "deu", el: "ell", en: "eng", es: "spa", et: "est", eu: "eus", fa: "fas", fi: "fin", fr: "fra",
  ga: "gle", gl: "glg", gu: "guj", he: "heb", iw: "heb", hi: "hin", hr: "hrv", hu: "hun", hy: "hye", id: "ind", in: "ind",
  is: "isl", it: "ita", ja: "jpn", ka: "kat", kk: "kaz", km: "khm", kn: "kan", ko: "kor", ku: "kur", ky: "kir", la: "lat",
  lo: "lao", lt: "lit", lv: "lav", mk: "mkd", ml: "mal", mn: "mon", mr: "mar", ms: "msa", my: "mya", nb: "nor", ne: "nep",
  nl: "nld", nn: "nor", no: "nor", pa: "pan", pl: "pol", ps: "pus", pt: "por", ro: "ron", ru: "rus", si: "sin", sk: "slk",
  sl: "slv", so: "som", sq: "sqi", sr: "srp", sv: "swe", sw: "swa", ta: "tam", te: "tel", tg: "tgk", th: "tha", tk: "tuk",
  tl: "tgl", tr: "tur", uk: "ukr", ur: "urd", uz: "uzb", vi: "vie", yi: "yid", zh: "zho", zu: "zul",
};

/** What [table] says of [key]; a name of the object's own ("constructor") is not a language. */
const told = (table: Record<string, string>, key: string): string | undefined => (Object.prototype.hasOwnProperty.call(table, key) ? table[key] : undefined);

/** One spelling per language: "en", "eng", "en-US" → "eng"; "ger", "de" → "deu". Unknown codes stay as they are. */
export function languageIdentity(code: string): string {
  const raw = code.trim().replace(/_/g, "-").toLowerCase();
  const base = raw.split("-")[0] ?? "";
  return told(B_TO_T, base) ?? told(ONE_TO_THREE, base) ?? base;
}

/** A language as a stream tells it, "" for the ways of saying "not known". */
export function saidLanguage(lang: string | null | undefined): string {
  const l = (lang ?? "").trim();
  return /^(und|undefined|unknown|unk|mis|mul|zxx|qa[a-t]|none|notset|\(?null\)?)$/i.test(l) ? "" : l;
}

/** The languages by the words tracks are named with: in itself, in English and in Russian, whole and cut short. */
const WORDS: Record<string, string> = {
  rus: "русский русская русское рус russian rus russkiy", eng: "english eng английский английская англ анг", ukr: "українська український украинский украинская укр ukrainian ukr",
  uzb: "oʻzbekcha o'zbekcha o‘zbekcha ozbekcha oʻzbek o'zbek o‘zbek узбекский узбекская узб uzbek uzb ўзбекча ўзбек", tgk: "тоҷикӣ точики таджикский таджикская тадж tajik tgk",
  kaz: "қазақша қазақ казахский казахская каз kazakh kaz", kir: "кыргызча киргизский киргизская кирг kyrgyz kirghiz", deu: "deutsch german немецкий немецкая нем ger deu",
  fra: "français francais french французский французская фр франц fre fra", spa: "español espanol spanish castellano испанский испанская исп spa", ita: "italiano italian итальянский итальянская итал ita",
  por: "português portugues portuguese португальский португальская порт por", nld: "nederlands dutch нидерландский голландский", swe: "svenska swedish шведский", dan: "dansk danish датский",
  nor: "norsk norwegian норвежский", pol: "polski polish польский польская польск pol", ces: "čeština cesky český czech чешский чешская", hun: "magyar hungarian венгерский",
  tur: "türkçe turkce turkish турецкий турецкая тур tur", eus: "euskara basque баскский", ara: "arabic арабский арабская", hin: "hindi хинди", ben: "bengali bangla бенгальский", mal: "malayalam малаялам",
  jpn: "japanese японский японская яп jpn", kor: "korean корейский корейская кор", zho: "chinese mandarin китайский китайская",
  bel: "беларуская белорусский белорусская бел belarusian", hye: "armenian армянский", kat: "georgian грузинский", aze: "azərbaycan azerbaijani азербайджанский аз", heb: "hebrew иврит", ron: "română romanian румынский молдавский",
  bul: "български bulgarian болгарский", srp: "српски srpski serbian сербский", ell: "greek греческий", fin: "suomi finnish финский", est: "eesti estonian эстонский", lav: "latviešu latvian латышский", lit: "lietuvių lithuanian литовский",
  tuk: "türkmençe turkmen туркменский", tat: "татарча татарский tatar", fas: "persian farsi персидский",
};
/** Scripts written with no spaces to cut at: looked for as they stand. */
const SIGNS: ReadonlyArray<[string, string]> = [["العربية", "ara"], ["हिन्दी", "hin"], ["हिंदी", "hin"], ["বাংলা", "ben"], ["മലയാളം", "mal"], ["日本語", "jpn"], ["한국어", "kor"], ["中文", "zho"], ["国语", "zho"], ["國語", "zho"], ["普通话", "zho"], ["עברית", "heb"], ["ქართული", "kat"], ["Հայերեն", "hye"]];
let byWord: Record<string, string> | null = null;
function languageOfWord(word: string): string {
  if (!byWord) {
    byWord = {};
    for (const id of Object.keys(WORDS)) for (const w of (WORDS[id] as string).split(" ")) byWord[w] = id;
  }
  return told(byWord, word) ?? "";
}

const CUTS = /[\s\d.,;:()[\]{}|/\\_+\-–—•·"«»]+/;
/** Two and three letters are a word of some language as well ("de", "may"): a code only when nothing else is said. */
const isCode = (w: string): boolean => !!told(ONE_TO_THREE, w) || !!told(B_TO_T, w) || Object.keys(ONE_TO_THREE).some((k) => ONE_TO_THREE[k] === w);

/** The language a track's name speaks of ("Русский (дубляж)", "Track 2 - [English]", "RU"), "" when it names none. */
export function languageInName(name: string | null | undefined): string {
  const text = (name ?? "").trim();
  if (!text) return "";
  const words = text.toLowerCase().split(CUTS).filter((w) => w !== "");
  for (const w of words) { const id = languageOfWord(w); if (id) return id; }
  for (const [sign, id] of SIGNS) if (text.indexOf(sign) >= 0) return id;
  const first = words[0] ?? "";
  // "ru-RU", "en": the code with its region and nothing more.
  return words.length > 0 && words.length <= 2 && isCode(first) && (words.length === 1 || (words[1] as string).length === 2) ? languageIdentity(first) : "";
}

const NOISE = /^(?:track|audio|sound|stream|дорожка|аудио|аудиодорожка|звук)$/;
/** What a program that wrote the film calls its sound, when nobody named it. */
const WRITER = /(?:sound|audio)[\s\w]*handler|^core media audio$/i;
/** The name says the language (or a number) and nothing more: beside the language in words it is not worth showing. */
export function onlyLanguage(name: string): boolean {
  if (WRITER.test(name)) return true;
  return name.toLowerCase().split(CUTS).every((w) => w === "" || NOISE.test(w) || languageOfWord(w) !== "" || isCode(w)) || SIGNS.some(([sign]) => name.trim() === sign);
}

/** One spelling of the language of a track: what it is tagged with, else what its name says, else "". */
export function trackLanguage(x: { lang: string; label: string }): string {
  const said = saidLanguage(x.lang);
  if (!said) return languageInName(x.label);
  const id = languageIdentity(said);
  // Some streams write the word in the place of the code.
  return id.length > 3 || /[^a-z]/.test(id) ? languageInName(said) || id : id;
}
