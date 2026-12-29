import { actionOf, keyFor } from "../actions";
import { ALL, ARCHIVE, FAV, RECENT, type DrmCategory, type DrmChannel, type DrmProgramme } from "../contract";
import { clock, share } from "../dom";
import type { Ctx, Hint, Page, Side } from "../page";
import { categoryMenu, channelMenu, favour } from "./channel";
import { menuPage } from "./menu";
import { programmePage } from "./programme";

/** A name in a message: what is said about it must fit on the same line. */
export const brief = (name: string): string => (name.length > 22 ? `${name.slice(0, 21)}…` : name);

export const categoryOf = (ctx: Ctx, key: string): DrmCategory => {
  const d = ctx.host.data();
  const by = (k: string) => d.categories.filter((c) => c.key === k)[0];
  // "All channels" can be taken off the categories in the app's settings: it is still there to fall back to.
  return by(key) || by(ALL) || { key: ALL, label: "", items: d.all || null };
};

/**
 * The category the channel [id] is walked in: the one it was opened from while it holds the channel, else all channels.
 * An empty favourites or a list without the channel left the keys dead (#5005). The ones watched last are never walked:
 * every step changes their order, and OK is expected to open the whole list (#5045).
 */
export function homeOf(ctx: Ctx, key: string, id: string | null): DrmCategory {
  const c = categoryOf(ctx, key);
  return c.key !== RECENT && sizeOf(ctx, c) > 0 && (id === null || indexIn(ctx, c, id) >= 0) ? c : categoryOf(ctx, ALL);
}

/** The channel at a place of a category. */
export function channelAt(ctx: Ctx, cat: DrmCategory | undefined, i: number): DrmChannel | undefined {
  const all = ctx.host.data().channels;
  if (!cat) return all[i];
  return cat.items ? all[cat.items[i] as number] : all[i];
}
export const sizeOf = (ctx: Ctx, cat: DrmCategory | undefined): number => (cat && cat.items ? cat.items.length : ctx.host.data().channels.length);
export function indexIn(ctx: Ctx, cat: DrmCategory | undefined, id: string | null): number {
  const at = ctx.place(id);
  return cat && cat.items && at >= 0 ? cat.items.indexOf(at) : at;
}

/** A programme beside a list: its name, its times, how far it has gone, its story. */
export function tell(ctx: Ctx, id: string, p: DrmProgramme | null, next: readonly DrmProgramme[], name: string, put: (s: Side) => void): void {
  if (!p) { put({ title: name, text: ctx.words.noGuide }); return; }
  const line = (x: DrmProgramme): string => `${clock(x.start)}  ${x.title}`;
  const now = Date.now();
  const all = Math.round((p.stop - p.start) / 60000);
  const gone = Math.round((now - p.start) / 60000);
  const side: Side = {
    title: p.title,
    time: `${clock(p.start)} - ${clock(p.stop)} (${p.start <= now && now < p.stop ? `${gone}/` : ""}${all} ${ctx.words.min})`,
    next: next.map(line),
  };
  put(side);
  ctx.host.details(id, p, (d) => put(Object.assign({}, side, { text: d.text, poster: d.poster }, d.next && d.next.length > next.length ? { next: d.next.map(line) } : {})));
}

/** The hints with the key each action really has now. */
export function hint(ctx: Ctx, action: Parameters<typeof keyFor>[1], text: string, first?: "left" | "right"): Hint {
  const p = ctx.prefs.get(), k = keyFor(p.keys, action, ctx.host.colours, p.seen);
  const keys = first && p.arrows === "go" ? [first] : [];
  return { keys: (keys as Hint["keys"]).concat(k ? [k] : []), text };
}

/** The channel over the whole screen: opened, unless it is on already. */
export function watch(ctx: Ctx, c: DrmChannel, key: string): void {
  const p = ctx.host.play();
  if (p.id !== c.id || p.archive || p.phase === "failed" || p.phase === "idle") ctx.host.open(c.id, key);
  ctx.toPicture();
}

