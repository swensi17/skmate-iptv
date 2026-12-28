import { ALL, FAV, type DrmChannel } from "../contract";
import type { Ctx, Page } from "../page";
import { brief, categoryOf, channelAt, indexIn, sizeOf, watch } from "./channels";
import { itemsPage, miniWord, type Item } from "./menu";
import { programmePage } from "./programme";

/** Lists with an order of their own: the favourites and the playlist's groups. "All", recent and archive follow the playlist. */
export const orderly = (key: string): boolean => key === FAV || key.charAt(0) !== "~";

/** Into the favourites or out of them, with a word about which it was. */
export function favour(ctx: Ctx, c: DrmChannel): void {
  const f = categoryOf(ctx, FAV);
  const had = f.key === FAV && indexIn(ctx, f, c.id) >= 0;
  ctx.host.favorite(c.id);
  ctx.note(`${brief(c.name)}: ${had ? ctx.words.unfavDone : ctx.words.favDone}`);
}

/**
 * [above]: lines of the list it was opened from that stand over these.
 * [names] with the row at [from] in the hand: the arrows carry it, OK puts it down before the row it stands over, Back
 * leaves everything as it was.
 */
function movePage(ctx: Ctx, title: string, names: ReadonlyArray<{ id: string; name: string }>, from: number, done: (id: string, before: string | null) => void, above = 0): Page {
  let list = names.slice();
  let at = from;
  const page: Page = {
    title: () => `${ctx.words.move}: ${title}`,
    count: () => list.length,
    start: () => at,
    empty: () => ctx.words.empty,
    fill(i, row) { const x = list[i]; if (!x) return; row.num = String(i + 1); row.name = x.name; row.on = i === at; if (i === at) row.tail = "move"; },
    side: (_i, put) => put({ title: "" }),
    hints: () => [{ keys: ["ok"], text: ctx.words.save }, { keys: ["back"], text: ctx.words.cancel }],
    carry(d, held) {
      const n = list.length, end = at + d;
      const to = end < 0 ? (held || d < -1 ? 0 : n - 1) : end >= n ? (held || d > 1 ? n - 1 : 0) : end;
      if (to === at) return;
      const next = list.slice();
      next.splice(to, 0, next.splice(at, 1)[0] as { id: string; name: string });
      list = next; at = to;
      ctx.redraw(page, "");
    },
    nameOf: (i) => { const x = list[i]; return x ? x.id : ""; },
    find: () => at,
    ok() {
      const x = list[at] as { id: string }, before = list[at + 1];
      if (at !== from) done(x.id, before ? before.id : null);
      ctx.back(x.id, at + above);
    },
  };
  return page;
}

/** A held OK on a channel: everything that can be done with it. */
export function channelMenu(ctx: Ctx, c: DrmChannel, key: string): Page {
  const w = ctx.words, on = ctx.host.play().id === c.id;
  const cat = categoryOf(ctx, key), n = sizeOf(ctx, cat), place = indexIn(ctx, cat, c.id);
  const move = (): void => {
    const names: Array<{ id: string; name: string }> = [];
    for (let i = 0; i < n; i++) { const x = channelAt(ctx, cat, i); if (x) names.push({ id: x.id, name: x.name }); }
    ctx.swap(movePage(ctx, cat.label, names, place, (id, before) => ctx.host.move(cat.key, id, before)));
  };
  return itemsPage(ctx, c.name, () => {
    const out: Item[] = [
      { name: w.watch, icon: "play", run: () => watch(ctx, c, key) }, // first: people took channels out of the favourites by a slip of the thumb (#5823)
      { name: w.addFav, icon: "heart", run: () => { favour(ctx, c); ctx.back(); } },
      { name: w.programme, icon: "list", run: () => ctx.swap(programmePage(ctx, c, false)) },
    ];
    if (c.days > 0) out.push({ name: w.records, icon: "history", run: () => ctx.swap(programmePage(ctx, c, true)) });
    if (cat.key === key && orderly(key) && n > 1 && place >= 0) out.push({ name: w.move, icon: "move", run: move });
    out.push({ name: w.hide, icon: "hide", run: () => { ctx.host.hide(c.id); ctx.note(`${brief(c.name)}: ${w.hidden}`); ctx.back(); } });
    out.push({ name: w.mini, icon: "tv", value: miniWord(ctx), run: () => ctx.run("mini") });
    if (on) out.push({ name: w.audio, icon: "audio", run: () => ctx.run("audio") }, { name: w.subs, icon: "subs", run: () => ctx.run("subs") });
    return out;
  }, { left: false, start: 0 });
}

/** The same for a category of the playlist; the app's own ones stay where they are. */
export function categoryMenu(ctx: Ctx, key: string): Page | null {
  const w = ctx.words, own = ctx.host.data().categories.filter((c) => c.key.charAt(0) !== "~");
  let at = -1;
  own.forEach((c, i) => { if (c.key === key) at = i; });
  const c = own[at], all = ctx.host.data().categories, above = c ? all.indexOf(c) - at : 0;
  if (!c || key === ALL) return null;
  return itemsPage(ctx, c.label, () => {
    const out: Item[] = [];
    if (own.length > 1) out.push({ name: w.move, icon: "move", run: () => ctx.swap(movePage(ctx, w.categories, own.map((x) => ({ id: x.key, name: x.label })), at, (id, before) => ctx.host.moveCategory(id, before), above)) });
    out.push({ name: w.hide, icon: "hide", run: () => { ctx.host.hideCategory(key); ctx.note(`${brief(c.label)}: ${w.hidden}`); ctx.back(); } });
    return out;
  }, { left: false, start: 0 });
}
