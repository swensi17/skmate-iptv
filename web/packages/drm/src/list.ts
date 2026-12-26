import { el, flag, show, text } from "./dom";
import type { Place } from "./fit";
import type { IconName } from "./icons";

/** What one row shows. The same object is filled again for every row: no garbage while a key is held. */
export interface Row {
  num: string; logo: string; name: string; sub: string; mark: string;
  /** Marks before the words and at the end of the row, and a round sample of a colour there. */
  icon: IconName | ""; tail: IconName | ""; tint: string;
  /** 0..1 of the programme on air; below 0 for no meter. */
  part: number;
  /** A coloured key drawn at the end of the row ("red"). */
  chip: string;
  /** The channel that plays. */
  on: boolean;
  /** A line that only divides (a day): the cursor passes over it. */
  head: boolean;
}
export const emptyRow = (): Row => ({ num: "", logo: "", name: "", sub: "", mark: "", icon: "", tail: "", tint: "", chip: "", part: -1, on: false, head: false });

interface Line { box: HTMLElement; num: HTMLElement; logo: HTMLElement; body: HTMLElement; name: HTMLElement; sub: HTMLElement; mark: HTMLElement; meter: HTMLElement; done: HTMLElement; src: string; want: string }

/**
 * Logos are asked for once the list has rested this long. Every step of a held key puts it off: eighteen pictures read in
 * the middle of a hold are two or three dropped frames.
 */
const LOGO_REST_MS = 160;

/** Rows a held key writes in one frame when it turns a page: the whole page at once is a dropped frame on a TV. */
const AT_ONCE = 2;

/** Arabic, Indian and Thai letters reach far under the line: in a dense row they are a little smaller, or their feet are cut. */
const DEEP = /[\u0600-\u0eff]/;

/** The page a place is on begins here. */
export const pageOf = (at: number, lines: number): number => Math.floor(Math.max(0, at) / lines) * lines;

/**
 * The list that turns by pages: as many rows on the page as fit and never more, whatever the length of the list. A
 * step inside the page moves a colour from one row to another; only a new page writes the rows again.
 */
