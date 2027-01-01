/**
 * Which playlist a row comes from, when every playlist is shown at once (Android PlaylistMark, 2.8.3): the playlist's
 * whole name in its colour, in the row's bottom-right corner. The colour goes by the playlist's place in the list, the
 * order the playlist switcher shows, so marks stay distinct and do not change while the playlists do not.
 */
export interface PlaylistMark { name: string; color: string }

/** Android's palette: the first three are the Stage accents, the rest go on round the colour wheel. */
const PALETTE = ["#e8b64a", "#6fb0ff", "#ff8a7a", "#7be3a4", "#c792ff", "#52dbc8"];

export const markColor = (index: number): string => PALETTE[((index % PALETTE.length) + PALETTE.length) % PALETTE.length]!;

/** The marks by playlist id; none with fewer than two playlists or while one playlist alone is shown. */
export function playlistMarks(list: ReadonlyArray<{ id: string; name: string }>, showingAll: boolean): Map<string, PlaylistMark> {
  const out = new Map<string, PlaylistMark>();
  if (!showingAll || list.length < 2) return out;
  list.forEach((p, i) => out.set(p.id, { name: p.name.trim() || "?", color: markColor(i) }));
  return out;
}

/** The mark of a channel of the joined list (its id ends in "@playlist", playlists.ts joinPlaylists). */
export function markOf(marks: ReadonlyMap<string, PlaylistMark>, channelId: string): PlaylistMark | null {
  if (marks.size === 0) return null;
  const at = channelId.lastIndexOf("@");
  return at < 0 ? null : marks.get(channelId.slice(at + 1)) ?? null;
}

/** Whether a list holds channels of more than one playlist: one of a single playlist needs no marks. Stops at the first other one. */
export function mixesPlaylists(channels: ReadonlyArray<{ id: string }>): boolean {
  const of = (id: string) => id.slice(id.lastIndexOf("@") + 1);
  const first = channels[0] ? of(channels[0].id) : "";
  return channels.some((c) => of(c.id) !== first);
}

/** Whether the rows of a list really show a playlist's name: ids of a single playlist say nothing of it, and there are no marks then. */
export const showsMarks = (mixed: boolean, marks: ReadonlyMap<string, PlaylistMark> | undefined): boolean => mixed && marks !== undefined && marks.size > 0;
