import type { KinoFilm, KinoItem } from "./kino";

/** The ten most watched, as the server counts them: it gives the ids in their places, the app only shows them. */
const TEN = 10, LEAST = 4;

/** The films of the server's list in its order, also those too old for every other row. */
export function topItems(ids: readonly string[] | undefined, byId: ReadonlyMap<string, KinoFilm>, make: (f: KinoFilm) => KinoItem): KinoItem[] {
  const out: KinoItem[] = [];
  Array.from(new Set(Array.isArray(ids) ? ids : [])).forEach((id) => {
    const f = byId.get(id), it = f && f.n && f.p ? make(f) : null;
    if (it && (it.kino.l ?? it.kino.yt ?? it.kino.u ?? []).length > 0) out.push(it);
  });
  return out;
}
/** The row: the first ten there are. Null when there are too few of them, the row is then made as before. */
export const tenOf = (top: readonly KinoItem[] | undefined): KinoItem[] | null => (top && top.length >= LEAST ? top.slice(0, TEN) : null);
