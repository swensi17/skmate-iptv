import { GROUP_ITEMS, type RowDef } from "./SettingsRows";

const plain = (s: string): string => s.toLowerCase().replace(/ё/g, "е");

export interface Found { group: string; keys: string[] }

/**
 * The settings whose name or line has every word of [q], under the group each lives in, in the order of the pages. Those
 * found by name go before those found by their description alone. A row pinned in two groups is listed once.
 */
export function findSettings(q: string, rows: Readonly<Record<string, RowDef>>, limit = 30): Found[] {
  const words = plain(q).split(/\s+/).filter(Boolean);
  if (words.length === 0) return [];
  const seen = new Set<string>();
  const byName: Found[] = [], byLine: Found[] = [];
  let left = limit;
  for (const pass of [byName, byLine]) {
    for (const group of Object.keys(GROUP_ITEMS)) {
      const keys: string[] = [];
      for (const it of GROUP_ITEMS[group] ?? []) {
        if (typeof it !== "string" || seen.has(it) || left === 0) continue;
        const r = rows[it];
        if (!r || r.hidden) continue;
        const text = plain(pass === byName ? r.title : `${r.title} ${r.line ?? ""} ${r.find ?? ""}`);
        if (!words.every((w) => text.indexOf(w) >= 0)) continue;
        seen.add(it);
        keys.push(it);
        left--;
      }
      if (keys.length > 0) pass.push({ group, keys });
    }
  }
  return byName.concat(byLine);
}
