/** "05:30" in the viewer's own time zone. */
export function clock(ms: number): string {
  const d = new Date(ms);
  return `${String(d.getHours()).padStart(2, "0")}:${String(d.getMinutes()).padStart(2, "0")}`;
}

/** The start of the half hour at or before [ms]. */
export function floorHalfHour(ms: number): number {
  const half = 30 * 60_000;
  return Math.floor(ms / half) * half;
}

/** What is left of a programme in words: "осталось 24 мин", "осталось 1 ч 05 мин"; "" when it is over. */
export function left(ms: number): { h: number; m: number } | null {
  if (ms <= 0) return null;
  const total = Math.ceil(ms / 60_000);
  return { h: Math.floor(total / 60), m: total % 60 };
}

const days = new Map<string, string>();
/** "ср, 25 нояб." in [lang] (the TV's own when absent), written once per day: old engines make a formatter per call. */
export function dayText(ms: number, lang?: string): string {
  const d = new Date(ms);
  const key = `${lang ?? ""}|${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`;
  let s = days.get(key);
  if (s === undefined) {
    try { s = d.toLocaleDateString(lang, { weekday: "short", day: "numeric", month: "short" }); } catch { s = d.toDateString(); }
    if (days.size > 60) days.clear();
    days.set(key, s);
  }
  return s;
}
