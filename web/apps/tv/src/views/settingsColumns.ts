import { nextFocus, type LayoutState } from "@skmate/ui";

/*
 * Settings in two columns (Android SettingsColumns.kt): the list of sections stands on the left all the while, and on
 * the right is the section the cursor is on, or the page that is open. A phone and an upright tablet have one column.
 */

/** Whether both columns fit: on the TV's stage and on a tablet lying on its side. */
export const columnsFit = (l: Pick<LayoutState, "compact" | "size" | "orient">): boolean => !l.compact || (l.size === "tablet" && l.orient === "landscape");

/** Where the right column starts (128 the menu's side, 560 the sections, 72 between them) and what is left after it. */
export const BESIDE_AT = 760;
export const BESIDE_END = 64;
/** How long the cursor stands on a section before its rows are drawn: longer than between two steps of a held key. */
export const PEEK_REST_MS = 150;
/** No more rows than a screen has: what is below is seen on the page itself. */
export const PEEK_ROWS = 11;

export interface Heading<K> { h: K; first?: boolean }
export type Part<K> = Heading<K> | string;

/** A section's headings and rows as its page shows them: a heading only over a row that is there now. */
export function partsShown<K>(items: ReadonlyArray<Part<K>>, there: (key: string) => boolean): Array<Part<K>> {
  const out: Array<Part<K>> = [];
  let head: Heading<K> | null = null;
  for (const it of items) {
    if (typeof it !== "string") { head = it; continue; }
    if (!there(it)) continue;
    if (head) { out.push(head); head = null; }
    out.push(it);
  }
  return out;
}

/** The section of the list a page belongs to: the playlists are opened straight from a screen too. */
export const sectionOf = (page: string | null): string | null => (page === "playlists" ? "sources" : page);

export type SideStep = "back" | "open" | "stay" | "let";

/**
 * ◀ ▶ in the two columns. On the list ▶ opens the section as OK does and ◀ goes to the side menu; on a page ◀ goes to
 * what stands to the left on the page itself, else one step back. Held, ◀ stops there and does not run on into the menu.
 */
export function sideStep(k: { dir: "left" | "right"; held: boolean; onPage: boolean; beside: boolean }): SideStep {
  if (k.onPage) return k.dir === "right" || k.beside ? "let" : k.held ? "stay" : "back";
  return k.dir === "left" ? (k.held ? "stay" : "let") : k.held ? "stay" : "open";
}

/** Whether something to press stands to the left of [on] inside [box]. */
export function hasLeft(on: HTMLElement, box: ParentNode): boolean {
  const all = Array.from(box.querySelectorAll<HTMLElement>("[data-focus]")).map((el, i) => {
    const r = el.getBoundingClientRect();
    return { id: el === on ? "on" : String(i), x: r.left, y: r.top, w: r.width, h: r.height };
  });
  return all.some((b) => b.id === "on") && nextFocus(all, "on", "left") !== null;
}
