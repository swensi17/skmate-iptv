import { useEffect, useState } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { comparer } from "./collate";

/** The order of the channels: one for the channels screen and for the list over the picture. */
export type Sort = "provider" | "az" | "za" | "number" | "recent";
export const SORTS: readonly Sort[] = ["provider", "az", "za", "number", "recent"];
const SORT_KEY = "skmate.liveSort";

export function loadSort(): Sort {
  try { const v = localStorage.getItem(SORT_KEY) as Sort | null; return v && SORTS.includes(v) ? v : "provider"; } catch { return "provider"; }
}

export function sorted(list: readonly Channel[], sort: Sort, recents: readonly Channel[]): readonly Channel[] {
  if (sort === "provider" || sort === "number") return list;
  if (sort === "recent") {
    const order = new Map(recents.map((c, i) => [c.id, i]));
    return list.map((c, i) => ({ c, i })).sort((a, b) => (order.get(a.c.id) ?? 1e9) - (order.get(b.c.id) ?? 1e9) || a.i - b.i).map((x) => x.c);
  }
  const byName = comparer("ru");
  const copy = [...list].sort((a, b) => byName(a.name, b.name));
  return sort === "az" ? copy : copy.reverse();
}

const watching = new Set<(s: Sort) => void>();
/** The order, the same on both screens at once: changed in one, the other follows. */
export function useSort(): [Sort, (s: Sort) => void] {
  const [sort, set] = useState<Sort>(loadSort);
  useEffect(() => { watching.add(set); return () => { watching.delete(set); }; }, []);
  return [sort, (v) => { try { localStorage.setItem(SORT_KEY, v); } catch { /* this session only */ } set(v); watching.forEach((f) => f(v)); }];
}
