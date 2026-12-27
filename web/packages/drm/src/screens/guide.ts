import type { DrmChannel, DrmProgramme } from "../contract";
import { clock, day, el, flag, show, text } from "../dom";
import { topOf } from "../list";
import type { Ctx, Page, Room } from "../page";
import { makeReader, type Reader } from "../reader";
import { makeTicker, type Ticker } from "../ticker";
import { channelMenu } from "./channel";
import { categoryOf, channelAt, hint, indexIn, sizeOf } from "./channels";

const HALF = 1800000, HOUR = 3600000, DAY = 24 * HOUR;
/** Asked for once the cursor has rested this long. */
const ASK_MS = 90;
const AHEAD = 47 * HOUR;

interface Cell { box: HTMLElement; p: DrmProgramme | null; from: number; to: number }
interface Line { box: HTMLElement; logo: HTMLElement; src: string; days: HTMLElement; name: HTMLElement; track: HTMLElement; cells: Cell[]; used: number; i: number }
interface Kept { from: number; to: number; list: readonly DrmProgramme[] }

/**
 * The guide as a table: channels from top to bottom, hours from left to right. Only what is on the screen is on the
 * page, in cells used over and over; a step inside the window moves a colour and nothing else.
 */
export function guidePage(ctx: Ctx, key: string): Page {
  const w = ctx.words;
  const cat = () => categoryOf(ctx, key);
  const channel = (i: number): DrmChannel | undefined => channelAt(ctx, cat(), i);
  let root: HTMLElement | null = null, hours: HTMLElement[] = [], nowLine: HTMLElement, title: HTMLElement, time: HTMLElement, story: Reader, timeLine: Ticker;
  let lines: Line[] = [];
  let span = 4 * HALF;
  /** Room for the channels' pictures: not on an upright phone. */
  let wide = true;
  let at = Math.max(0, indexIn(ctx, cat(), ctx.host.play().id));
  let top = 0;
  let t = Date.now(), left = Math.floor(t / HALF) * HALF;
  let picked: Cell | null = null;
  const kept: Record<string, Kept> = {};
  let timer: ReturnType<typeof setTimeout> | null = null;
  let turn = 0;
  /** The programme the words under the table are about, and the words. */
  let told = "", said = "";

  const cellAt = (l: Line, moment: number): Cell | null => { for (let k = 0; k < l.used; k++) { const c = l.cells[k] as Cell; if (c.from <= moment && moment < c.to) return c; } return null; };
  const cell = (l: Line, p: DrmProgramme | null, from: number, to: number, words: string): void => {
    let c = l.cells[l.used];
    if (!c) { const box = el("d-cell", l.track); box.setAttribute("dir", "auto"); c = { box, p, from, to }; l.cells.push(c); }
    l.used++;
    c.p = p; c.from = from; c.to = to;
    const a = Math.max(from, left), b = Math.min(to, left + span), s = c.box.style;
    s.left = `${((a - left) / span) * 100}%`; s.width = `${((b - a) / span) * 100}%`;
    const now = Date.now(), cls = `d-cell${p && from <= now && now < to ? " now" : ""}${p && p.archive ? " kept" : ""}`;
    if (c.box.className !== cls) c.box.className = cls;
    text(c.box, words); show(c.box, true);
  };
  const write = (l: Line, i: number): void => {
    const c = channel(i);
    l.i = i;
    show(l.box, !!c);
    l.used = 0;
    if (c) {
      text(l.name, c.name);
      const kept1 = wide && c.days > 0;
      text(l.days, kept1 ? String(c.days) : ""); show(l.days, kept1); flag(l.box, "tagged", kept1);
      if (l.src !== c.logo) { l.src = ""; l.logo.className = "d-logo"; l.logo.style.backgroundImage = "none"; }
      const k = kept[`$${c.id}`], list = k ? k.list : [];
      let end = left;
      for (let n = 0; n < list.length; n++) {
        const p = list[n] as DrmProgramme;
        if (p.stop <= end || p.start >= left + span) continue;
        if (p.start > end) cell(l, null, end, p.start, "");
        // Two showings of one hour in the guide: the later starts where the one before has ended.
        cell(l, p, Math.max(p.start, end > left ? end : p.start), p.stop, p.title);
        end = p.stop;
      }
      if (end < left + span) cell(l, null, end, left + span, end === left && k ? w.noGuide : "");
    }
    for (let n = l.used; n < l.cells.length; n++) show((l.cells[n] as Cell).box, false);
  };
  /** The channels' pictures, once the cursor rests; a page without a single one gives their room to the names. */
  const pictures = (): void => {
    lines.forEach((l) => {
      const c = channel(l.i), src = (c && wide && ctx.prefs.get().logos && c.logo) || "";
      if (l.src === src) return;
      l.src = src;
      l.logo.className = src ? "d-logo art" : "d-logo";
      l.logo.style.backgroundImage = src ? `url("${src.replace(/["\\\n]/g, encodeURIComponent)}")` : "none";
    });
  };
  const tell = (c: DrmChannel | undefined, p: DrmProgramme | null): void => {
    const mine = ++turn;
    text(title, p ? p.title : c ? c.name : "");
    const when = p ? `${c ? c.name : ""}   ${day(p.start)}  ${clock(p.start)} - ${clock(p.stop)}` : "";
    text(timeLine.inner, when); if (!ctx.host.weak) timeLine.run(when);
    const about = c && p ? `${c.id} ${p.start}` : "";
    const say = (x: string): void => { said = x; story.set(x); size(); };
    if (about !== told || !about) { told = about; say(""); }
    if (c && p) ctx.host.details(c.id, p, (d) => { if (mine === turn && root && d.text && d.text !== said) say(d.text); });
  };
  const mark = (): void => {
    const l = lines[at - top], next = l ? cellAt(l, t) : null;
    if (picked && picked !== next) picked.box.classList.remove("pick");
    if (next) next.box.classList.add("pick");
    picked = next;
    lines.forEach((x) => { const cls = `d-g-name${x === l ? " pick" : ""}`; if (x.name.className !== cls) x.name.className = cls; flag(x.box, "pick", x === l); });
    if (timer !== null) clearTimeout(timer);
    timer = setTimeout(rest, ASK_MS);
  };
  /** What a resting cursor asks for: the programmes of the rows, then the words about the one it is on. */
  const rest = (): void => {
    timer = null;
    if (!root) return;
    pictures();
    const want: string[] = [];
    lines.forEach((l) => { const c = channel(l.i), k = c && kept[`$${c.id}`]; if (c && (!k || k.from > left || k.to < left + span)) want.push(c.id); });
    if (want.length) {
      const a = left - 2 * HOUR, b = left + span + 4 * HOUR;
      ctx.host.grid(want, a, b, (id, list) => {
        if (!root) return;
        kept[`$${id}`] = { from: a, to: b, list };
        lines.forEach((l) => { const c = channel(l.i); if (c && c.id === id) { write(l, l.i); if (l.i === at) { mark(); } } });
      });
    }
    tell(channel(at), picked ? picked.p : null);
  };
  const draw = (): void => {
    const n = Math.max(1, lines.length), size1 = sizeOf(ctx, cat());
    at = Math.max(0, Math.min(size1 - 1, at));
    top = topOf(at, top, n, size1);
    if (picked) picked.box.classList.remove("pick");
    picked = null;
    hours.forEach((h, k) => { text(h, clock(left + k * HALF)); show(h, k * HALF < span); h.style.left = `${((k * HALF) / span) * 100}%`; });
    lines.forEach((l, k) => write(l, top + k));
    flag(root as HTMLElement, "pics", wide && ctx.prefs.get().logos && lines.some((l) => { const c = channel(l.i); return !!c && !!c.logo; }));
    const now = Date.now();
    show(nowLine, now > left && now < left + span);
    nowLine.style.left = `${((now - left) / span) * 100}%`;
    mark();
  };
  let words1: Room | null = null, em = 1;
  const size = (): void => { if (words1) story.fit(words1.h - title.offsetHeight - time.offsetHeight - Math.round(0.6 * em), Math.round(1.49 * em), 0); };
  const vertical = (d: number, held: boolean, page: boolean): void => {
    const n = sizeOf(ctx, cat());
    if (n === 0) return;
    let to = at + d;
    if (to < 0) to = held || page ? 0 : n - 1; else if (to >= n) to = held || page ? n - 1 : 0;
    const was = top;
    at = to;
    if (topOf(at, was, lines.length, n) !== was) draw(); else mark();
  };
  const horizontal = (d: number): void => {
    const now = Date.now(), c = channel(at);
    const to = d > 0 ? (picked ? picked.to : left + span) : (picked ? picked.from : left) - 1;
    const first = now - Math.max(1, c ? c.days : 0) * DAY;
    if (to < first || to > now + AHEAD) return;
    t = to;
    if (t >= left + span || t < left) { left = Math.floor((d > 0 ? t : t - span + HALF) / HALF) * HALF; draw(); } else mark();
  };
  const ok = (): void => {
    const c = channel(at), p = picked ? picked.p : null, now = Date.now();
    if (!c) return;
    if (p && p.start > now) { ctx.note(`${day(p.start)} ${clock(p.start)}  ${p.title}`); return; }
    if (!p || p.stop > now) ctx.host.open(c.id, key);
    else if (!p.archive || !ctx.host.openAt(c.id, p.start, false)) { ctx.note(w.noArchive); return; }
    ctx.toPicture();
  };
  return {
    title: () => { const c = cat(); return c.label ? `${w.guide}. ${c.label}` : w.guide; },
    count: () => 0, start: () => 0, empty: () => "", plain: true, fill: () => undefined, side: () => undefined,
    hints: () => [{ keys: ["back"], text: w.close }, { keys: ["ok"], text: w.watch }, hint(ctx, "menu", w.menu)],
    ok,
    act(a) { const c = channel(at); if (a === "chMenu" && c) ctx.open(channelMenu(ctx, c, key)); else if (a === "guide") ctx.back(); else return false; return true; },
    own: {
      /** Into [r]: a line of hours, the rows, the words about the programme under them. */
      fit(parent, r, em1) {
        em = em1;
        if (!root) {
          root = el("d-grid", parent);
          const bar = el("d-g-hours", root);
          hours = [0, 1, 2, 3].map(() => el("", bar));
          const words = el("d-g-words", root);
          title = el("d-s-title", words); time = el("d-s-time", words); timeLine = makeTicker(time); story = makeReader(words, "d-s-text", ctx.host.weak);
          title.setAttribute("dir", "auto");
          const over = el("d-g-over", root);
          nowLine = el("d-g-now", over);
        }
        const g = root as HTMLElement, s = g.style, px = (n: number): number => Math.round(n * em);
        s.left = `${r.x}px`; s.top = `${r.y}px`; s.width = `${r.w}px`; s.height = `${r.h}px`;
        wide = r.w >= r.h; span = (wide ? 4 : 2) * HALF;
        const head = px(1.5), under = Math.min(px(9.8), Math.round(r.h * 0.36)), room = r.h - head - under;
        const n = Math.max(1, Math.min(9, Math.floor(room / px(2.3)))), high = Math.floor(room / n);
        while (lines.length < n) { const box = el("d-g-row", g); const name = el("d-g-name", box), logo = el("d-logo", box), days = el("d-days", box), track = el("d-g-track", box); name.setAttribute("dir", "auto"); lines.push({ box, logo, src: "", days, name, track, cells: [], used: 0, i: -1 }); }
        while (lines.length > n) g.removeChild((lines.pop() as Line).box);
        lines.forEach((l, k) => { const b = l.box.style; b.top = `${head + k * high}px`; b.height = `${high}px`; b.lineHeight = `${high - 2}px`; });
        const f = title.parentNode as HTMLElement;
        words1 = { x: 0, y: head + n * high, w: r.w, h: r.h - head - n * high };
        f.style.top = `${words1.y}px`; f.style.height = `${words1.h}px`;
        (nowLine.parentNode as HTMLElement).style.top = `${head}px`; (nowLine.parentNode as HTMLElement).style.height = `${n * high}px`;
        draw();
      },
      key(k, held) {
        if (k === "up" || k === "down") vertical(k === "up" ? -1 : 1, held, false);
        else if (k === "chUp" || k === "chDown") vertical(k === "chUp" ? -lines.length : lines.length, held, true);
        else if (k === "left" || k === "right") horizontal(k === "left" ? -1 : 1);
        else if (k === "rewind" || k === "forward") { const by = (k === "rewind" ? -1 : 1) * span; const first = Date.now() - Math.max(1, (channel(at) || { days: 1 }).days) * DAY; if (left + by + span > first && left + by < Date.now() + AHEAD) { left += by; t += by; draw(); } }
        else return false;
        return true;
      },
      /** Every row is asked for again, and what is on the screen stays there until the answer. */
      refresh() { if (!root) return; for (const id in kept) (kept[id] as Kept).to = 0; draw(); },
      close() { if (timer !== null) clearTimeout(timer); timer = null; turn++; if (root) { story.stop(); timeLine.stop(); if (root.parentNode) root.parentNode.removeChild(root); } root = null; lines = []; picked = null; },
    },
  };
}