/** [found]: only these of all the channels, a search's answer. */
export function channelsPage(ctx: Ctx, key: string, from?: string | null, found?: () => readonly number[]): Page {
  const cat = (): DrmCategory | undefined => (found ? { key, label: "", items: found() } : categoryOf(ctx, key));
  const at = (i: number): DrmChannel | undefined => channelAt(ctx, cat(), i);
  const toCategories = (): void => ctx.swap(categoriesPage(ctx, key));
  const programme = (i: number): void => { const c = at(i); if (c) ctx.open(programmePage(ctx, c, false)); };
  return {
    logos: true,
    title: () => { const c = cat(); return `${(c && c.label) || ctx.words.channels} · ${sizeOf(ctx, c)}`; },
    count: () => sizeOf(ctx, cat()),
    start: () => Math.max(0, indexIn(ctx, cat(), from || ctx.host.play().id)),
    empty: () => { const d = ctx.host.data(); return d.loading ? ctx.words.loading : d.error || (d.playlists.length ? ctx.words.empty : ctx.words.addPlaylist); },
    fill(i, row) {
      const c = at(i);
      if (!c) return;
      const n = ctx.prefs.get().programme ? ctx.host.now(c.id) : undefined;
      row.num = String(i + 1); row.name = c.name; row.logo = c.logo || "";
      row.on = c.id === ctx.host.play().id;
      row.days = c.days > 0 ? c.days : 0;
      if (n && n.now) { row.sub = n.now.title; row.part = share(Date.now(), n.now.start, n.now.stop); }
    },
    side(i, put) {
      const c = at(i);
      if (!c) { put({ title: "" }); return; }
      const n = ctx.host.now(c.id);
      tell(ctx, c.id, n ? n.now : null, n && n.next ? [n.next] : [], c.name, put);
    },
    hints: () => [
      hint(ctx, "categories", ctx.words.categories, "left"), hint(ctx, "programme", ctx.words.programme, "right"), hint(ctx, "menu", ctx.words.menu),
      hint(ctx, "info", ctx.words.about), { keys: ["back"], text: ctx.words.close },
      { keys: ["okHold"], text: ctx.words[actionOf(ctx.prefs.get().keys, "okHold") as "chMenu"] || ctx.words.chMenu },
    ],
    ok(i) {
      const c = at(i);
      if (!c) { ctx.host.settings("playlists"); return; }
      if (!ctx.prefs.get().stay || !ctx.tryOut(c.id, key)) watch(ctx, c, key);
    },
    left: toCategories,
    top: () => ctx.open(menuPage(ctx, "search")),
    right: programme,
    act(a, i) {
      const c = at(i);
      if (a === "categories") toCategories();
      else if (a === "programme") programme(i);
      else if (a === "chMenu") { if (c) ctx.open(channelMenu(ctx, c, key)); }
      else if (a === "addFav") { if (c) favour(ctx, c); }
      else if (a === "records") { if (c) ctx.open(programmePage(ctx, c, true)); } else return false;
      return true;
    },
    ids(a, b) { const out: string[] = []; for (let i = a; i <= b; i++) { const c = at(i); if (c) out.push(c.id); } return out; },
    nameOf: (i) => { const c = at(i); return c ? c.id : ""; },
    find: (id) => indexIn(ctx, cat(), id),
  };
}

/** Channels by a part of the name; every word typed must be in it. */
export function searchPage(ctx: Ctx): Page {
  let words: string[] = [], of: readonly DrmChannel[] | null = null, answer: number[] = [];
  const found = (): number[] => {
    const all = ctx.host.data().channels;
    if (of === all) return answer;
    of = all; answer = [];
    if (words.length) all.forEach((c, i) => { const n = c.name.toLowerCase(); if (words.every((x) => n.indexOf(x) >= 0)) answer.push(i); });
    return answer;
  };
  const page = channelsPage(ctx, ALL, null, found);
  page.title = () => ctx.words.search;
  page.start = () => 0;
  page.top = undefined;
  page.empty = () => (words.length ? ctx.words.none : "");
  page.typed = (text) => { words = text.toLowerCase().split(/\s+/).filter((x) => !!x); of = null; ctx.redraw(page, ""); };
  return page;
}

export function categoriesPage(ctx: Ctx, key: string): Page {
  const list = (): readonly DrmCategory[] => ctx.host.data().categories;
  const find = (k: string): number => { const l = list(); for (let i = 0; i < l.length; i++) if ((l[i] as DrmCategory).key === k) return i; return -1; };
  const enter = (i: number): void => { const c = list()[i]; if (c) ctx.swap(channelsPage(ctx, c.key)); };
  return {
    title: () => ctx.words.categories,
    count: () => list().length,
    start: () => Math.max(0, find(key)),
    empty: () => ctx.words.empty,
    plain: true,
    icons: true,
    fill(i, row) {
      const c = list()[i];
      if (!c) return;
      row.icon = c.key === FAV ? "heart" : c.key === RECENT ? "clock" : c.key === ARCHIVE ? "history" : c.key === ALL ? "tv" : "folder";
      row.name = c.label; row.mark = String(sizeOf(ctx, c)); row.on = c.key === ctx.host.play().category;
    },
    side(i, put) {
      const c = list()[i];
      const names: string[] = [];
      for (let k = 0; c && k < 12; k++) { const ch = channelAt(ctx, c, k); if (ch) names.push(ch.name); }
      put({ title: c ? c.label : "", text: names.join("\n") });
    },
    hints: () => {
      const out: Hint[] = [{ keys: ["back"], text: ctx.words.close }, { keys: ["ok", "right"], text: ctx.words.channels }, hint(ctx, "menu", ctx.words.menu)];
      if (actionOf(ctx.prefs.get().keys, "okHold") === "chMenu" && list().filter((c) => c.key.charAt(0) !== "~").length > 1) out.push({ keys: ["okHold"], text: ctx.words.move });
      return out;
    },
    ok: enter,
    right: enter,
    left: () => ctx.run("menu"),
    top: () => ctx.open(menuPage(ctx, "search")),
    act(a, i) {
      const c = list()[i];
      if (a === "chMenu") { const m = c ? categoryMenu(ctx, c.key) : null; if (m) ctx.open(m); } else if (a === "list") enter(i); else return false;
      return true;
    },
    nameOf: (i) => { const c = list()[i]; return c ? c.key : ""; },
    find,
  };
}
