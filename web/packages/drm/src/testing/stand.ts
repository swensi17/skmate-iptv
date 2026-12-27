import { mount, type DrmApp } from "../app";
import { ALL, ARCHIVE, FAV, RECENT, type DrmData, type DrmEvent, type DrmHost, type DrmPlay, type DrmProgramme } from "../contract";
import type { KeyName } from "../keys";
import { wordsFor } from "../strings";
import { cut } from "./cut";

/** The design on a page of its own with a made-up provider: check-bounds.mjs takes it through every screen and size. */
const HOUR = 3600000;
const SAY: Record<string, { channel: string; long: string; shows: string[]; story: string }> = {
  ru: { channel: "Канал", long: "Первый развлекательный канал о путешествиях и приключениях", shows: ["Новости", "Большое путешествие по берегам северных морей и рек, часть вторая", "Кино", "Футбол. Чемпионат. Прямая трансляция"], story: "Рассказ о передаче, в котором подробно говорится, кто в ней участвует и что произойдёт. " },
  de: { channel: "Sender", long: "Norddeutsches Unterhaltungsfernsehen für Reisebegeisterte", shows: ["Nachrichten", "Donaudampfschifffahrtsgesellschaftskapitänsgeschichten, zweiter Teil", "Spielfilm", "Fußballweltmeisterschaftsqualifikationsspiel live"], story: "Eine ausführliche Beschreibung der Sendung mit Geschwindigkeitsbegrenzungsüberschreitungen und anderen Überraschungen. " },
  ar: { channel: "قناة", long: "القناة الترفيهية الأولى للسفر والمغامرات حول العالم", shows: ["الأخبار", "رحلة كبيرة على شواطئ البحار والأنهار الشمالية، الجزء الثاني من السلسلة", "فيلم", "كرة القدم. البطولة. بث مباشر"], story: "وصف مفصل للبرنامج يتحدث عن المشاركين فيه وما الذي سيحدث في هذه الحلقة الجديدة. " },
  ml: { channel: "ചാനൽ", long: "യാത്രകളെയും സാഹസങ്ങളെയും കുറിച്ചുള്ള ആദ്യ വിനോദ ചാനൽ", shows: ["വാർത്തകൾ", "വടക്കൻ കടലുകളുടെയും നദികളുടെയും തീരങ്ങളിലൂടെയുള്ള വലിയ യാത്ര, രണ്ടാം ഭാഗം", "സിനിമ", "ഫുട്ബോൾ ചാമ്പ്യൻഷിപ്പ് തത്സമയം"], story: "പരിപാടിയിൽ ആരൊക്കെ പങ്കെടുക്കുന്നു, എന്തൊക്കെ സംഭവിക്കും എന്നതിനെക്കുറിച്ചുള്ള വിശദമായ വിവരണം. " },
};
const PICTURE = "data:image/svg+xml," + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="80" height="60"><rect width="80" height="60" fill="#c33"/></svg>');

const NAMES = ["Первый канал HD","Россия 1","Матч ТВ","НТВ HD","Пятый канал","Культура","Россия 24","Карусель","ОТР","ТВ Центр","РЕН ТВ","СТС","Домашний","ТВ-3","Пятница","Звезда","Мир","ТНТ","Кинопоказ","Моя планета","Наука","Охота и рыбалка"];
const SHOWS = ["Новости","Вечерний концерт, прямая трансляция","Хоккей. Регулярный чемпионат","Следствие ведут знатоки","Доброе утро","Рождественская сказка","Погода на неделю","Путешествие по Байкалу","Большая игра","Тайны дикой природы"];
const TILES = ["#1f6fb2", "#b23a48", "#2f8f5b", "#c47a1c", "#5a5f69", "#0f7f8c"];
/** A plain tile with a letter: a logo of nobody. */
const tile = (i: number): string => "data:image/svg+xml," + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" width="80" height="60"><rect width="80" height="60" rx="10" fill="${TILES[i % 6]}"/><text x="40" y="42" font-size="36" font-family="Arial" font-weight="700" fill="#fff" text-anchor="middle">${(NAMES[i % NAMES.length] as string).charAt(0)}</text></svg>`);

let app: DrmApp | null = null;
let size = 1;
let tell: (e: DrmEvent) => void = () => undefined;
let change: (d: Partial<DrmData>) => void = () => undefined;
let state: (p: Partial<DrmPlay>) => void = () => undefined;

