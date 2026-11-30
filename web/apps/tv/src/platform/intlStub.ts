/*
 * LG webOS 1-2 (WebKit 538) has no Intl at all: any mention of it threw "Can't find variable: Intl" and every channel
 * row with an archive tag failed to draw. A small stand-in, put in only where Intl is missing: dates through the
 * engine's own methods, no plural rules (the app has its own for that case), nothing else claimed.
 */
export function installIntlStub(root: object = typeof window !== "undefined" ? window : globalThis): boolean {
  const g = root as { Intl?: unknown };
  if (typeof g.Intl !== "undefined") return false;
  function DateTimeFormat(this: unknown, lang?: string, o?: { weekday?: string; day?: string; month?: string }) {
    return {
      format(value?: Date | number): string {
        const d = value === undefined ? new Date() : new Date(value);
        // "Mon Nov 30 2026": the parts the app asks for, in the order it asks.
        const p = d.toDateString().split(" ");
        const parts: string[] = [];
        if (o?.weekday) parts.push(p[0] as string);
        if (o?.day) parts.push(String(d.getDate()));
        if (o?.month) parts.push(p[1] as string);
        return parts.length ? parts.join(" ") : d.toLocaleDateString();
      },
    };
  }
  g.Intl = { DateTimeFormat };
  return true;
}
