import { ACTIONS, actionOf, FREE_KEYS, type Action, type JobKey } from "../actions";
import type { Ctx, Page } from "../page";
import { DIMS, INFO_SECONDS, LINES, type Prefs } from "../prefs";
import type { WordKey } from "../strings";
import { ACCENTS, cursorOf, shades, THEME_ORDER, themeOf } from "../theme";
import { ICON, itemsPage, type Item } from "./menu";

const turned = <T>(list: readonly T[], now: T, d: number): T => list[(list.indexOf(now) + d + list.length) % list.length] as T;
/** The coloured keys as they are painted on the remote. */
const DYE: { [k in JobKey]?: string } = { red: "#e0322c", green: "#27a745", yellow: "#f3c614", blue: "#2b6fe8" };
const actionWord = (ctx: Ctx, a: Action): string => ctx.words[(a === "none" ? "off" : a) as WordKey];
const keyWord = (ctx: Ctx, k: JobKey): string => ctx.words[`key_${k}` as WordKey];

export function settingsPage(ctx: Ctx): Page {
  const w = ctx.words;
  const put = (p: Partial<Prefs>): void => { ctx.prefs.set(p); ctx.restyle(); };
  const yes = (v: boolean): string => (v ? w.on : w.off);
  return itemsPage(ctx, w.settings, () => {
    const s = ctx.prefs.get(), c = shades(s);
    const mine = ctx.host.data().playlists.filter((x) => x.active)[0];
    // The order is the one people know; the headings only stand between.
    const out: Item[] = [
      { name: w.allSettings, icon: "settings", run: () => ctx.host.settings("all") },
      { name: w.secLook, head: true },
      { name: w.setPalette, icon: "aspect", value: themeOf(s).name, tint: c.ground, turn: (d) => put({ palette: turned(THEME_ORDER, s.palette, d) }) },
      { name: w.setAccent, icon: "heart", value: s.accent ? `${s.accent} / ${ACCENTS.length - 1}` : themeOf(s).name, tint: c.accent, turn: (d) => put({ accent: (s.accent + d + ACCENTS.length) % ACCENTS.length }) },
      { name: w.setCursor, icon: "list", value: w[(["curLight", "curSoft", "setAccent"] as const)[cursorOf(s) - 1] as WordKey], tint: c.pick, turn: (d) => put({ cursor: turned([1, 2, 3], cursorOf(s), d) }) },
      { name: w.setSub, icon: "subs", value: s.sub === 3 ? w.setAccent : s.sub ? `${s.sub} / 3` : themeOf(s).name, tint: c.sub, turn: (d) => put({ sub: (s.sub + d + 4) % 4 }) },
      { name: w.channels, head: true },
      { name: w.setLines, icon: "list", value: String(s.lines), turn: (d) => put({ lines: turned(LINES, s.lines, d) }) },
      { name: w.setPicture, icon: "tv", value: s.picture === "full" ? w.pictureFull : w.pictureWindow, turn: () => put({ picture: s.picture === "full" ? "window" : "full" }) },
      { name: w.setDim, icon: "hide", value: `${s.dim}%`, turn: (d) => put({ dim: turned(DIMS, s.dim, d) }) },
      { name: w.setSide, icon: "swap", value: s.side === "left" ? w.key_left : w.key_right, turn: () => put({ side: s.side === "left" ? "right" : "left" }) },
      { name: w.setLogos, icon: "tv", value: yes(s.logos), turn: () => put({ logos: !s.logos }) },
      { name: w.setNumbers, icon: "list", value: yes(s.numbers), turn: () => put({ numbers: !s.numbers }) },
      { name: w.setProgramme, icon: "guide", value: yes(s.programme), turn: () => put({ programme: !s.programme }) },
      { name: w.secControl, head: true },
      { name: w.setArrows, icon: "swap", value: s.arrows === "go" ? w.arrowsGo : w.arrowsPage, turn: () => put({ arrows: s.arrows === "go" ? "page" : "go" }) },
      { name: w.setOk, icon: "tv", value: s.stay ? w.okStay : w.okOpen, turn: () => put({ stay: !s.stay }) },
      { name: w.setInfo, icon: "clock", value: `${s.info} ${w.sec}`, turn: (d) => put({ info: turned(INFO_SECONDS, s.info, d) }) },
      { name: w.setKeys, icon: "settings", value: `OK · ${actionWord(ctx, actionOf(s.keys, "ok"))}`, run: () => ctx.open(keysPage(ctx)) },
      { name: "SkMate", head: true },
      { name: w.playlists, icon: "playlist", value: mine ? mine.name : "", run: () => ctx.run("playlists") },
      { name: w.skmate, icon: "home", about: w.skmateAbout, run: () => ctx.host.leave() },
    ];
    return out;
  }, { start: 0, two: true, hints: [{ keys: ["left", "right"], text: w.change }] });
}

/** The remote's buttons and their jobs over the picture: a press first, then what a button does held down. */
export function keysPage(ctx: Ctx): Page {
  const w = ctx.words;
  const free = FREE_KEYS.filter((k) => ctx.host.colours || ctx.prefs.get().seen.indexOf(k as "red") >= 0 || (k !== "red" && k !== "green" && k !== "yellow" && k !== "blue"));
  const line = (k: JobKey): Item => {
    const a = actionOf(ctx.prefs.get().keys, k);
    return { name: k === "okHold" ? w.key_ok : keyWord(ctx, k), icon: ICON[a] || "list", tint: DYE[k], value: actionWord(ctx, a), run: () => ctx.open(jobPage(ctx, k)) };
  };
  return itemsPage(ctx, w.setKeys, () => [{ name: w.keyShort, head: true } as Item].concat(free.filter((k) => k !== "okHold").map(line), [
    { name: w.keyLong, head: true }, line("okHold"),
    { name: w.key_back, icon: "settings", value: w.settings, about: w.keepBack, run: () => ctx.note(w.keepBack) },
    { name: w.keysReset, icon: "refresh", run: () => { ctx.prefs.set({ keys: {} }); ctx.redraw(); } },
  ]), { left: false, start: 1, two: true, over: w.settings });
}

function jobPage(ctx: Ctx, key: JobKey): Page {
  const w = ctx.words;
  return itemsPage(ctx, key === "okHold" ? w.key_ok : keyWord(ctx, key), () => {
    const now = actionOf(ctx.prefs.get().keys, key);
    return ACTIONS.map((a): Item => ({ name: actionWord(ctx, a), icon: ICON[a] || "list", on: a === now, run: () => {
      const keys = Object.assign({}, ctx.prefs.get().keys);
      keys[key] = a;
      ctx.prefs.set({ keys });
      ctx.back();
    } }));
  }, { left: false, over: key === "okHold" ? w.keyLong : w.keyShort });
}
