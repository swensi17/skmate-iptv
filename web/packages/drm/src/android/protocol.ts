import type { DrmBox, DrmCategory, DrmPlay, DrmPlaylist, DrmTrack, DrmTrackKind } from "../contract";
import type { KeyName } from "../keys";

/*
 * What crosses the message port between the page and the Android app: JSON texts, nothing else. The Kotlin side is
 * tv.own.owntv.features.drm (DrmProtocol.kt); a change here is a change there. Long lists come in parts so the page is
 * never stopped by one big text.
 */

/** A channel: id, name, logo, archive days. */
export type ChannelRow = [string, string, string, number];
/** A programme: start, stop, title, 1 when it can be watched again. */
export type ProgrammeRow = [number, number, string, number];

/** From the app to the page. */
export type FromApp =
  | { t: "hello"; language: string; prefs: string | null; last: { id: string; category: string } | null; again?: boolean }
  | { t: "channels"; from: number; total: number; list: ChannelRow[] }
  | { t: "lists"; categories: DrmCategory[]; playlists: DrmPlaylist[]; loading: boolean; error?: string }
  /** [moment]: on the picture at [at]; it runs on from there unless paused. */
  | { t: "play"; play: Omit<DrmPlay, "archive"> & { archive: ProgrammeRow | null }; moment: number; at: number }
  | { t: "now"; list: Record<string, [ProgrammeRow | null, ProgrammeRow | null]> }
  | { t: "day"; id: string; list: ProgrammeRow[] }
  | { t: "details"; n: number; text?: string; poster?: string; next?: ProgrammeRow[] }
  /** One channel of those asked for by "grid" [n]. */
  | { t: "grid"; n: number; id: string; list: ProgrammeRow[] }
  | { t: "tracks"; n: number; list: DrmTrack[] }
  | { t: "zoom"; n: number; name: string }
  | { t: "key"; key: KeyName; down: boolean; repeat: boolean }
  /** [text]: the app's text size, 1 is the usual one; [popup]: that of its windows over the picture. */
  | { t: "suspend"; on: boolean; text?: number; popup?: number };

/** From the page to the app. */
export type ToApp =
  | { t: "ready" } | { t: "failed"; message: string }
  | { t: "open"; id: string; category: string } | { t: "openAt"; id: string; at: number; exact: boolean } | { t: "live" }
  | { t: "pause"; on: boolean } | { t: "restart" } | { t: "zoom"; n: number } | { t: "tracks"; n: number; kind: DrmTrackKind } | { t: "pickTrack"; kind: DrmTrackKind; id: string | null }
  | { t: "picture"; box: DrmBox | null; open: boolean; width: number; height: number }
  | { t: "want"; ids: string[] } | { t: "day"; id: string } | { t: "details"; n: number; id: string; start: number; title: string }
  | { t: "favorite"; id: string } | { t: "hide"; id: string } | { t: "hideCategory"; key: string } | { t: "search" }
  /** [before]: the channel or the category it is put before, null for the end. */
  | { t: "move"; key: string; id: string; before: string | null } | { t: "moveCategory"; key: string; before: string | null }
  | { t: "grid"; n: number; ids: string[]; from: number; to: number } | { t: "playlist"; id: string } | { t: "reload" } | { t: "prefs"; text: string }
  | { t: "settings"; page: "all" | "playlists" } | { t: "leave" } | { t: "exit" };
