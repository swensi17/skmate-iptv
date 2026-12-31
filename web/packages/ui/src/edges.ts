import { runGate } from "./runGate";
import { fitRows, holdRows, keepRowsWhole } from "./wholeRows";

/**
 * Nothing is shown cut in half at the top or bottom of a list or a panel: a row that does not fit is not drawn at all,
 * a long text ends at a whole line. One rule for every scrolling box of the app ([EDGE_BOXES]) at any size of screen and
 * text, in place of a padding measured by hand in each. VirtualList shows whole rows by itself.
 *
 * Only the few elements on the very edge are touched, by opacity and clip-path, so nothing is laid out anew. What has
 * the focus is never hidden: the lists bring it into view themselves.
 */
export const EDGE_BOXES = [
  ".hp-pane", ".home-cats-list", ".gs-lines", ".gs-days", ".home-move-list", ".ch-menu-list", ".gc-list", ".sp-grid", ".sr-list", ".sr-sched", ".sr-idle",
  ".vod-main", ".vod-cats", ".vd-episodes", ".mv-groups", ".set-editor", ".hlp-text", ".src-main", ".st-sheet-body", ".st-panel-body", ".st-menu-list", ".st-popup",
  ".drawer-scroll", ".pv-about-desc", ".terms-text", ".tp-under", ".sc-list", ".set-update-notes",
].join(",");

/** The lists of rows among them: whole rows from the top edge to the bottom one (wholeRows.ts). */
const ROW_BOXES = ".st-sheet-body,.home-cats-list,.st-menu-list,.sr-list,.vod-cats,.vd-episodes,.mv-groups,.home-move-list,.st-panel-body,.drawer-scroll";
/** Those that bring the focused row into view by themselves. */
const OWN_BOXES = ".st-sheet-body,.home-cats-list";
const ROW_MARKS = ".caption,.sr-group,.st-menu-group";

/** A finger is still moving the box this long after its last scroll: the rows come and go as they are until it rests. */
const TOUCH_REST_MS = 140;
/** A pixel is the rounding of a scaled stage, not a cut. */
const SLACK = 1.5;
const HIDE = "edge-cut";

interface Cut { el: HTMLElement; clip: boolean }
const cuts: Array<{ box: Element; list: Cut[] }> = [];

function clear(box: Element): void {
  for (let i = cuts.length - 1; i >= 0; i--) {
    const c = cuts[i]!;
    if (c.box !== box && document.documentElement.contains(c.box)) continue;
    for (const { el, clip } of c.list) {
      if (!clip) el.classList.remove(HIDE);
      else { el.style.removeProperty("clip-path"); el.style.removeProperty("-webkit-clip-path"); }
    }
    cuts.splice(i, 1);
  }
}

const hasOwnText = (el: Element): boolean => {
  for (let n = el.firstChild; n; n = n.nextSibling) if (n.nodeType === 3 && /\S/.test(n.nodeValue ?? "")) return true;
  return false;
};

/** Where the whole lines of [el]'s text begin and end inside [top]..[bottom], in screen pixels. */
function wholeLines(el: Element, top: number, bottom: number): { from: number; to: number } {
  const range = document.createRange();
  range.selectNodeContents(el);
  const rects = range.getClientRects();
  let from = top, to = bottom;
  for (let i = 0; i < rects.length; i++) {
    const r = rects[i]!;
    // Boxes taller than a line (a picture beside the text) are cut where the text is.
    if (r.height <= 0 || r.height > 120) continue;
    if (r.top < bottom && r.bottom > bottom + SLACK) to = Math.min(to, r.top);
    if (r.bottom > top && r.top < top - SLACK) from = Math.max(from, r.bottom);
  }
  return { from, to };
}

