/** Where the focus goes when the side menu or the settings leave the screen (App.tsx). */

/** The row of the open settings to go back to: [last], the one focused last, else their first control. Null: they are not open. */
export function settingsRow(last: HTMLElement | null, doc: Document = document): HTMLElement | null {
  const body = doc.querySelector<HTMLElement>(".st-sheet-layer[data-modal] .st-sheet-body");
  if (!body) return null;
  return last && body.contains(last) ? last : body.querySelector<HTMLElement>("[data-focus]");
}

/** The focus went with what was taken off the screen: nobody has it. */
export function focusLost(doc: Document = document): boolean {
  const on = doc.activeElement;
  return !on || on === doc.body || !doc.contains(on);
}
