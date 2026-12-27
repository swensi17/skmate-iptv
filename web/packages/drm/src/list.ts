import { el, flag, show, text } from "./dom";
import type { Place } from "./fit";
import type { IconName } from "./icons";

/** What one row shows. The same object is filled again for every row: no garbage while a key is held. */
export interface Row {
  num: string; logo: string; name: string; sub: string; mark: string;
  /** Marks before the words and at the end of the row, and a round sample of a colour there. */
  icon: IconName | ""; tail: IconName | ""; tint: string;
  /** Days of the archive: a tag with the clock and the number, as in the first design. */
  days: number;
  /** 0..1 of the programme on air; below 0 for no meter. */
  part: number;
  /** A coloured key drawn at the end of the row ("red"). */
  chip: string;
  /** The channel that plays. */
  on: boolean;
  /** A line that only divides (a day): the cursor passes over it. */
  head: boolean;
}
export const emptyRow = (): Row => ({ num: "", logo: "", name: "", sub: "", mark: "", icon: "", tail: "", tint: "", chip: "", days: 0, part: -1, on: false, head: false });

interface Line { box: HTMLElement; num: HTMLElement; logo: HTMLElement; body: HTMLElement; name: HTMLElement; sub: HTMLElement; mark: HTMLElement; meter: HTMLElement; done: HTMLElement; src: string; want: string; look: string }

/**
 * Logos are asked for once the list has rested this long. Every step of a held key puts it off: eighteen pictures read in
 * the middle of a hold are two or three dropped frames.
 */
const LOGO_REST_MS = 160;

/** Rows of the next page written in one frame, out of sight, while the cursor is still on this one. */
const AT_ONCE = 2;

/** One page of rows. Two of them lie on each other: one is seen, the other is written for the turn to come. */
interface Leaf { box: HTMLElement; lines: Line[]; /** The first row it was written for, below 0 for none, and how many are written. */ top: number; done: number }

/** Arabic, Indian and Thai letters reach far under the line: in a dense row they are a little smaller, or their feet are cut. */
const DEEP = /[\u0600-\u0eff]/;

/** A row that holds two lines, and one that only names those after it, as parts of a plain row's height. */
export type Units = (i: number) => number;
/** Where the pages begin when rows differ in height: a heading never ends a page. */
export function pagesOf(count: number, room: number, units: Units, head: (i: number) => boolean): number[] {
  const out = [0];
  for (let i = 0, used = 0; i < count; i++) {
    const need = units(i) + (head(i) && i + 1 < count ? units(i + 1) : 0);
    if (used > 0 && used + need > room) { out.push(i); used = 0; }
    used += units(i);
  }
  return out;
}

/** The page a place is on begins here. */
export const pageOf = (at: number, lines: number): number => Math.floor(Math.max(0, at) / lines) * lines;
/**
 * The page to show for a place, [was] being the one on the screen: that one while the place is on it. The last page is
 * full like all the others: it ends with the last row, no empty room is left under it.
 */
export function topOf(at: number, was: number, lines: number, count: number): number {
  const last = Math.max(0, count - lines);
  if (at >= was && at < was + lines && (was === last || (was >= 0 && was < last && was % lines === 0))) return was;
  return Math.min(pageOf(at, lines), last);
}
/** The same for rows that differ in height: from this row on they fill the room to the last one. */
export function lastOf(count: number, room: number, units: Units): number {
  let from = count;
  for (let used = 0; from > 0 && used + units(from - 1) <= room; from--) used += units(from - 1);
  return Math.min(from, Math.max(0, count - 1));
}

/**
 * The list that turns by pages: as many rows on the page as fit and never more, whatever the length of the list. A
 * step inside the page moves a colour from one row to another, and the page the cursor goes to is written meanwhile, so
 * its turn is one frame whatever the TV: rows changing one after another under a held key read as a stutter.
 */
