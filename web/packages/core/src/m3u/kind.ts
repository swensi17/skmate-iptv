import { numberedGroups } from "../vod";
import type { Channel } from "./parse";

/**
 * What a playlist holds, when the viewer says so (#5059, #5152, #5222): everything in it is live TV, or films and
 * series (an episode by its name). "auto" goes by the entries themselves.
 */
export type PlaylistKind = "auto" | "live" | "movies";
export const PLAYLIST_KINDS: readonly PlaylistKind[] = ["auto", "live", "movies"];
export const kindOf = (v: unknown): PlaylistKind => (PLAYLIST_KINDS.indexOf(v as PlaylistKind) > 0 ? (v as PlaylistKind) : "auto");

const FILM_GROUP = /фильм|кино|мульт|медиатек|movie|film|cinema|vod/i;
const SERIES_GROUP = /сериал|series|serial|tv ?shows?/i;
/** "S01E05", "1x05", "1 сезон 5 серия", "Сезон 1 Серия 5". */
const EPISODE = /\bS\d{1,3}\s*[.\-_ ]?\s*E\d{1,4}\b|(?:^|\s)\d{1,2}x\d{2,3}(?:\s|$)|\d+\s*(?:-?й\s*)?сезон.{0,4}?\d+\s*(?:-?я\s*)?сери|сезон\s*\d+.{0,4}?сери[яи]\s*\d+/i;
/** "Блиндаж (2024)", "Блиндаж [2024]", "Блиндаж / 2024": a film is written with its year, a channel is not. */
const YEAR = /[([/]\s*(?:19|20)\d\d\s*(?:[)\],/]|$)/;

/**
 * A film or an episode served as a stream (.m3u8): the address alone says "live", as Android has it. Taken for one only
 * when the group and the name both say so and nothing says "channel": channels of films stand in groups of films too.
 */
function guess(c: Channel): "movie" | "series" | undefined {
  if (c.tvgId || c.catchupDays || c.catchupSource) return c.media;
  const g = c.group || "";
  if (c.media === "series") return c.media;
  const series = SERIES_GROUP.test(g);
  if (series && EPISODE.test(c.name)) return "series";
  if (c.media) return c.media;
  return (series || FILM_GROUP.test(g)) && YEAR.test(c.name) ? "movie" : undefined;
}

/** [entries] sorted by [kind]; the very same list and entries where nothing changes. */
export function asKind(entries: readonly Channel[], kind: PlaylistKind | ((c: Channel) => PlaylistKind)): Channel[] {
  let out: Channel[] | null = null;
  // "Том и Джерри" with 163 films called "1" to "163": one series. Streams stay channels unless the viewer said "films".
  const numbered = numberedGroups(entries);
  for (let i = 0; i < entries.length; i++) {
    const c = entries[i] as Channel;
    const k = typeof kind === "string" ? kind : kind(c);
    const media = k === "live" ? undefined : k === "movies" ? (c.media === "series" || EPISODE.test(c.name) || numbered.has(c.group) ? "series" : "movie") : numbered.has(c.group) && c.media === "movie" ? "series" : guess(c);
    if (media === c.media) { if (out) out.push(c); continue; }
    out ??= entries.slice(0, i);
    const next: Channel = { ...c };
    if (media) next.media = media; else delete next.media;
    out.push(next);
  }
  return out ?? (entries as Channel[]);
}
