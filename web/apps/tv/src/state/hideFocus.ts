/**
 * Where the cursor goes when a channel is hidden from its menu. The row it was on disappears, and with it the focus:
 * the remote then moved nothing until Back (Android, Vitaly's report PGDXJH). Before hiding, the rows of the same list
 * are noted, the next ones first, then the ones before; after the list is drawn again the first of them still there
 * takes the focus. Copies of the channel (the same address) vanish with it and are passed over by themselves.
 */
export function rowsAround(prefix: string, id: string, root: ParentNode = document): string[] {
  const all = Array.from(root.querySelectorAll<HTMLElement>(`[data-focus^="${prefix}"]`)).map((e) => e.dataset.focus ?? "");
  const at = all.indexOf(`${prefix}${id}`);
  if (at < 0) return [];
  return [...all.slice(at + 1), ...all.slice(0, at).reverse()];
}

/** Focuses the first of [ids] still on the screen; false when none is. */
export function focusSurvivor(ids: readonly string[], root: ParentNode = document): boolean {
  if (ids.length === 0) return false;
  const on = new Map<string, HTMLElement>();
  for (const e of Array.from(root.querySelectorAll<HTMLElement>("[data-focus]"))) on.set(e.dataset.focus ?? "", e);
  for (const id of ids) {
    const el = on.get(id);
    if (el) { el.focus(); return true; }
  }
  return false;
}