export function makeList(parent: HTMLElement, fill: (i: number, row: Row) => void) {
  const root = el("d-list", parent);
  const empty = el("d-empty", root);
  empty.setAttribute("dir", "auto");
  const scroll = el("d-scroll", root);
  const thumb = el("", scroll, "b");
  const row = emptyRow();
  const leaf = (): Leaf => ({ box: el("d-page", root), lines: [], top: -1, done: 0 });
  let front = leaf(), back = leaf();
  back.box.style.visibility = "hidden";
  let lines = front.lines;
  /** Both pages' rows, for what they have in common. */
  const every = (f: (l: Line) => void): void => { front.lines.forEach(f); back.lines.forEach(f); };
  /** The way the cursor went last. */
  let way = 1;
  let count = 0;
  let at = 0;
  let top = -1;
  let picked: Line | null = null;
  let logos = true;
  /** The rows of this page have logos: without them their room goes to the words. */
  let art = true;
  /** A page of channels without a single logo gives their room to the words too. */
  let seen = true;
  let numbers = true;
  /** The rows begin with a mark. */
  let icons = false;
  /** Letters in the longest number of this page: a list of thousands keeps no empty room before its first hundred. */
  let figures = 3;
  /** The numbers are places in the list, not times. */
  let placed = true;
  /** Pixels of a letter's em, and of the row's ground past its first word. */
  let em = 16, pad = 0;
  /** A plain row, pixels. */
  let high = 1;
  /** Rows of two lines under headings: which are headings, and the pages they make. */
  let heads: ((i: number) => boolean) | null = null;
  let starts: number[] = [0];
  /** Where the last of them begins so that it is full, and how high a plain row is there. */
  let last = 0;
  const paged = (): void => {
    const n = lines.length || 1;
    starts = pagesOf(count, n, units, heads as (i: number) => boolean);
    last = starts.length > 1 ? lastOf(count, n, units) : 0;
  };
  let timer: ReturnType<typeof setTimeout> | null = null;
  /** The next page is being written in pieces; another one takes its place. */
  let writing = 0, busy = false;

  const line = (parent: HTMLElement): Line => {
    const box = el("d-row", parent);
    const num = el("d-num", box);
    const logo = el("d-logo", box);
    const body = el("d-text", box);
    body.setAttribute("dir", "auto");
    const name = el("d-name", body, "span");
    const sub = el("d-sub", body, "span");
    const mark = el("d-mark", box);
    const meter = el("d-meter", box);
    return { box, num, logo, body, name, sub, mark, meter, done: el("", meter, "b"), src: "", want: "", look: "" };
  };
  const rest = (): void => { if (timer !== null) clearTimeout(timer); timer = setTimeout(loadLogos, LOGO_REST_MS); };
  const loadLogos = (): void => {
    timer = null;
    prepare();
    lines.forEach(picture);
    if (!busy) ahead();
  };
  const picture = (l: Line): void => {
    if (l.src === l.want) return;
    l.src = l.want;
    if (l.want && l.logo.className !== "d-logo art") l.logo.className = "d-logo art";
    l.logo.style.backgroundImage = l.want ? `url("${l.want.replace(/["\\\n]/g, encodeURIComponent)}")` : "none";
  };
  /** The next page's logos, once the list has rested on this one: it turns with them in place. */
  const ahead = (): void => { if (timer === null && back.top >= 0 && back.done >= back.lines.length) back.lines.forEach(picture); };
  const place = (l: Line): void => {
    // From the left: the number, the logo, the words; what is not shown gives its room away.
    const wide = figures * 0.64, x = numbers ? wide + 0.4 : 0, pics = logos && art && seen;
    const px = (n: number): string => `${pad + Math.round(n * em)}px`;
    l.num.style.left = px(0); l.num.style.width = `${wide}em`;
    show(l.num, numbers);
    show(l.logo, pics || icons);
    l.logo.style.left = px(x);
    l.meter.style.left = l.body.style.left = px(x + (icons ? (heads ? 2.1 : 1.65) : pics ? 2.15 : 0));
  };
  const units = (i: number): number => (heads && !heads(i) ? 2 : 1);
  const begin = (i: number): number => {
    if (!heads) return topOf(i, top, lines.length || 1, count);
    if ((top === last || starts.indexOf(top) >= 0) && i >= top && i < top + onPage()) return top;
    let from = 0;
    starts.forEach((s) => { if (s <= i) from = s; });
    return from === starts[starts.length - 1] ? last : from;
  };
  /** Rows on the page. */
  const onPage = (): number => { if (!heads) return lines.length || 1; if (top === last) return count - top; const k = starts.indexOf(top), end = starts[k + 1]; return (end === undefined ? count : end) - top; };
  /** A row's place: [y] and its height, in plain rows. */
  const shape = (l: Line, y: number, u: number, one = high): void => {
    const s = l.box.style, from = Math.round(y * one);
    s.top = `${from}px`; s.height = `${Math.round((y + u) * one) - from}px`; s.lineHeight = `${Math.floor(one)}px`; s.fontSize = `${em}px`;
    flag(l.box, "two", u === 2);
  };
  /** A row of two lines can leave the room of one under the last page: its rows share it. */
  const step = (): number => {
    if (!heads || top !== last || last === 0) return high;
    let used = 0;
    for (let i = top; i < count; i++) used += units(i);
    return (high * lines.length) / used;
  };
  const stand = (): void => {
    const one = step();
    let y = 0;
    lines.forEach((l, k) => { const u = heads && top + k < count ? units(top + k) : 1; shape(l, y, u, one); y += u; });
  };
  const write = (l: Line, i: number): void => {
    const inside = i < count && (!heads || i < top + onPage());
    show(l.box, inside);
    if (!inside) { l.want = ""; return; }
    row.num = row.logo = row.name = row.sub = row.mark = row.chip = row.icon = row.tail = row.tint = ""; row.part = -1; row.days = 0; row.on = row.head = false;
    fill(i, row);
    text(l.num, row.num); text(l.name, row.name); text(l.sub, row.sub ? `  ${row.sub}` : ""); text(l.mark, row.chip ? "\u00a0" : row.days ? String(row.days) : row.mark);
    const cls = row.days ? "d-mark d-days" : row.chip ? `d-mark d-key k-${row.chip}` : row.tint ? "d-mark d-swatch" : row.tail ? `d-mark d-ic d-i-${row.tail}` : "d-mark";
    if (l.mark.className !== cls) l.mark.className = cls;
    if (l.mark.style.backgroundColor || row.tint) l.mark.style.backgroundColor = row.tint;
    const wide = row.part >= 0;
    // One write for all of them: eight, a row at a time, were a third of a page's turn.
    const look = `${DEEP.test(row.name) || DEEP.test(row.sub) ? " deep" : ""}${row.on ? " on" : ""}${row.head ? " head" : ""}${wide ? " wide" : row.sub ? " value" : ""}${row.days > 0 ? " tagged" : ""}${row.chip || row.mark.length > 1 ? " marked" : ""}${row.tail || row.tint || row.mark.length === 1 ? " dot" : ""}${heads && !row.head && !row.sub ? " solo" : ""}`;
    if (look !== l.look) { l.look = look; l.box.className = `d-row${look}${l.box.classList.contains("two") ? " two" : ""}${l === picked ? " pick" : ""}`; }
    if (heads) {
      l.body.style.left = `${pad + (row.head || !icons ? 0 : Math.round(2.1 * em))}px`;
      show(l.logo, !row.head && icons);
    }
    show(l.meter, wide);
    if (wide) l.done.style.width = `${Math.round(row.part * 100)}%`;
    l.want = logos ? row.logo : "";
    if (l.want !== l.src || !l.want) {
      const art1 = row.icon ? `d-logo d-ic d-i-${row.icon}` : "d-logo", picture = row.icon ? "" : "none";
      l.src = "";
      if (l.logo.className !== art1) l.logo.className = art1;
      if (l.logo.style.backgroundImage !== picture) l.logo.style.backgroundImage = picture;
    }
  };
  /** The page after this one the way the cursor goes, below 0 where there is none. */
  const next = (): number => {
    const n = lines.length || 1;
    if (heads || count <= n) return -1;
    if (way > 0) return top + n < count ? topOf(top + n, top, n, count) : -1;
    return top > 0 ? topOf(top - 1, top, n, count) : -1;
  };
  const stale = (): void => { back.top = -1; back.done = 0; writing++; busy = false; };
  /** Writes [some] more rows of the page out of sight. */
  const more = (some: number): void => {
    for (let i = 0; i < some && back.done < back.lines.length; i++, back.done++) write(back.lines[back.done] as Line, back.top + back.done);
  };
  const prepare = (): void => {
    const to = next();
    if (to < 0) return;
    if (back.top !== to) { stale(); back.top = to; }
    if (busy || back.done >= back.lines.length) return;
    const mine = ++writing;
    busy = true;
    const piece = (): void => {
      if (mine !== writing) return;
      more(AT_ONCE);
      if (back.done < back.lines.length) requestAnimationFrame(piece); else { busy = false; ahead(); }
    };
    requestAnimationFrame(piece);
  };
  /** The other page is seen from now on, whole; what of it was not written yet is written first. */
  const turn = (to: number): void => {
    if (back.top !== to) { stale(); back.top = to; }
    more(back.lines.length);
    const was = front;
    front = back; back = was; lines = front.lines;
    front.box.style.visibility = ""; back.box.style.visibility = "hidden";
    stale();
  };
  /** [turned]: only the page is another one, its rows are what they were. */
  const draw = (turned = false): void => {
    const n = lines.length || 1;
    top = begin(at);
    if (heads) stand();
    if (numbers && placed) { const long = Math.max(2, String(Math.min(count, top + n)).length); if (long !== figures) { figures = long; every(place); } }
    if (turned && !heads) turn(top); else { stale(); lines.forEach((l, k) => write(l, top + k)); }
    const any = !art || lines.some((l) => !!l.want);
    if (any !== seen) { seen = any; every(place); }
    rest();
    const page = onPage();
    show(scroll, count > page);
    if (count > page) { thumb.style.height = `${Math.max(4, (page / count) * 100)}%`; thumb.style.top = `${Math.min(96, (top / count) * 100)}%`; }
  };
  const mark = (): void => {
    const to = count > 0 ? lines[at - top] || null : null;
    if (picked === to) return;
    if (picked) flag(picked.box, "pick", false);
    if (to) flag(to.box, "pick", true);
    picked = to;
  };
  return {
    root,
    /** [n] rows of [h] whole pixels: the list is exactly as high as they are. [letters]: their share of a row. */
    size(n: number, h: number, where: Place, withLogos: boolean, letters = 0.66): void {
      logos = withLogos;
      // The words begin where the heading does: the colour of a row reaches a little to the left of them.
      em = Math.round(h * letters); pad = Math.min(where.x, Math.round(h * 0.2));
      const r = root.style;
      r.left = `${where.x - pad}px`; r.top = `${where.y}px`; r.width = `${where.w + pad}px`; r.height = `${where.h}px`;
      high = h;
      [front, back].forEach((p) => {
        while (p.lines.length < n) p.lines.push(line(p.box));
        while (p.lines.length > n) { const l = p.lines.pop() as Line; p.box.removeChild(l.box); }
        p.lines.forEach((l, k) => { shape(l, k, 1); place(l); flag(l.box, "pick", false); });
      });
      stale();
      if (heads) paged();
      picked = null;
    },
    /** Another list, or the same one with other rows. */
    set(n: number, cursor: number, words: string, plain: boolean, withArt = true, counted = withArt, withIcons = false, headings: ((i: number) => boolean) | null = null): void {
      count = n;
      const other = !!heads !== !!headings;
      heads = headings;
      if (heads) paged();
      if (other) { top = 0; stand(); every(place); if (!heads) back.lines.forEach((l, k) => shape(l, k, 1)); }
      at = Math.max(0, Math.min(n - 1, cursor));
      // A list without logos has times or dates there: "08:00", "25.12".
      placed = counted;
      const long = counted ? figures : 5;
      if (numbers === plain || art !== withArt || icons !== withIcons || (!plain && long !== figures)) { numbers = !plain; art = withArt; icons = withIcons; figures = long; every(place); }
      way = 1;
      text(empty, n === 0 ? words : "");
      draw(); mark();
    },
    move(to: number, held = false): void {
      if (count === 0) return;
      const was = at;
      at = Math.max(0, Math.min(count - 1, to));
      if (at !== was) way = at > was ? 1 : -1;
      if (begin(at) !== top) draw(true); else if (held && timer !== null) rest();
      mark(); prepare();
    },
    /** The rows on the screen again, in place: their programmes came in. */
    refresh(): void { if (count > 0) draw(); },
    get at(): number { return at; },
    get count(): number { return count; },
    get lines(): number { return lines.length; },
    /** Rows on this page. */
    get page(): number { return onPage(); },
    /** First and last row on the page. */
    range(): [number, number] { return [top, Math.min(count, top + onPage()) - 1]; },
    /** The page that is written ahead, for its programmes to be asked in time; null where there is none. */
    ahead(): [number, number] | null { const to = next(); return to < 0 ? null : [to, Math.min(count, to + lines.length) - 1]; },
    /** The row under [y] pixels from the list's top (a pointer). */
    rowAt(y: number): number { const h = high; let i = top + Math.floor(y / h);
      if (heads) { let left = y / step(); i = top; while (i < top + onPage() && left >= units(i)) left -= units(i++); if (i >= top + onPage() || heads(i)) return -1; }
      return i < count ? i : -1; },
    stop(): void { stale(); if (timer !== null) clearTimeout(timer); },
  };
}
export type List = ReturnType<typeof makeList>;
