import type { DrmBox } from "./contract";
import { clock, el, flag, show, text } from "./dom";
import { fitAll, type Fit, type FitWants, type Place } from "./fit";
import type { KeyName } from "./keys";
import { makeList } from "./list";
import type { Hint, Page, Side } from "./page";
import type { Prefs } from "./prefs";
import { makeReader } from "./reader";
import { makeTicker, type Ticker } from "./ticker";
import type { WordKey, Words } from "./strings";

/** The words beside the list wait this long for the cursor to rest. */
const SIDE_REST_MS = 140;
/** A pause this long in the typing looks the words up. */
const TYPE_REST_MS = 250;
/** The words in the list's place are this much larger: theme.ts, .d-side.big. */
const BIG = 1.5;
/** On a card over the picture: theme.ts, .d-side.mid. */
const MID = 1.4;
/** Under the window with the picture: theme.ts, .d-side.under. */
const UNDER = 1.2;
/** Programmes that follow: this many keep their place before a long story, up to NEXT_MOST fill what a short one leaves. */
const NEXT_KEPT = 3, NEXT_MOST = 10;
const COLOUR = { red: 1, green: 1, yellow: 1, blue: 1 } as Record<string, number>;
const SIGN: Record<string, string> = { left: "‹", right: "›" };

export interface ScreenCalls {
  ok(i: number): void;
  hint(k: KeyName): void;
  /** The rows on the page changed: they and the page after them. */
  shown(from: number, to: number): void;
  picture(box: DrmBox | null, open: boolean): void;
  /** Nothing glides beside the list (DrmHost.weak). */
  weak: boolean;
}

