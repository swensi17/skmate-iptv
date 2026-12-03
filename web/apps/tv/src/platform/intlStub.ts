/*
 * LG webOS 1-2 and Samsung Tizen 2.4 (WebKit 538) have no Intl at all: any mention of it threw "Can't find variable: Intl"
 * and every channel row with an archive tag failed to draw. A small stand-in, put in only where Intl is missing: dates
 * from the engine's own parts, in Russian when the language is Russian (the engine itself knows English only), no plural
 * rules (the app has its own for that case), nothing else claimed. toLocaleDateString, which such an engine answers in
 * English whatever it is asked, goes through the same stand-in.
 */
type Opts = { weekday?: string; day?: string; month?: string };

const RU_DAY_SHORT = ["Вс", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб"];
const RU_DAY_LONG = ["Воскресенье", "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота"];
const RU_MONTH_SHORT = ["янв.", "февр.", "мар.", "апр.", "мая", "июн.", "июл.", "авг.", "сент.", "окт.", "нояб.", "дек."];
const RU_MONTH_LONG = ["января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря"];
const EN_DAY_LONG = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"];
const EN_MONTH_LONG = ["January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December"];

function langOf(lang?: string | string[]): string {
  const l = Array.isArray(lang) ? lang[0] : lang;
  if (l) return String(l).toLowerCase();
  const doc = typeof document !== "undefined" ? document.documentElement?.lang : "";
  return (doc || (typeof navigator !== "undefined" ? navigator.language : "") || "en").toLowerCase();
}

export function formatDate(d: Date, lang?: string | string[], o?: Opts): string {
  const ru = langOf(lang).indexOf("ru") === 0;
  const p = d.toDateString().split(" ");
  const parts: string[] = [];
  if (o?.weekday) {
    const long = o.weekday === "long";
    parts.push(ru ? (long ? RU_DAY_LONG : RU_DAY_SHORT)[d.getDay()] as string : long ? EN_DAY_LONG[d.getDay()] as string : p[0] as string);
  }
  if (o?.day) parts.push(String(d.getDate()));
  if (o?.month) {
    const long = o.month === "long";
    parts.push(ru ? (long ? RU_MONTH_LONG : RU_MONTH_SHORT)[d.getMonth()] as string : long ? EN_MONTH_LONG[d.getMonth()] as string : p[1] as string);
  }
  if (parts.length) return ru && o?.weekday && parts.length > 1 ? `${parts[0]}, ${parts.slice(1).join(" ")}` : parts.join(" ");
  return ru ? `${d.getDate()} ${RU_MONTH_LONG[d.getMonth()]} ${d.getFullYear()}` : `${p[1]} ${d.getDate()}, ${d.getFullYear()}`;
}

export function installIntlStub(root: object = typeof window !== "undefined" ? window : globalThis): boolean {
  const g = root as { Intl?: unknown };
  if (typeof g.Intl !== "undefined") return false;
  function DateTimeFormat(this: unknown, lang?: string, o?: Opts) {
    return { format: (value?: Date | number): string => formatDate(value === undefined ? new Date() : new Date(value), lang, o) };
  }
  g.Intl = { DateTimeFormat };
  if (root === globalThis || (typeof window !== "undefined" && root === window)) {
    Date.prototype.toLocaleDateString = function (this: Date, lang?: string | string[], o?: Opts) { return formatDate(this, lang, o); };
  }
  return true;
}
