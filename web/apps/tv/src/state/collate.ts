/**
 * One collator per language, kept. `a.localeCompare(b, "ru")` makes a new one for every comparison on the engines of older
 * TVs (they keep one only for a call without a language), and A-Z over thousands of channels compares tens of thousands
 * of times.
 */
const made = new Map<string, (a: string, b: string) => number>();

export function comparer(lang?: string): (a: string, b: string) => number {
  const key = lang ?? "";
  let c = made.get(key);
  if (!c) {
    try { c = new Intl.Collator(lang).compare; } catch { c = (a, b) => a.localeCompare(b); }
    made.set(key, c);
  }
  return c;
}
