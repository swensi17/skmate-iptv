/** The next opening of the settings goes straight to this subpage of its page (the clock, pressed with a mouse). */
let next: string | null = null;
export const openSubNext = (key: string): void => { next = key; };
export const takeSubNext = (): string | null => { const k = next; next = null; return k; };