export function makeList(parent: HTMLElement, fill: (i: number, row: Row) => void) {
  const root = el("d-list", parent);
  const empty = el("d-empty", root);
  empty.setAttribute("dir", "auto");
  const scroll = el("d-scroll", root);
  const thumb = el("", scroll, "b");
  const row = emptyRow();
  let lines: Line[] = [];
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
  /** Letters in the longest number: five figures need more room than three. */
  let figures = 3;
  /** Pixels of a letter's em, and of the row's ground past its first word. */
  let em = 16, pad = 0;
  let timer: ReturnType<typeof setTimeout> | null = null;
  /** The page being written in pieces; another one takes its place. */
  let writing = 0;

  const line = (): Line => {
    const box = el("d-row", root);
    const num = el("d-num", box);
    const logo = el("d-logo", box);
    const body = el("d-text", box);
    body.setAttribute("dir", "auto");
    const name = el("d-name", body, "span");
    const sub = el("d-sub", body, "span");
    const mark = el("d-mark", box);
    const meter = el("d-meter", box);
    return { box, num, logo, body, name, sub, mark, meter, done: el("", meter, "b"), src: "", want: "" };
  };
  const rest = (): void => { if (timer !== null) clearTimeout(timer); timer = setTimeout(loadLogos, LOGO_REST_MS); };
  const loadLogos = (): void => {
    timer = null;
    lines.forEach((l) => {
      if (l.src === l.want) return;
      l.src = l.want;
      if (l.want) l.logo.className = "d-logo art";
      l.logo.style.backgroundImage = l.want ? `url("${l.want.replace(/["\\\n]/g, encodeURIComponent)}")` : "none";
    });
  };
  const place = (l: Line): void => {
    // From the left: the number, the logo, the words; what is not shown gives its room away.
    const wide = figures * 0.64, x = numbers ? wide + 0.45 : 0, pics = logos && art && seen;
    const px = (n: number): string => `${pad + Math.round(n * em)}px`;
    l.num.style.left = px(0); l.num.style.width = `${wide}em`;
    show(l.num, numbers);
    show(l.logo, pics || icons);
    l.logo.style.left = px(x);
    l.meter.style.left = l.body.style.left = px(x + (icons ? 1.65 : pics ? 2.15 : 0));
  };
  const write = (l: Line, i: number): void => {
    const inside = i < count;
    show(l.box, inside);
    if (!inside) { l.want = ""; return; }
    row.num = row.logo = row.name = row.sub = row.mark = row.chip = row.icon = row.tail = row.tint = ""; row.part = -1; row.on = row.head = false;
    fill(i, row);
    text(l.num, row.num); text(l.name, row.name); text(l.sub, row.sub ? `  ${row.sub}` : ""); text(l.mark, row.chip ? "\u00a0" : row.mark);
    const cls = row.chip ? `d-mark d-key k-${row.chip}` : row.tint ? "d-mark d-swatch" : row.tail ? `d-mark d-ic d-i-${row.tail}` : "d-mark";
    if (l.mark.className !== cls) l.mark.className = cls;
    if (l.mark.style.backgroundColor || row.tint) l.mark.style.backgroundColor = row.tint;
    flag(l.box, "deep", DEEP.test(row.name) || DEEP.test(row.sub));
    flag(l.box, "on", row.on); flag(l.box, "head", row.head);
    const wide = row.part >= 0;
    flag(l.box, "wide", wide); flag(l.box, "marked", !!row.chip || row.mark.length > 1); flag(l.box, "value", !wide && !!row.sub); flag(l.box, "dot", !!(row.tail || row.tint));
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
  /** The rows of the page, from the end the cursor comes in at: [some] of them now, the rest over the next frames. */
  const rows = (some: number): void => {
    const mine = ++writing;
    const all = lines.slice(), first = top, down = at - top < all.length / 2;
    let done = 0;
    const piece = (): void => {
      if (mine !== writing) return;
      for (let i = 0; i < some && done < all.length; i++, done++) {
        const k = down ? done : all.length - 1 - done;
        write(all[k] as Line, first + k);
      }
      if (done < all.length) { requestAnimationFrame(piece); return; }
      const any = !art || all.some((l) => !!l.want);
      if (any !== seen) { seen = any; lines.forEach(place); }
    };
    piece();
  };
  const draw = (held = false): void => {
    const n = lines.length || 1;
    top = pageOf(at, n);
    rows(held ? AT_ONCE : n);
    rest();
    show(scroll, count > n);
    if (count > n) { thumb.style.height = `${Math.max(4, (n / count) * 100)}%`; thumb.style.top = `${Math.min(96, (top / count) * 100)}%`; }
  };
  const mark = (): void => {
    const next = count > 0 ? lines[at - top] || null : null;
    if (picked === next) return;
    if (picked) flag(picked.box, "pick", false);
    if (next) flag(next.box, "pick", true);
    picked = next;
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
      while (lines.length < n) lines.push(line());
      while (lines.length > n) { const l = lines.pop() as Line; root.removeChild(l.box); }
      lines.forEach((l, k) => {
        const s = l.box.style;
        s.top = `${k * h}px`; s.height = `${h}px`; s.lineHeight = `${h}px`; s.fontSize = `${em}px`;
        place(l);
      });
      picked = null;
      lines.forEach((l) => flag(l.box, "pick", false));
    },
    /** Another list, or the same one with other rows. */
    set(n: number, cursor: number, words: string, plain: boolean, withArt = true, counted = withArt, withIcons = false): void {
      count = n;
      at = Math.max(0, Math.min(n - 1, cursor));
      // A list without logos has times or dates there: "08:00", "25.12".
      const long = counted ? String(n).length : 5;
      if (numbers === plain || art !== withArt || icons !== withIcons || (!plain && long !== figures)) { numbers = !plain; art = withArt; icons = withIcons; figures = long; lines.forEach(place); }
      text(empty, n === 0 ? words : "");
      draw(); mark();
    },
    move(to: number, held = false): void {
      if (count === 0) return;
      at = Math.max(0, Math.min(count - 1, to));
      if (pageOf(at, lines.length) !== top) draw(held); else if (held && timer !== null) rest();
      mark();
    },
    /** The rows on the screen again, in place: their programmes came in. */
    refresh(): void { if (count > 0) draw(); },
    get at(): number { return at; },
    get count(): number { return count; },
    get lines(): number { return lines.length; },
    /** First and last row on the page. */
    range(): [number, number] { return [top, Math.min(count, top + lines.length) - 1]; },
    /** The row under [y] pixels from the list's top (a pointer). */
    rowAt(y: number): number { const h = lines[0] ? lines[0].box.offsetHeight : 1; const i = top + Math.floor(y / h); return i < count ? i : -1; },
    stop(): void { writing++; if (timer !== null) clearTimeout(timer); },
  };
}
export type List = ReturnType<typeof makeList>;
