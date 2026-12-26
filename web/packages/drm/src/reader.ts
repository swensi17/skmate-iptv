import { el, show, text } from "./dom";

/** A page of a long text stays at least this long, and longer the more lines it has. */
const PAGE_MS = 6000;
const LINE_MS = 1500;

/**
 * Words of any length in a window of whole lines. What does not fit turns by itself, page after page, with the page's
 * number under it: the remote's arrows belong to the list, so a long story asks for no key.
 */
export function makeReader(parent: HTMLElement, cls: string) {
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
  const pages = (): number => (page > 0 && lines > page ? Math.ceil(lines / page) : 1);
  const put = (): void => {
    // The last page ends with the last line and is as full as the others, unless that would show half the poster.
    const full = Math.max(0, Math.min(at * page, lines - page));
    inner.style.top = `${-line * (full * line < art ? at * page : full)}px`;
    text(count, pages() > 1 ? `${at + 1}/${pages()}` : "");
  };
  const halt = (): void => { if (timer !== null) clearTimeout(timer); timer = null; };
  const wait = (): void => { halt(); if (pages() > 1) timer = setTimeout(() => turn(1), PAGE_MS + page * LINE_MS); };
  const turn = (d: number): void => { const n = pages(); at = (at + d + n) % n; put(); wait(); };
  return {
    root,
    set(words: string, picture = ""): void {
      // Empty lines in a story from a guide are only lost room.
      text(body, words.replace(/\s*\n\s*/g, "\n").trim());
      show(poster, !!picture);
      poster.style.backgroundImage = picture ? `url("${picture}")` : "none";
    },
    /** Into [room] pixels with lines of [high]; the height taken with the page's number. [picture]: the poster's height, which is never cut. [still]: what does not fit ends in an ellipsis, nothing turns. */
    fit(room: number, high: number, picture: number, still = false): number {
      line = high; at = 0; page = Math.floor(room / line);
      show(root, page > 0);
      if (page < 1) { halt(); lines = 0; return 0; }
      root.style.lineHeight = `${line}px`;
      if (picture > (page - 1) * line) show(poster, false);
      art = poster.style.display === "none" ? 0 : picture;
      const s = body.style as CSSStyleDeclaration & { webkitBoxOrient: string; webkitLineClamp: string };
      s.display = still ? "-webkit-box" : ""; s.webkitBoxOrient = still ? "vertical" : ""; s.webkitLineClamp = still ? String(page) : "";
      s.overflow = still ? "hidden" : ""; s.maxHeight = still ? `${page * line}px` : "";
      lines = Math.ceil(inner.offsetHeight / line);
      if (still) lines = Math.min(lines, page);
      // The page's number takes a line of its own; with one line there is no room for it.
      const many = lines > page;
      if (many && page > 1) page -= 1;
      const numbered = many && page * line + line <= room;
      show(count, numbered);
      const h = Math.min(lines, page) * line;
      view.style.height = `${h}px`;
      put(); wait();
      return h + (numbered ? line : 0);
    },
    turn,
    stop: halt,
  };
}
export type Reader = ReturnType<typeof makeReader>;
