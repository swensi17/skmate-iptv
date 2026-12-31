/** Where the focus goes when the side menu or the settings leave the screen (App.tsx). */

/** The row of the open settings to go back to: [last], the one focused last, else their first control. Null: they are not open. */
export function settingsRow(last: HTMLElement | null, doc: Document = document): HTMLElement | null {
  const sheet = doc.querySelector<HTMLElement>(".st-sheet-layer[data-modal] .st-sheet"); // both its columns
  if (!sheet) return null;
  return last && sheet.contains(last) ? last : sheet.querySelector<HTMLElement>(".st-sheet-body [data-focus]");
}

/** The focus went with what was taken off the screen: nobody has it. */
export function focusLost(doc: Document = document): boolean {
  const on = doc.activeElement;
  return !on || on === doc.body || !doc.contains(on);
}

/** ◀ in the categories: what stands before [on] in its own line (the search beside its ✕), else the side menu, which puts the focus on the open place. */
export function leftOfCats(on: Element | null, doc: Document = document): HTMLElement | null {
  const line = on?.closest(".search-entry");
  const all = line ? Array.from(line.querySelectorAll<HTMLElement>("[data-focus]")) : [];
  return all[all.indexOf(on as HTMLElement) - 1] ?? doc.querySelector<HTMLElement>(".tb-rail [data-focus]");
}