/** Hides what [box] shows only a part of. Returns how many elements were touched (for the tests). */
export function trimEdges(box: HTMLElement): number {
  clear(box);
  const b = box.getBoundingClientRect();
  if (b.height < 8 || b.width < 8) return 0;
  const top = Math.max(b.top, 0), bottom = Math.min(b.bottom, window.innerHeight);
  const active = document.activeElement;
  const list: Cut[] = [];
  const room = bottom - top;
  const walk = (parent: Element) => {
    const kids = parent.children;
    // The rows lie one under another: the first one in sight is found by halves in a long list.
    let i = 0;
    if (kids.length > 40) {
      let hi = kids.length - 1;
      while (i < hi) { const mid = (i + hi) >> 1; if (kids[mid]!.getBoundingClientRect().bottom <= top) i = mid + 1; else hi = mid; }
    }
    for (; i < kids.length; i++) {
      const el = kids[i] as HTMLElement;
      const r = el.getBoundingClientRect();
      if (r.height <= 0 || r.bottom <= top + SLACK || r.top >= bottom - SLACK) { if (r.top >= bottom && kids.length > 40) break; continue; }
      if (r.bottom <= bottom + SLACK && r.top >= top - SLACK) continue;
      if (el.matches(EDGE_BOXES) || el.classList.contains("vlist")) continue;
      const row = el.tagName === "BUTTON" || el.tagName === "IMG" || el.hasAttribute("data-focus");
      if ((row || el.children.length === 0 && !hasOwnText(el)) && r.height < room * 0.6) {
        if (el === active || el.contains(active)) continue;
        const pos = getComputedStyle(el).position;
        if (pos === "sticky" || pos === "fixed") continue;
        el.classList.add(HIDE);
        list.push({ el, clip: false });
      } else if (hasOwnText(el)) {
        const { from, to } = wholeLines(el, top, bottom);
        const k = el.offsetHeight ? r.height / el.offsetHeight : 1; // the stage is scaled
        const over = r.bottom > bottom ? Math.max(0, r.bottom - to) / k : 0, under = r.top < top ? Math.max(0, from - r.top) / k : 0;
        const v = `inset(${Math.ceil(under)}px -40px ${Math.ceil(over)}px -40px)`;
        el.style.setProperty("-webkit-clip-path", v);
        el.style.setProperty("clip-path", v);
        list.push({ el, clip: true });
      } else walk(el);
    }
  };
  walk(box);
  if (list.length > 0) cuts.push({ box, list });
  return list.length;
}

/** The box trimmed last by [trimNow] and where it stood: its scroll and its focus have nothing more to ask for. */
let fresh: { box: HTMLElement; top: number } | null = null;

/** Trims a box of [EDGE_BOXES] at once, for whoever has just moved it. */
export function trimNow(box: HTMLElement): void {
  if (!box.matches(EDGE_BOXES)) return;
  trimEdges(box);
  fresh = { box, top: box.scrollTop };
}
const isFresh = (box: HTMLElement): boolean => fresh !== null && fresh.box === box && fresh.top === box.scrollTop;

/** A wheel left the list between two rows: it goes on to the nearer one, so that nothing is missing at the top. */
function settle(box: HTMLElement): void {
  const b = box.getBoundingClientRect(), rows = box.querySelectorAll<HTMLElement>("[data-focus]");
  for (let i = 0; i < rows.length; i++) {
    const el = rows[i]!, r = el.getBoundingClientRect();
    if (r.bottom <= b.top + SLACK) continue;
    if (r.top >= b.top - SLACK || r.height >= b.height * 0.6) return;
    const under = r.bottom - b.top, k = el.offsetHeight ? r.height / el.offsetHeight : 1; // the stage is scaled
    box.scrollTop += Math.round((under < r.height / 2 ? under : under - r.height) / k);
    return;
  }
}

/** Keeps every box of [EDGE_BOXES] trimmed: after a scroll, a change of its contents, of the window or of the text size.
 * [restMs]: the oldest TVs show the answer to a key first and trim that much later: measuring in
 * the same frame held the list back.
 */