function start(language: string, text: number, prefs: object, poster: boolean, real = 0): void {
  if (app) app.stop();
  size = text;
  const say = SAY[language] as (typeof SAY)[string];
  let on: Array<(e: DrmEvent) => void> = [];
  tell = (e) => on.forEach((f) => f(e));
  const base = Math.floor(Date.now() / HOUR) * HOUR;
  const show = (i: number): DrmProgramme => ({ start: base + i * HOUR, stop: base + (i + 1) * HOUR, title: (real ? SHOWS[((i % 10) + 10) % 10] : say.shows[((i % 4) + 4) % 4]) as string, archive: i <= 0 });
  let play: DrmPlay = { phase: "idle", id: null, category: ALL, paused: false, archive: null, size: "1920x1080" };
  state = (p) => { play = Object.assign({}, play, p); tell("play"); };
  let kept = JSON.stringify(prefs);
  let data: DrmData = {
    channels: Array.from({ length: real || 12345 }, (_, i) => real ? { id: `c${i}`, name: `${NAMES[i % NAMES.length]}${i < NAMES.length ? "" : ` ${Math.floor(i / NAMES.length) + 1}`}`, logo: tile(i), days: i % 2 ? 0 : 7 } : ({ id: `c${i}`, name: i % 3 === 1 ? `${say.long} ${i + 1}` : `${say.channel} ${i + 1}`, logo: PICTURE, days: i % 2 ? 0 : 7 })),
    categories: [{ key: FAV, label: wordsFor(language).favorites, items: [1, 2] }, { key: RECENT, label: wordsFor(language).recents, items: [1, 3] }, { key: ARCHIVE, label: wordsFor(language).records, items: [0, 2] }, { key: ALL, label: real ? wordsFor(language).all : say.long, items: null }]
      .concat(Array.from({ length: real ? 0 : 30 }, (_, i) => ({ key: `g${i}`, label: i % 2 ? say.long : `${say.channel} ${i}`, items: [i, i + 1, i + 4] }))),
    playlists: [{ id: "1", name: say.long, active: true }, { id: "2", name: say.channel, active: false }], loading: false,
  };
  change = (d) => { data = Object.assign({}, data, d); tell("data"); };
  const host: DrmHost = {
    data: () => data, play: () => play, moment: () => (play.archive ? play.archive.start + 600000 : Date.now()),
    on(f) { on = on.concat([f]); return () => { on = on.filter((x) => x !== f); }; },
    now: (id) => { const i = Number(id.slice(1)); return { now: Object.assign(show(0), { title: show(i).title }), next: Object.assign(show(1), { title: show(i + 1).title }) }; },
    want: () => undefined, day: (_id, done) => done(Array.from({ length: 60 }, (_, i) => show(i - 40)).map((p, i) => Object.assign(p, { title: `${p.title} ${i}` }))),
    details: (_id, _p, done) => done({ next: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map(show), text: new Array(real ? 5 : 16).join(say.story), poster: poster ? PICTURE : undefined }), last: () => null,
    open: (id, category) => state({ phase: "playing", id, category, archive: null }), openAt: (id) => { state({ phase: "playing", id, archive: show(-3) }); return true; },
    live: () => state({ archive: null }), pause: (paused) => state({ paused }), restart: () => undefined, zoom: (done) => done(say.long),
    tracks: (_k, done) => done(Array.from({ length: 24 }, (_, i) => ({ id: String(i), label: i % 2 ? say.long : `Dolby Digital ${i}`, on: i === 1 }))), pickTrack: () => undefined,
    picture: () => undefined, favorite: () => undefined, move: () => undefined, moveCategory: () => undefined, hide: () => undefined, hideCategory: () => undefined,
    grid: (ids, from, to, done) => ids.forEach((id) => { const i = Number(id.slice(1)); done(id, i % 5 === 4 ? [] : Array.from({ length: 24 }, (_, k) => Object.assign(show(k - 8), { title: show(k + i).title })).filter((p) => p.stop > from && p.start < to)); }), playlist: () => undefined, reload: () => undefined, loadPrefs: () => kept, savePrefs: (s) => { kept = s; },
    language: () => language, text: () => size, colours: true, settings: () => undefined, leave: () => undefined, exit: () => undefined, ready: () => undefined, failed: (m) => { throw new Error(m); },
  };
  app = mount(document.body, host, false);
}

const stand = {
  start,
  tap: (...keys: KeyName[]): void => keys.forEach((k) => { if (app) { app.key(k, true, false); app.key(k, false, false); } }),
  /** One more repeat of a key that is not let go. */
  again: (k: KeyName): void => { if (app) app.key(k, true, true); },
  hold: (k: KeyName): Promise<void> => new Promise((done) => { if (app) app.key(k, true, false); setTimeout(() => { if (app) app.key(k, false, false); done(); }, 700); }),
  change: (d: Partial<DrmData>): void => change(d),
  state: (p: Partial<DrmPlay>): void => state(p),
  /** The long text's next page. */
  turn: (): void => { const s = document.querySelector(".d-side"); if (s) s.dispatchEvent(new WheelEvent("wheel", { deltaY: 1 })); },
  long: (language: string): string => (SAY[language] as (typeof SAY)[string]).story,
  cut: (): string[] => cut(document.querySelector(".drm") as Element),
};
export type Stand = typeof stand;
(window as unknown as { stand: Stand }).stand = stand;