/** The one frame every list is shown in: a heading with the clock, the list, the words beside it, the keys at the foot. */
export function makeScreen(root: HTMLElement, words: Words, calls: ScreenCalls) {
  const panel = el("d-panel see", root);
  // The ground around the picture's window: four plain sheets. One shadow round it was the whole screen painted anew.
  const walls = [0, 1, 2, 3].map(() => el("d-wall", panel));
  const hole = el("d-hole", panel);
  const column = el("d-back", panel), card = el("d-back d-shade", panel);
  const head = el("d-head", panel);
  const titles = el("d-title", head);
  const over = el("d-over", titles, "span"), title = el("", titles, "span");
  const clockBox = el("d-clock", head);
  const time = el("", clockBox, "b"), seconds = el("", clockBox, "span");
  const input = el("d-in", head, "input") as HTMLInputElement;
  input.type = "text"; input.setAttribute("autocomplete", "off"); input.setAttribute("dir", "auto");
  show(input, false);
  let page: Page | null = null;
  const list = makeList(panel, (i, row) => { if (page) page.fill(i, row); });
  const side = el("d-side", panel);
  const sTitle = el("d-s-title", side);
  const sTime = el("d-s-time", side);
  const sText = makeReader(side, "d-s-text", calls.weak);
  const sNext = el("d-s-next", side);
  const foot = el("d-foot", panel);
  const nexts: Array<{ line: Ticker; box: HTMLElement; time: HTMLElement; name: HTMLElement }> = [];
  for (let i = 0; i < NEXT_MOST; i++) { const x = el("", sNext); x.setAttribute("dir", "auto"); const line = makeTicker(x); nexts.push({ line, box: x, time: el("", line.inner, "b"), name: el("", line.inner, "span") }); }
  [titles, sTitle].forEach((x) => x.setAttribute("dir", "auto"));
  let wants: FitWants | null = null;
  let logos = true;
  /** The words stand where the list was, in larger letters. */
  let telling = false;
  let fit: Fit | null = null;
  let footHigh = -1;
  /** The keys at the foot, the most needed first. */
  let drawn: HTMLElement[] = [];
  let corner = { x: 0, y: 0 };
  let rest: ReturnType<typeof setTimeout> | null = null;
  let turn = 0;
  let box: DrmBox | null = null;
  let range = "";
  let next: string[] = [];
  let numbers = true;
  /** The frame was last made for a page that draws itself. */
  let widened = false;
  /** The row has more to say than its own name: without that no empty card covers the picture. */
  let words2 = false;
  /** What the cursor stands on, by name: asked while the list is still the one drawn. */
  let on = "";
  // Put away, not taken down: laying the whole frame out again at every opening was what a weak box was slow at.
  const up = (on: boolean): void => { panel.style.visibility = on ? "" : "hidden"; };
  up(false);

  const tell = (now: boolean): void => {
    on = page && page.nameOf && list.count > 0 ? page.nameOf(list.at) : "";
    if (rest !== null) clearTimeout(rest);
    const run = (): void => {
      rest = null;
      if (!page) return;
      const mine = ++turn;
      const put = (s: Side): void => {
        if (mine !== turn) return;
        text(sTitle, s.title); text(sTime, s.time || ""); show(sTime, !!s.time);
        next = s.next || [];
        words2 = !!(s.time || s.text || s.poster);
        cover();
        sText.set(s.text || "", s.poster);
        settle();
      };
      if (list.count > 0) page.side(list.at, put); else put({ title: "" });
    };
    if (now) run(); else rest = setTimeout(run, SIDE_REST_MS);
  };
  const quiet = (): void => { sText.stop(); nexts.forEach((x) => x.line.stop()); };
  /** The words' own place, or the list's; on an upright screen the two together. */
  const wordsAt = (f: Fit): Place => (!telling ? f.side : f.tall ? { x: f.list.x, y: f.list.y, w: f.list.w, h: f.side.y + f.side.h - f.list.y } : f.list);
  const cover = (): void => { const on = !(page && page.own) && (!fit || !fit.column || telling || words2); show(side, on); show(card, on && !!fit && !!fit.column && !telling); };
  /** The words beside the list end where it ends: whole lines, the rest on the text's next page. */
  const settle = (): void => {
    if (!fit) return;
    const em = fit.em * (telling ? BIG : fit.column ? MID : fit.box && !fit.tall ? UNDER : 1), h = wordsAt(fit).h, taken = sTitle.offsetHeight + sTime.offsetHeight + Math.round(0.4 * em);
    // Three of what follows keep their place while the story has two lines; then the story, and right under it as many as fit.
    const line = Math.round(1.24 * em), one = Math.round(1.4 * em), gap = Math.round(0.5 * em);
    let fits = Math.min(NEXT_KEPT, next.length);
    while (fits > 0 && h - taken < fits * one + gap + (fits > 1 ? 2 * line : 0)) fits--;
    const told = sText.fit(h - taken - (fits > 0 ? fits * one + gap : 0), line, 9.2 * em, telling);
    const from = taken + told + (told > 0 ? gap : 0);
    if (fits > 0) fits = Math.max(fits, Math.min(NEXT_MOST, next.length, Math.floor((h - from) / one)));
    nexts.forEach((x, i) => {
      const words = i < fits ? next[i] || "" : "";
      show(x.box, i < fits); text(x.time, words.slice(0, 5)); text(x.name, words.slice(5)); if (!calls.weak) x.line.run(words);
    });
    show(sNext, fits > 0);
    sNext.style.top = `${from}px`;
  };
  const at = (e: HTMLElement, p: { x: number; y: number; w: number; h: number }): void => { const s = e.style; s.left = `${p.x}px`; s.top = `${p.y}px`; s.width = `${p.w}px`; s.height = `${p.h}px`; };
  /** One line of keys, whatever the letters: first they stand closer, then the least needed go, whole. */
  const trim = (): void => {
    drawn.forEach((x) => show(x, true));
    flag(foot, "tight", false);
    const room = foot.clientWidth;
    if (!room || !fit || drawn.length === 0) return;
    const wide = drawn.map((x) => x.offsetWidth), em = fit.em;
    let n = wide.length, sum = wide.reduce((a, b) => a + b, 0), gap = 1.1 * em;
    if (sum + gap * (n - 1) > room) { gap = 0.5 * em; flag(foot, "tight", true); }
    while (n > 1 && sum + gap * (n - 1) > room) sum -= wide[--n] as number;
    drawn.forEach((x, i) => show(x, i < n));
  };
  /** Everything into its place; the line of keys is measured, never counted. */
  const arrange = (always: boolean): void => {
    if (!wants) return;
    const high = foot.offsetHeight;
    if (!always && high === footHigh) return;
    footHigh = high;
    fit = fitAll(page && page.own ? Object.assign({}, wants, { wide: true }) : wants, high);
    // Large letters on an upright phone: the words need the logos' room.
    widened = !!page && !!page.own;
    list.size(fit.rows, fit.row, fit.list, logos && !(fit.tall && wants.text >= 1.25), fit.tall ? 0.6 : 0.66);
    const words1 = wordsAt(fit);
    at(side, words1);
    flag(side, "low", words1.h < 9 * fit.em);
    flag(side, "under", !!fit.box && !fit.tall && !telling);
    flag(side, "big", telling); flag(side, "mid", !!fit.column && !telling);
    show(list.root, !telling && !(page && page.own));
    const col = fit.column, gap = Math.round(0.6 * fit.em), a = fit.across;
    panel.className = fit.box || col ? "d-panel" : "d-panel see";
    // Past the safe edges too: no strip of the picture between the column and the screen's side.
    if (col) at(column, { x: col.x - (col.x <= 0 ? corner.x : 0), y: -corner.y, w: col.w + corner.x + (col.x > 0 ? corner.x : 0), h: col.h + 2 * corner.y + 200 });
    if (col) {
      // The words' shade begins softly over them and goes on to the edges of the screen.
      const y = words1.y - gap - Math.round(3 * fit.em), x = col.x > 0 ? -corner.x : col.w;
      at(card, { x, y, w: col.x > 0 ? col.x + corner.x : wants.w - col.w + corner.x, h: wants.h - y + corner.y + 200 });
    }
    show(column, !!col); cover();
    [head, foot].forEach((x) => { x.style.left = `${a.x}px`; x.style.width = `${a.w}px`; });
    show(hole, !!fit.box);
    const b = fit.box;
    walls.forEach((x) => show(x, !!b));
    if (b) {
      const l = -corner.x, t = -corner.y, w = wants.w + 2 * corner.x + 200, foot1 = b.y + b.h, below = wants.h - foot1 + corner.y + 200;
      at(hole, b);
      ([[l, t, w, b.y - t], [l, foot1, w, below], [l, b.y, b.x - l, b.h], [b.x + b.w, b.y, w - b.x - b.w, b.h]] as const)
        .forEach((p, k) => at(walls[k] as HTMLElement, { x: p[0], y: p[1], w: p[2], h: p[3] }));
    }
    trim();
    if (page && page.own) page.own.fit(panel, fit.list, fit.em);
    box = fit.box ? { x: fit.box.x + corner.x, y: fit.box.y + corner.y, w: fit.box.w, h: fit.box.h } : null;
  };
  const seen = (): void => {
    const [a, b] = list.range(), next = list.ahead();
    const from = next ? Math.min(a, next[0]) : a, to = next ? Math.max(b, next[1]) : b;
    const key = `${from}-${to}-${list.count}`;
    if (key === range) return;
    range = key;
    if (b >= a) calls.shown(from, to);
  };
  const drawHints = (hints: Hint[]): void => {
    foot.innerHTML = "";
    drawn = [];
    // "Close" is known without words: it is the first to go where the line is short.
    const back = (h: Hint): boolean => h.keys[0] === "back";
    hints.filter((h) => !back(h)).concat(hints.filter(back)).forEach((h) => {
      if (h.keys.length === 0) return; // no key of this remote does it
      const x = el("d-hint", foot, "span");
      h.keys.forEach((k) => text(el(`d-key${COLOUR[k] ? ` k-${k}` : ""}`, x, "span"), COLOUR[k] ? "\u00a0" : k === "ok" ? "OK" : SIGN[k] || words[`key_${k}` as WordKey] || ""));
      text(el("d-word", x, "span"), h.text);
      drawn.push(x);
      x.onclick = (e) => { e.stopPropagation(); const k = h.keys[0]; if (k && k !== "okHold") calls.hint(k); };
    });
  };
  const rows = (cursor: number): void => {
    if (!page) return;
    text(over, page.over ? `${page.over} · ` : "");
    text(title, page.title());
    list.set(page.count(), cursor, page.empty(), !!page.plain || (!!page.logos && !numbers), !!page.logos, !!page.logos || !!page.carry, !!page.icons, page.heading || null);
    range = "";
    seen();
  };
  /** A row that only names or divides others: nothing to stand on. */
  const idle = (i: number): boolean => !!page && !!((page.heading && page.heading(i)) || (page.divider && page.divider(i)));
  /** The nearest row to stand on: an idle one is passed over the way the cursor goes, at an end the other way. */
  const near = (i: number, d: number): number => {
    const is = idle;
    if (list.count === 0) return i;
    let to = i;
    while (to >= 0 && to < list.count && is(to)) to += d;
    if (to < 0 || to >= list.count) { to = i; while (to >= 0 && to < list.count && is(to)) to -= d; }
    return Math.max(0, Math.min(list.count - 1, to));
  };
  // The pointer of an LG remote (or a mouse): a row under it is the cursor, a click is OK.
  let px = -1, py = -1;
  list.root.addEventListener("mousemove", (e) => {
    if (e.clientX === px && e.clientY === py) return; // the page moved under a still pointer
    px = e.clientX; py = e.clientY;
    const i = list.rowAt(e.clientY - list.root.getBoundingClientRect().top);
    if (i >= 0 && i !== list.at && !idle(i)) { list.move(i); tell(false); }
  });
  let typing: ReturnType<typeof setTimeout> | undefined;
  input.addEventListener("input", () => { clearTimeout(typing); typing = setTimeout(() => { if (page && page.typed) page.typed(input.value); }, TYPE_REST_MS); });
  side.addEventListener("wheel", (e) => { e.stopPropagation(); sText.turn(e.deltaY > 0 ? 1 : -1); });
  list.root.addEventListener("click", (e) => {
    e.stopPropagation();
    const i = list.rowAt(e.clientY - list.root.getBoundingClientRect().top);
    if (list.count === 0) calls.ok(0); else if (i >= 0 && !idle(i)) { list.move(i); calls.ok(i); }
  });

  const self = {
    get page(): Page | null { return page; },
    get at(): number { return list.at; },
    /** How high the line of keys is: a message takes its place, never a row's. */
    get foot(): number { return footHigh; },
    get count(): number { return list.count; },
    get lines(): number { return list.lines; },
    /** The room of the heading and the keys. */
    get across(): { x: number; w: number } | null { return fit && fit.column ? fit.across : null; },
    /** The sizes for this window and these settings. */
    fit(p: Prefs, w: number, h: number, scale: number, x: number, y: number, big = 0): void {
      wants = { w, h, text: scale, lines: p.lines, exact: p.rows > 0 && p.lines === p.rows, window: p.picture === "window", side: p.side, big };
      logos = p.logos; numbers = p.numbers; corner = { x, y };
      arrange(true);
      if (page) { rows(list.at); settle(); calls.picture(box, true); }
    },
    open(next: Page, cursor?: number): void {
      const again = telling;
      telling = false;
      const was = page;
      if (was && was !== next && was.own) was.own.close();
      page = next;
      input.value = ""; show(input, !!next.typed);
      if (!was) up(true);
      drawHints(next.hints());
      arrange(again || !!next.own || widened);
      trim();
      rows(cursor === undefined ? next.start() : cursor);
      tell(true);
      self.tick();
      calls.picture(box, true);
      if (next.typed) input.focus(); else if (document.activeElement === input) input.blur();
    },
    close(): void {
      if (!page) return;
      if (page.own) page.own.close();
      if (document.activeElement === input) input.blur();
      page = null;
      if (telling) { telling = false; arrange(true); }
      turn++;
      quiet();
      if (rest !== null) clearTimeout(rest);
      up(false);
      calls.picture(null, false);
    },
    move(d: number, held: boolean): void {
      const n = list.count;
      if (n === 0) return;
      let to = list.at + d;
      // Past an end: a press goes round to the other one, a held key stops there.
      if (to < 0) to = held ? 0 : n - 1; else if (to >= n) to = held ? n - 1 : 0;
      if (to === 0 && d < 0 && !held && idle(0)) to = n - 1;
      list.move(near(to, d < 0 ? -1 : 1), held); seen(); tell(false);
    },
    leaf(d: number): void {
      const n = list.page;
      list.move(near(d > 0 ? Math.min(list.count - 1, list.at + n) : Math.max(0, list.at - n), d < 0 ? -1 : 1));
      seen(); tell(false);
    },
    /** The words are being typed: the keys are the keyboard's. */
    get typing(): boolean { return !!page && !!page.typed && document.activeElement === input; },
    type(on: boolean): void { if (on) input.focus(); else input.blur(); },
    /** The rows are about to change: the cursor will stand on this one. */
    expect(name: string): void { on = name; },
    jump(i: number): void { list.move(near(i, 1)); seen(); tell(false); },
    /** Rows changed under the cursor: it stays on the same thing where that is still there. */
    reload(name = on): void {
      if (!page) return;
      if (page.own) { text(over, ""); text(title, page.title()); page.own.refresh(); return; }
      const i = name && page.find ? page.find(name) : -1;
      rows(i >= 0 ? i : list.at);
      tell(true);
    },
    /** [p]'s rows came or changed: the first ones open where the page wants to, later ones keep the cursor. */
    arrive(p: Page | null, name: string): void {
      if (!page || (p && p !== page)) return;
      if (list.count === 0) { rows(page.start()); tell(true); } else self.reload(name || on);
    },
    refresh(): void { if (page && page.own) page.own.refresh(); else if (page) { list.refresh(); tell(false); } },
    get telling(): boolean { return telling; },
    /** The words of the row in the list's place, and back. */
    describe(on: boolean): void {
      if (!page || telling === on || (on && list.count === 0)) return;
      telling = on;
      drawHints(on ? [{ keys: ["info", "back"], text: words.close }] : page.hints());
      arrange(true);
      rows(list.at);
      tell(true);
    },
    /** Another page of the words. */
    leafWords(d: number): void { sText.turn(d); },
    hints(): void { if (page && !telling) { const n = list.lines; drawHints(page.hints()); arrange(false); trim(); if (n !== list.lines) rows(list.at); } },
    tick(): void {
      if (!page) return;
      // The letters came late or changed: the keys may take another line now.
      const was = footHigh;
      arrange(false);
      if (foot.scrollWidth > foot.clientWidth + 1) trim();
      if (was !== footHigh) { rows(list.at); settle(); }
      const now = clock(Date.now(), true);
      text(time, now.slice(0, 5)); text(seconds, now.slice(5));
    },
    stop(): void { list.stop(); quiet(); if (rest !== null) clearTimeout(rest); },
  };
  return self;
}
export type Screen = ReturnType<typeof makeScreen>;
