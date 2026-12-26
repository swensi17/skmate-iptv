import { ACTIONS, actionOf, FREE_KEYS, type Action, type JobKey } from "../actions";
import type { Ctx, Page } from "../page";
import { DIMS, INFO_SECONDS, LINES, type Prefs } from "../prefs";
import type { WordKey } from "../strings";
import { ACCENTS, cursorOf, shades, THEME_ORDER, themeOf } from "../theme";
import { itemsPage, type Item } from "./menu";

const turned = <T>(list: readonly T[], now: T, d: number): T => list[(list.indexOf(now) + d + list.length) % list.length] as T;
const actionWord = (ctx: Ctx, a: Action): string => ctx.words[(a === "none" ? "off" : a) as WordKey];
const keyWord = (ctx: Ctx, k: JobKey): string => ctx.words[`key_${k}` as WordKey];

export function settingsPage(ctx: Ctx): Page {
  const w = ctx.words;
  const put = (p: Partial<Prefs>): void => { ctx.prefs.set(p); ctx.restyle(); };
  const yes = (v: boolean): string => (v ? w.on : w.off);
  return itemsPage(ctx, w.settings, () => {
    const s = ctx.prefs.get(), c = shades(s);
    const out: Item[] = [
      { name: w.allSettings, run: () => ctx.host.settings("all") },
      { name: w.setPalette, value: themeOf(s).name, tint: c.ground, turn: (d) => put({ palette: turned(THEME_ORDER, s.palette, d) }) },
      { name: w.setAccent, value: s.accent ? "" : themeOf(s).name, tint: c.accent, turn: (d) => put({ accent: (s.accent + d + ACCENTS.length) % ACCENTS.length }) },
      { name: w.setCursor, value: w[(["curLight", "curSoft", "setAccent"] as const)[cursorOf(s) - 1] as WordKey], tint: c.pick, turn: (d) => put({ cursor: turned([1, 2, 3], cursorOf(s), d) }) },
      { name: w.setSub, value: s.sub ? "" : themeOf(s).name, tint: c.sub, turn: (d) => put({ sub: (s.sub + d + 4) % 4 }) },
      { name: w.setLines, value: String(s.lines), turn: (d) => put({ lines: turned(LINES, s.lines, d) }) },
      { name: w.setPicture, value: s.picture === "full" ? w.pictureFull : w.pictureWindow, turn: () => put({ picture: s.picture === "full" ? "window" : "full" }) },
      { name: w.setDim, value: `${s.dim}%`, turn: (d) => put({ dim: turned(DIMS, s.dim, d) }) },
      { name: w.setSide, value: s.side === "left" ? w.key_left : w.key_right, turn: () => put({ side: s.side === "left" ? "right" : "left" }) },
      { name: w.setLogos, value: yes(s.logos), turn: () => put({ logos: !s.logos }) },
      { name: w.setNumbers, value: yes(s.numbers), turn: () => put({ numbers: !s.numbers }) },
      { name: w.setProgramme, value: yes(s.programme), turn: () => put({ programme: !s.programme }) },
      { name: w.setArrows, value: s.arrows === "go" ? w.arrowsGo : w.arrowsPage, turn: () => put({ arrows: s.arrows === "go" ? "page" : "go" }) },
      { name: w.setInfo, value: `${s.info} ${w.sec}`, turn: (d) => put({ info: turned(INFO_SECONDS, s.info, d) }) },
      { name: w.setKeys, run: () => ctx.open(keysPage(ctx)) },
      { name: w.playlists, run: () => ctx.run("playlists") },
      { name: w.skmate, about: w.skmateAbout, run: () => ctx.host.leave() },
    ];
    return out;
  }, { start: 0, hints: [{ keys: ["left", "right"], text: w.change }] });
}

/** The remote's buttons and their jobs over the picture. */
export function keysPage(ctx: Ctx): Page {
  const w = ctx.words;
  const free = FREE_KEYS.filter((k) => ctx.host.colours || ctx.prefs.get().seen.indexOf(k as "red") >= 0 || (k !== "red" && k !== "green" && k !== "yellow" && k !== "blue"));
  return itemsPage(ctx, w.setKeys, () => free.map((k): Item => ({ name: keyWord(ctx, k), value: actionWord(ctx, actionOf(ctx.prefs.get().keys, k)), about: w.keepBack, run: () => ctx.open(jobPage(ctx, k)) }))
    .concat([{ name: w.keysReset, run: () => { ctx.prefs.set({ keys: {} }); ctx.redraw(); } }]), { left: false, start: 0 });
}

function jobPage(ctx: Ctx, key: JobKey): Page {
  return itemsPage(ctx, keyWord(ctx, key), () => {
    const now = actionOf(ctx.prefs.get().keys, key);
    return ACTIONS.map((a): Item => ({ name: actionWord(ctx, a), on: a === now, run: () => {
      const keys = Object.assign({}, ctx.prefs.get().keys);
      keys[key] = a;
      ctx.prefs.set({ keys });
      ctx.back();
    } }));
  }, { left: false });
}
