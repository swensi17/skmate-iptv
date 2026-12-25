import type { DrmBox } from "./contract";
import { clock, el, show, text } from "./dom";
import type { KeyName } from "./keys";
import { makeList } from "./list";
import type { Hint, Page, Side } from "./page";
import type { Prefs } from "./prefs";
import type { WordKey, Words } from "./strings";

/** The words beside the list wait this long for the cursor to rest. */
const SIDE_REST_MS = 140;
const COLOUR = { red: 1, green: 1, yellow: 1, blue: 1 } as Record<string, number>;
const SIGN: Record<string, string> = { left: "‹", right: "›" };

export interface ScreenCalls {
  ok(i: number): void;
  hint(k: KeyName): void;
  /** The rows on the page changed. */
  shown(from: number, to: number): void;
  picture(box: DrmBox | null): void;
}

/** The one frame every list is shown in: a heading with the clock, the list, the words beside it, the keys at the foot. */
export function makeScreen(root: HTMLElement, words: Words, calls: ScreenCalls) {
  const panel = el("d-panel see", root);
  const hole = el("d-hole", panel);
  const head = el("d-head", panel);
  const title = el("d-title", head);
  const time = el("d-clock", head);
  let page: Page | null = null;
  const list = makeList(panel, (i, row) => { if (page) page.fill(i, row); });
  const side = el("d-side", panel);
  const sTitle = el("d-s-title", side);
  const sTime = el("d-s-time", side);
  const sPoster = el("d-s-poster", side);
  const sText = el("d-s-text", side);
  const sNext = el("d-s-next", side);
  const foot = el("d-foot", panel);
  let rest: ReturnType<typeof setTimeout> | null = null;
  let turn = 0;
  let box: DrmBox | null = null;
  let range = "";
  /** What the cursor stands on, by name: asked while the list is still the one drawn. */
  let on = "";
  show(panel, false);

  const tell = (now: boolean): void => {
    on = page && page.nameOf && list.count > 0 ? page.nameOf(list.at) : "";
    if (rest !== null) clearTimeout(rest);
    const run = (): void => {
      rest = null;
      if (!page) return;
      const mine = ++turn;
      const put = (s: Side): void => {
        if (mine !== turn) return;
        text(sTitle, s.title); text(sTime, s.time || ""); text(sText, s.text || ""); text(sNext, s.next || "");
        show(sPoster, !!s.poster);
        sPoster.style.backgroundImage = s.poster ? `url("${s.poster}")` : "none";
      };
      if (list.count > 0) page.side(list.at, put); else put({ title: "" });
    };
    if (now) run(); else rest = setTimeout(run, SIDE_REST_MS);
  };
  const seen = (): void => {
    const [a, b] = list.range();
    const key = `${a}-${b}-${list.count}`;
    if (key === range) return;
    range = key;
    if (b >= a) calls.shown(a, b);
  };
  const drawHints = (hints: Hint[]): void => {
    foot.innerHTML = "";
    hints.forEach((h) => {
      const x = el("d-hint", foot, "span");
      h.keys.forEach((k) => text(el(`d-key${COLOUR[k] ? ` k-${k}` : ""}`, x, "span"), COLOUR[k] ? "\u00a0" : SIGN[k] || words[`key_${k}` as WordKey] || ""));
      x.appendChild(document.createTextNode(h.text));
      x.onclick = (e) => { e.stopPropagation(); if (h.keys[0]) calls.hint(h.keys[0]); };
    });
  };
  const rows = (cursor: number): void => {
    if (!page) return;
    text(title, page.title());
    list.set(page.count(), cursor, page.empty(), !!page.plain);
    range = "";
    seen();
  };
  // The pointer of an LG remote (or a mouse): a row under it is the cursor, a click is OK.
  let px = -1, py = -1;
  list.root.addEventListener("mousemove", (e) => {
    if (e.clientX === px && e.clientY === py) return; // the page moved under a still pointer
    px = e.clientX; py = e.clientY;
    const i = list.rowAt(e.clientY - list.root.getBoundingClientRect().top);
    if (i >= 0 && i !== list.at) { list.move(i); tell(false); }
  });
  list.root.addEventListener("click", (e) => {
    e.stopPropagation();
    const i = list.rowAt(e.clientY - list.root.getBoundingClientRect().top);
    if (list.count === 0) calls.ok(0); else if (i >= 0) { list.move(i); calls.ok(i); }
  });

  const self = {
    get page(): Page | null { return page; },
    get at(): number { return list.at; },
    get count(): number { return list.count; },
    /** The sizes for this window and these settings. */
    fit(p: Prefs): void {
      const h = root.clientHeight || 1080, w = root.clientWidth || 1920, em = h / 45;
      root.style.fontSize = `${em}px`;
      list.size(p.lines, Math.floor(h - 4.7 * em), p.logos);
      const bw = Math.round(w * 0.386), bh = Math.round((bw * 9) / 16);
      box = p.picture === "window" ? { x: Math.round(p.side === "left" ? w - 0.8 * em - bw : 0.8 * em), y: Math.round(2.35 * em), w: bw, h: bh } : null;
      show(hole, !!box);
      panel.className = box ? "d-panel" : "d-panel see";
      side.style.top = box ? `${box.y + box.h + Math.round(0.4 * em)}px` : "";
      if (box) { const s = hole.style; s.left = `${box.x}px`; s.top = `${box.y}px`; s.width = `${box.w}px`; s.height = `${box.h}px`; }
      if (page) { rows(list.at); calls.picture(box); }
    },
    open(next: Page, cursor?: number): void {
      const was = page;
      page = next;
      rows(cursor === undefined ? next.start() : cursor);
      drawHints(next.hints());
      tell(true);
      self.tick();
      if (!was) { show(panel, true); calls.picture(box); }
    },
    close(): void {
      if (!page) return;
      page = null;
      turn++;
      if (rest !== null) clearTimeout(rest);
      show(panel, false);
      calls.picture(null);
    },
    move(d: number, held: boolean): void {
      const n = list.count;
      if (n === 0) return;
      let to = list.at + d;
      // Past an end: a press goes round to the other one, a held key stops there.
      if (to < 0) to = held ? 0 : n - 1; else if (to >= n) to = held ? n - 1 : 0;
      list.move(to, held); seen(); tell(false);
    },
    leaf(d: number): void {
      const n = list.lines;
      list.move(d > 0 ? Math.min(list.count - 1, list.at + n) : Math.max(0, list.at - n));
      seen(); tell(false);
    },
    jump(i: number): void { list.move(i); seen(); tell(false); },
    /** Rows changed under the cursor: it stays on the same thing where that is still there. */
    reload(name = on): void {
      if (!page) return;
      const i = name && page.find ? page.find(name) : -1;
      rows(i >= 0 ? i : list.at);
      tell(true);
    },
    /** [p]'s rows came or changed: the first ones open where the page wants to, later ones keep the cursor. */
    arrive(p: Page | null, name: string): void {
      if (!page || (p && p !== page)) return;
      if (list.count === 0) { rows(page.start()); tell(true); } else self.reload(name || on);
    },
    refresh(): void { if (page) { list.refresh(); tell(false); } },
    hints(): void { if (page) drawHints(page.hints()); },
    tick(): void { if (page) text(time, clock(Date.now(), true)); },
    stop(): void { list.stop(); if (rest !== null) clearTimeout(rest); },
  };
  return self;
}
export type Screen = ReturnType<typeof makeScreen>;
