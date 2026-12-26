import { el, show, text } from "./dom";
import { slide } from "./ticker";

/** A page of a long text stays at least this long, and longer the more lines it has. */
const PAGE_MS = 6000;
const LINE_MS = 1500;
/** A rolling text stands this long at its beginning and at its end; between them it goes up line by line at a reader's pace. */
const STAND_MS = 4000;
const LETTERS_A_SECOND = 18;
const GLIDE_S = 0.4;

/**
 * Words of any length in a window of whole lines. What does not fit rolls up by itself like the titles of a film:
 * the remote's arrows belong to the list, so a long story asks for no key. Opened on its own it turns by pages.
 */
export function makeReader(parent: HTMLElement, cls: string, weak = false) {
  const root = el(`d-read ${cls}`, parent);
  const view = el("d-read-v", root);
  const inner = el("d-read-in", view);
  const poster = el("d-s-poster", inner);
  const body = el("", inner);
  body.setAttribute("dir", "auto");
  const count = el("d-read-n", root);
  let timer: ReturnType<typeof setTimeout> | null = null;
  let art = 0;
  let line = 1, lines = 0, page = 0, at = 0;
  let rolls = false, gone = 0, had = "", high1 = 0;
  /** Without a glide the text is only put in its new place: no layer of its own, a step costs what it does over a still page. */
  const move = (y: number, seconds: number): void => { if (weak) inner.style.top = `${y}px`; else slide(inner, 0, y, seconds); };
  const pages = (): number => (page > 0 && lines > page ? Math.ceil(lines / page) : 1);
  const put = (): void => {
    // The last page ends with the last line and is as full as the others, unless that would show half the poster.
    const full = Math.max(0, Math.min(at * page, lines - page));
    move(-line * (full * line < art ? at * page : full), 0);
    text(count, pages() > 1 && !rolls ? `${at + 1}/${pages()}` : "");
  };
  const halt = (): void => { if (timer !== null) clearTimeout(timer); timer = null; };
  const roll = (): void => {
    // Always whole lines: between two moves nothing is cut at the edges.
    if (gone >= lines - page) { at = 0; put(); wait(); return; }
    gone++;
    move(-line * gone, GLIDE_S);
    const read = Math.max(1800, ((body.textContent || "").length / Math.max(1, lines) / LETTERS_A_SECOND) * 1000);
    timer = setTimeout(roll, gone >= lines - page ? STAND_MS : read);
  };
  const wait = (): void => { halt(); gone = Math.max(0, Math.min(at * page, lines - page)); if (pages() > 1 && rolls) timer = setTimeout(roll, STAND_MS); else if (pages() > 1) timer = setTimeout(() => turn(1), PAGE_MS + page * LINE_MS); };
  const turn = (d: number): void => { const n = pages(); at = (at + d + n) % n; put(); wait(); };
  return {
    root,
    set(words: string, picture = ""): void {
      // Empty lines in a story from a guide are only lost room.
      text(body, words.replace(/\s*\n\s*/g, "\n").trim());
      show(poster, !!picture);
      poster.style.backgroundImage = picture ? `url("${picture}")` : "none";
    },
    /** Into [room] pixels with lines of [high]; the height taken with the page's number. [picture]: the poster's height, which is never cut. [paged]: what does not fit turns by pages with their number, else it rolls. */
    fit(room: number, high: number, picture: number, paged = false): number {
      line = high; const fits = Math.floor(room / line); page = fits;
      show(root, page > 0);
      if (page < 1) { halt(); lines = 0; had = ""; return 0; }
      root.style.lineHeight = `${line}px`;
      if (picture > (page - 1) * line) show(poster, false);
      art = poster.style.display === "none" ? 0 : picture;
      lines = Math.ceil(inner.offsetHeight / line);
      // The page's number takes a line of its own; with one line there is no room for it.
      const many = lines > page;
      if (many && page > 1 && paged) page -= 1;
      const numbered = paged && many && page * line + line <= room;
      show(count, numbered);
      const h = Math.min(lines, page) * line;
      view.style.height = `${h}px`;
      // The same words in the same room, asked again by a redraw, go on from where they are.
      const now = `${fits} ${line} ${lines} ${art} ${paged} ${body.textContent}`;
      if (now === had && timer !== null) return high1;
      had = now; rolls = !paged; at = 0; put(); wait();
      return (high1 = h + (numbered ? line : 0));
    },
    turn,
    stop(): void { halt(); had = ""; },
  };
}
export type Reader = ReturnType<typeof makeReader>;
