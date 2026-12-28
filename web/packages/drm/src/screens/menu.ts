import { keyFor, type Action } from "../actions";
import type { DrmTrackKind } from "../contract";
import type { IconName } from "../icons";
import type { KeyName } from "../keys";
import type { Ctx, Hint, Page } from "../page";
import type { WordKey } from "../strings";

export interface Item { name: string; value?: string; icon?: IconName; /** A sample of the colour it sets. */ tint?: string; key?: KeyName | null; on?: boolean; about?: string; /** Only names the lines after it. */ head?: boolean; run?: () => void; turn?: (d: number) => void }

export const ICON: { [a in Action]?: IconName } = {
  settings: "settings", favorites: "heart", addFav: "heart", recents: "clock", categories: "folder", guide: "guide", search: "search", programme: "list", records: "history",
  list: "list", all: "tv", chMenu: "list", menu: "home", info: "guide", none: "hide", pause: "pause", back1: "history", ahead1: "play", chNext: "swap", chPrev: "swap",
  lastChannel: "swap", restart: "refresh", audio: "audio", subs: "subs", aspect: "aspect", mini: "tv", playlists: "playlist",
};

/** Whether the picture goes to its small window beside a list. */
export const miniWord = (ctx: Ctx): string => (ctx.prefs.get().picture === "window" ? ctx.words.on : ctx.words.off);

/** A page of plain lines: the menu, the settings, the playlists, the tracks. */
export function itemsPage(ctx: Ctx, title: string, items: () => Item[], more: { hints?: Hint[]; start?: number; left?: boolean; empty?: string; over?: string; /** What is chosen stands under the name. */ two?: boolean } = {}): Page {
  let list = items();
  const at = (i: number): Item | undefined => list[i];
  const go = (i: number, d: number): void => {
    const x = at(i);
    if (!x) return;
    if (x.turn) { x.turn(d); list = items(); ctx.redraw(); } else if (d > 0 && x.run) x.run();
  };
  return {
    title: () => title,
    count: () => { list = items(); return list.length; },
    start: () => { if (more.start !== undefined) return more.start; for (let i = 0; i < list.length; i++) if ((list[i] as Item).on) return i; return 0; },
    empty: () => more.empty || ctx.words.empty,
    plain: true,
    over: more.over,
    heading: more.two ? (i) => !!(at(i) && (at(i) as Item).head) : undefined,
    get icons() { return list.some((x) => !!x.icon); },
    fill(i, row) { const x = at(i); if (!x) return; row.name = x.name; row.sub = x.value || ""; row.icon = x.icon || ""; row.tint = x.tint || ""; row.on = !!x.on; row.head = !!x.head; const colour = x.key === "red" || x.key === "green" || x.key === "yellow" || x.key === "blue";
      if (colour) row.chip = x.key as string; else row.mark = x.key ? ctx.words[`key_${x.key}` as WordKey] || "" : ""; },
    side(i, put) { const x = at(i); put({ title: x ? x.name : "", time: x && !more.two ? x.value : "", text: x ? x.about : "" }); },
    hints: () => [{ keys: ["back"], text: ctx.words.close } as Hint].concat(more.hints || [{ keys: ["ok"], text: ctx.words.choose }]),
    ok(i) { const x = at(i); if (x && x.run) x.run(); else go(i, 1); },
    left: more.left === false ? () => undefined : (i) => go(i, -1),
    right: more.left === false ? () => undefined : (i) => go(i, 1),
  };
}

/** What the menu begins with, whatever plays. */
const FIRST = ["settings", "favorites", "recents", "categories", "guide", "search"] as const;

/** [from]: the line the cursor stands on at first. */
export function menuPage(ctx: Ctx, from: (typeof FIRST)[number] = "settings"): Page {
  const w = ctx.words;
  const p = ctx.host.play();
  const line = (a: Action, name: string): Item => ({ name, icon: a === "pause" ? (p.paused ? "play" : "pause") : ICON[a], key: keyFor(ctx.prefs.get().keys, a, ctx.host.colours, ctx.prefs.get().seen), run: () => ctx.run(a) });
  const over = (run: () => void) => () => { ctx.toPicture(); run(); };
  return itemsPage(ctx, w.menu, () => {
    const out: Item[] = FIRST.map((a) => line(a, w[a]));
    if (p.id) {
      out.push(line("programme", w.programme), line("records", w.records));
      if (p.archive) out.push({ name: w.live, icon: "tv", run: over(() => ctx.host.live()) });
      out.push(line("lastChannel", w.lastChannel), line("addFav", w.addFav), line("pause", p.paused ? w.resume : w.pause), line("restart", w.restart));
      out.push(line("audio", w.audio), line("subs", w.subs), line("aspect", w.aspect));
      out.push(Object.assign(line("mini", w.mini), { value: miniWord(ctx) }));
    }
    out.push(line("playlists", w.playlists));
    out.push({ name: w.skmate, icon: "home", about: w.skmateAbout, run: () => ctx.host.leave() }, { name: w.exit, icon: "exit", run: () => ctx.host.exit() });
    return out;
  }, { left: false, start: FIRST.indexOf(from) });
}

export function playlistsPage(ctx: Ctx): Page {
  const w = ctx.words;
  return itemsPage(ctx, w.playlists, () => ctx.host.data().playlists.map((x): Item => ({ name: x.name, on: x.active, run: () => { ctx.host.playlist(x.id); ctx.run("list"); } }))
    .concat([{ name: w.reload, run: () => { ctx.host.reload(); ctx.run("list"); } }, { name: w.addPlaylist, run: () => ctx.host.settings("playlists") }]), { left: false });
}

export function tracksPage(ctx: Ctx, kind: DrmTrackKind): Page {
  const w = ctx.words;
  let list: Item[] = [];
  const page = itemsPage(ctx, kind === "audio" ? w.audio : w.subs, () => list, { left: false, empty: w.none });
  const pick = (id: string | null) => () => { ctx.host.pickTrack(kind, id); ctx.toPicture(); };
  ctx.host.tracks(kind, (tracks) => {
    list = tracks.map((x) => ({ name: x.label, on: x.on, run: pick(x.id) }));
    if (kind === "subs" && list.length > 0) list = [{ name: w.off, on: !tracks.some((x) => x.on), run: pick(null) } as Item].concat(list);
    ctx.redraw();
  });
  return page;
}
