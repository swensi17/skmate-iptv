import type { VodCategory } from "@skmate/core";

/** A category of films as a folder: how many it holds and the first poster in it (#5203). */
export interface Folder { id: string | null; name: string; count: number; poster?: string }

/** [all] is the name of the first folder, with everything; a category with nothing in it is left out. */
export function foldersOf(items: readonly { category: string; poster?: string }[], cats: readonly VodCategory[], all: string): Folder[] {
  const by = new Map<string, { count: number; poster?: string }>();
  let first: string | undefined;
  for (const it of items) {
    const f = by.get(it.category);
    first ??= it.poster;
    if (!f) by.set(it.category, { count: 1, poster: it.poster });
    else { f.count++; f.poster ??= it.poster; }
  }
  const out: Folder[] = [{ id: null, name: all, count: items.length, poster: first }];
  for (const c of cats) { const f = by.get(c.id); if (f) out.push({ id: c.id, name: c.name, ...f }); }
  return out;
}
