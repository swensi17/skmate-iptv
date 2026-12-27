import type { DrmChannel, DrmProgramme } from "../contract";
import { clock, day } from "../dom";
import type { Ctx, Page } from "../page";
import { hint, tell } from "./channels";

type Item = { day: string } | { p: DrmProgramme };
const isDay = (x: Item | undefined): x is { day: string } => !!x && (x as { day?: string }).day !== undefined;

/** The days with their programmes, a dividing line before each day. */
export function byDays(list: readonly DrmProgramme[]): Item[] {
  const out: Item[] = [];
  let last = "";
  list.forEach((p) => { const d = day(p.start); if (d !== last) { out.push({ day: d }); last = d; } out.push({ p }); });
  return out;
}

/** The recordings without repeats, by name: the latest showing of each. */
export function records(list: readonly DrmProgramme[], now: number): Item[] {
  const by: Record<string, DrmProgramme> = {};
  list.forEach((p) => { if (p.archive && p.stop <= now) by[`$${p.title}`] = p; });
  return Object.keys(by).map((k) => by[k] as DrmProgramme).sort((a, b) => (a.title < b.title ? -1 : a.title > b.title ? 1 : 0)).map((p) => ({ p }));
}

/** A channel's programme with its archive; [onlyRecords]: what can be watched again, by name. */
export function programmePage(ctx: Ctx, c: DrmChannel, onlyRecords: boolean): Page {
  let items: Item[] = [];
  let known = false;
  const programme = (i: number): DrmProgramme | null => { const x = items[i]; return x && !isDay(x) ? x.p : null; };
  const nowAt = (): number => {
    const t = ctx.host.play().id === c.id ? ctx.host.moment() : Date.now();
    for (let i = 0; i < items.length; i++) { const p = programme(i); if (p && p.start <= t && t < p.stop) return i; }
    // Nothing is on at that moment: the first programme, never the day over it.
    return items.length > 1 && isDay(items[0]) ? 1 : 0;
  };
  const watch = (i: number, fromStart: boolean): void => {
    const p = programme(i);
    if (!p) return;
    const now = Date.now();
    if (p.start > now) { ctx.note(`${day(p.start)} ${clock(p.start)}  ${p.title}`); return; }
    if (p.stop > now && !fromStart) ctx.host.open(c.id, ctx.host.play().category);
    else if (!p.archive || !ctx.host.openAt(c.id, p.start, fromStart)) { ctx.note(ctx.words.noArchive); return; }
    ctx.toPicture();
  };
  const page: Page = {
    title: () => `${onlyRecords ? ctx.words.records : ctx.words.programme}. ${c.name}`,
    count: () => items.length,
    divider: (i) => isDay(items[i]),
    start: () => (onlyRecords ? 0 : nowAt()),
    empty: () => (known ? (onlyRecords ? ctx.words.noArchive : ctx.words.noGuide) : ctx.words.loading),
    fill(i, row) {
      const x = items[i];
      if (!x) return;
      if (isDay(x)) { row.num = x.day; row.head = true; return; }
      const p = x.p, now = Date.now();
      row.name = p.title;
      if (onlyRecords) row.num = day(p.start); else { row.num = clock(p.start); row.tail = p.archive ? "history" : ""; }
      row.on = p.start <= now && now < p.stop;
    },
    side(i, put) { const p = programme(i); if (p) tell(ctx, c.id, p, [1, 2, 3, 4, 5, 6, 7, 8, 9, 10].map((d) => programme(i + d)).filter((x): x is DrmProgramme => !!x), c.name, put); else put({ title: c.name }); },
    hints: () => [{ keys: ["back"], text: ctx.words.close }, hint(ctx, "info", ctx.words.about), { keys: ["ok"], text: ctx.words.watch }, { keys: ["left"], text: ctx.words.channels }],
    ok: (i) => watch(i, false),
    hold: (i) => watch(i, true),
    left: () => ctx.back(),
    find: (name) => { for (let i = 0; i < items.length; i++) { const p = programme(i); if (p && String(p.start) === name) return i; } return -1; },
    act(a) {
      if (a !== "programme" && a !== "records") return false;
      if ((a === "records") !== onlyRecords) ctx.swap(programmePage(ctx, c, a === "records")); else ctx.back();
      return true;
    },
  };
  ctx.host.day(c.id, (list) => {
    const on = programme(ctx.row());
    known = true;
    items = onlyRecords ? records(list, Date.now()) : byDays(list);
    ctx.redraw(page, on ? String(on.start) : "");
  });
  return page;
}