export function installEdges(touch: () => boolean, restMs = 0): () => void {
  const due = new Set<HTMLElement>();
  let all = false, frame = 0;
  let calm: ReturnType<typeof setTimeout> | undefined;
  const run = () => {
    frame = 0; calm = undefined;
    if (all) { all = false; const l = document.querySelectorAll<HTMLElement>(EDGE_BOXES); for (let i = 0; i < l.length; i++) due.add(l[i]!); }
    due.forEach((box) => { if (!document.documentElement.contains(box)) return; if (box.matches(ROW_BOXES)) fitRows(box, box.matches(OWN_BOXES) ? undefined : ROW_MARKS); trimEdges(box); });
    due.clear();
  };
  const ask = () => {
    if (restMs > 0) { if (!calm) calm = setTimeout(run, restMs); }
    else if (!frame) frame = requestAnimationFrame(run);
  };
  // An arrow is held: the rows run by, and a slow TV has nothing to spare. All is trimmed once it is let go.
  let later: (() => void) | null = null;
  const running = (): boolean => {
    if (!runGate.isRunning()) return false;
    if (!later) later = runGate.wait(() => { later = null; askAll(); });
    return true;
  };
  const boxOf = (n: Node | null): HTMLElement | null => {
    const el = (n && n.nodeType === 1 ? n : n?.parentElement) as HTMLElement | null;
    return el?.closest ? el.closest<HTMLElement>(EDGE_BOXES) : null;
  };
  const askFor = (n: Node | null) => { for (let b = boxOf(n); b; b = boxOf(b.parentElement)) due.add(b); if (due.size > 0) ask(); };
  const askAll = () => { all = true; ask(); };
  let rest: ReturnType<typeof setTimeout> | undefined;
  /** When the wheel last turned: it moves a list by any number of pixels, as a finger does. */
  let wheeled = -1e9;
  const onWheel = () => { wheeled = Date.now(); };
  const onScroll = (e: Event) => {
    const box = e.target as HTMLElement;
    if (!box || box.nodeType !== 1 || !box.matches(EDGE_BOXES) || isFresh(box)) return;
    const wheel = !touch() && Date.now() - wheeled < TOUCH_REST_MS * 3;
    if (!touch() && !wheel) {
      // Not trimmed under a held arrow, but what was hidden for the place before this one is shown.
      if (running()) clear(box); else askFor(box);
      return;
    }
    clear(box);
    clearTimeout(rest);
    rest = setTimeout(() => { if (wheel) settle(box); askFor(box); }, TOUCH_REST_MS);
  };
  const onAny = (e: Event) => {
    if (e.type === "focusin" && !touch() && Date.now() - wheeled > TOUCH_REST_MS * 3) {
      const own = (e.target as HTMLElement).closest?.<HTMLElement>(ROW_BOXES);
      if (own && !own.matches(OWN_BOXES)) keepRowsWhole(own, e.target as HTMLElement, ROW_MARKS);
    }
    if (running()) return;
    const box = boxOf(e.target as Node);
    if (box && isFresh(box) && e.type === "focusin") return;
    askFor(e.target as Node);
  };
  // A panel slid to its place: the boxes in it, and the one around it. A row's own fade moves no edge.
  const onMoved = (e: Event) => {
    if (running()) return;
    const el = e.target as HTMLElement, p = (e as TransitionEvent).propertyName;
    if (!el || el.nodeType !== 1 || p && !/transform|height|top|bottom|width|padding|margin/.test(p)) return;
    if (el.matches(EDGE_BOXES) || el.firstElementChild && el.querySelector(EDGE_BOXES)) askAll(); else askFor(el);
  };
  const seen = new MutationObserver((records) => {
    if (running()) return;
    let last: Node | null = null;
    for (const r of records) {
      if (r.target !== last) askFor(r.target);
      last = r.target;
      for (let i = 0; i < r.addedNodes.length; i++) {
        const n = r.addedNodes[i] as HTMLElement;
        if (n.nodeType === 1 && n.firstElementChild && n.querySelector(EDGE_BOXES)) { askAll(); return; }
      }
    }
  });
  seen.observe(document.body, { childList: true, subtree: true, characterData: true });
  // The text size, the language and the layout are written on the root.
  const root = new MutationObserver(askAll);
  root.observe(document.documentElement, { attributes: true });
  const onPress = (e: Event) => holdRows(e.type === "mousedown");
  for (const n of ["mousedown", "mouseup", "dragend", "keydown"]) document.addEventListener(n, onPress, true);
  document.addEventListener("scroll", onScroll, true);
  document.addEventListener("wheel", onWheel, { passive: true, capture: true } as AddEventListenerOptions);
  document.addEventListener("focusin", onAny);
  document.addEventListener("load", onAny, true);
  document.addEventListener("transitionend", onMoved, true);
  document.addEventListener("animationend", onMoved, true);
  window.addEventListener("resize", askAll);
  askAll();
  return () => {
    seen.disconnect(); root.disconnect();
    if (frame) cancelAnimationFrame(frame);
    clearTimeout(rest);
    clearTimeout(calm);
    later?.();
    for (const n of ["mousedown", "mouseup", "dragend", "keydown"]) document.removeEventListener(n, onPress, true);
    document.removeEventListener("scroll", onScroll, true);
    document.removeEventListener("wheel", onWheel, true);
    document.removeEventListener("focusin", onAny);
    document.removeEventListener("load", onAny, true);
    document.removeEventListener("transitionend", onMoved, true);
    document.removeEventListener("animationend", onMoved, true);
    window.removeEventListener("resize", askAll);
  };
}
