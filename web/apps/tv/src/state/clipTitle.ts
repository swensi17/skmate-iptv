/*
 * A channel writes everything into a title: "240 минут лучших миссий Черепашек-ниндзя 💥 Часть 3 | TMNT (2012) | Nickelodeon
 * Cyrillic". Here is left what a viewer calls the video by: "240 минут лучших миссий Черепашек-ниндзя, часть 3".
 */
const ROOM = 64;
/** Pictures, their joins and arrows. Written as pairs: old TVs do not know the "u" mark of expressions. */
const PICTURE = /(?:[\uD83C-\uD83E][\uDC00-\uDFFF]|[\u2190-\u21FF\u2300-\u27BF\u2B00-\u2BFF\u3030\u303D\u3297\u3299]|[\u200D\uFE0E\uFE0F\u20E3])+/g;
const BRACKETS = /\s*[([](?:[^)\]]*(?:lyrics?|official|video|audio|visuali[sz]er|короткометражка|премьера|новая серия!?|новинка|full hd|hd|4k|сборник|интеллектуальная игра)[^)\]]*)[)\]]/gi;
const NUMBERED = /^(?:сер(?:ия|ии)\s*\d+(?:\s*[-–—]\s*\d+)?|\d+(?:\s*[-–—]\s*\d+)?\s*(?:-?[а-яё]{1,2}\s+)?(?:сери[яий]|сезон|выпуск|часть|эпизод)|(?:часть|выпуск|сезон|эпизод)\s*[#№]?\s*\d+|[#№]\s*\d+|трейлер)$/i;
/** A piece made only of these says nothing about the video. */
const EMPTY = /^(?:мультик\S*|мультфильм\S*|мультсериал\S*|для|детей|дет\S*|все|всё|сери[йияю]|подряд|нов\S*|премьер\S*|на|канале|канал\S*|сборник\S*|коллекци\S*|лучш\S*|про|смотр\S*|онлайн|бесплатно|в|хорошем|качестве|full|hd|4k|2d|3d|official|video|nickelodeon|cyrillic|союзмультфильм\S*|cartoon|network|россия|уже|okko|криминал\S*|остросюжетн\S*|познавательн\S*|скоро|детектив\S*|драма|комеди\S*|боевик\S*|мелодрам\S*|триллер\S*|биографи\S*|фэнтези|приключени[ея]|военн\S*|историческ\S*|фильм\S*|и|из|сезон\S*|объясняем|(?:19|20)\d\d(?:\s*года?)?|\d+\s*мин\S*)$/i;
/** What some channels end every title with. */
const TAIL = /([.!?]?)\s*(?:(?:[-–—]\s*)?(?:full\s+hd|премьера на канале.*|союзмультфильм(?:\s*[-–—]?\s*(?:hd|\d{4}(?:\s*год)?))?)|(?:быстрый\s+)?рецепты? от [^.!?|]{3,30})\s*$/i;
const words = (s: string): string[] => s.toLowerCase().replace(/ё/g, "е").match(/[a-zа-я0-9]+/g) ?? [];
const root = (w: string): string => (w.length > 7 ? w.slice(0, w.length - 3) : w.length > 4 ? w.slice(0, w.length - 1) : w);

export function clipTitle(raw: string, channel = ""): string {
  const s = raw.replace(BRACKETS, " ").replace(/(^|\s)@[^\s]+/g, " ").replace(/(^|\s)#(?!\d)[^\s#]+/g, " ").replace(PICTURE, " | ")
    .replace(/\s*\((сери[яи]\s*\d+[^)]*|трейлер)\)/gi, " | $1 | ").replace(TAIL, "$1");
  const all = s.split(/\s*\|+\s*|\s+I\s+(?=[А-ЯЁ])|\s+\/\s+/).map((x) => x.replace(/\s+/g, " ").replace(/^[\s\-–—:;,.!·•*]+|[\s\-–—:;,·•*]+$/g, "")).filter((x) => /[0-9a-zа-яё]/i.test(x));
  const own = words(channel), russian = /[а-яё]/i.test(raw);
  const speaks = all.filter((x, at) => {
    if (NUMBERED.test(x)) return true;
    const w = words(x);
    if (w.every((y) => EMPTY.test(y) || (at > 0 && own.indexOf(y) >= 0))) return false;
    // The same name once more in Latin letters.
    return !(at > 0 && russian && !/[а-яё]/i.test(x) && all.some((y) => y !== x && /[а-яё]{3}/i.test(y) && !NUMBERED.test(y)));
  });
  // "Милиционер расследует серию убийств | ГРАЧИ | серии 1-4": the capitals between the lines are the film's name.
  const loud = speaks.findIndex((x, i) => i > 0 && x.length < 40 && /[А-ЯЁ]{3}/.test(x) && !/[а-яё]/.test(x) && /[а-яё]{3}/.test(speaks[0] as string) && (speaks[0] as string).length > 20 && all.indexOf(x) < all.length - 1);
  const order = loud > 0 ? [speaks[loud] as string].concat(speaks.filter((x, i) => i > loud && NUMBERED.test(x))) : speaks;
  let out = "", said: string[] = [];
  order.forEach((x, i) => {
    const w = words(x).map(root), number = NUMBERED.test(x);
    if (i > 0 && !number && (w.every((y) => said.indexOf(y) >= 0) || (out.length + x.length > ROOM && (i > 1 || out.length > 34)))) return;
    out += !out ? x : number ? `, ${x.toLowerCase()}` : /[!?.…]$/.test(out) ? ` ${x}` : `. ${x}`;
    said = said.concat(w);
  });
  return out.replace(/\s+([,.!?])/g, "$1").replace(/([!?])\1+/g, "$1") || raw.trim();
}
