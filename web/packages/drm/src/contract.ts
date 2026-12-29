/**
 * What the DRM design needs from the app it runs in, and nothing else. Two apps answer it: the web one
 * (apps/tv/src/drm) and the Android one, over a message port (android/host.ts). Everything here is plain data, so it
 * can cross that port as JSON; what takes time comes back through a callback or an event, never a promise (the oldest
 * TVs have none of their own).
 */
export interface DrmChannel {
  id: string;
  name: string;
  logo?: string;
  /** Days of archive; 0 when the channel keeps none. */
  days: number;
}

export interface DrmCategory {
  key: string;
  label: string;
  /** Places in [DrmData.channels]; null means every channel. */
  items: readonly number[] | null;
}

export interface DrmPlaylist { id: string; name: string; active: boolean }

export interface DrmData {
  channels: readonly DrmChannel[];
  /** The app's own order: favourites, recent, archive, all, then the playlist's groups. */
  categories: readonly DrmCategory[];
  playlists: readonly DrmPlaylist[];
  /** Every channel shown, as places in [channels], where the viewer took "all channels" off the categories. */
  all?: readonly number[] | null;
  loading: boolean;
  /** Why there are no channels, in the viewer's language. */
  error?: string;
}

/** Categories every app has, whatever the playlist. */
export const FAV = "~fav";
export const RECENT = "~recent";
export const ARCHIVE = "~archive";
export const ALL = "~all";

export interface DrmProgramme {
  start: number;
  stop: number;
  title: string;
  /** Can be watched from the archive (the one on air too: from its start). */
  archive?: boolean;
}
export interface DrmNow { now: DrmProgramme | null; next: DrmProgramme | null }
/** [next]: the programmes that follow, ten at most, where the app has them at hand. */
export interface DrmDetails { text?: string; poster?: string; next?: readonly DrmProgramme[] }

export type DrmPhase = "idle" | "loading" | "playing" | "failed";
export interface DrmPlay {
  phase: DrmPhase;
  id: string | null;
  /** The category the channel was opened from: CH+ and CH- walk it. */
  category: string;
  paused: boolean;
  /** A recording: the programme it belongs to. */
  archive: DrmProgramme | null;
  /** "1920x1080", when known. */
  size?: string;
  /** Why it failed, in the viewer's language. */
  error?: string;
}

export interface DrmTrack { id: string; label: string; on: boolean }
export type DrmTrackKind = "audio" | "subs";
/** Whole pixels of the page. */
export interface DrmBox { x: number; y: number; w: number; h: number }

export type DrmEvent = "data" | "guide" | "play" | "look";

export interface DrmHost {
  data(): DrmData;
  play(): DrmPlay;
  /** The moment on the picture, ms of the wall clock: now for live, the recorded moment for a recording. */
  moment(): number;
  on(listener: (what: DrmEvent) => void): () => void;

  /** What is on now, from what is at hand; undefined while it is not known yet ([want] brings it). */
  now(id: string): DrmNow | undefined;
  /** The rows on the screen: their programmes are fetched, "guide" says they are in. */
  want(ids: readonly string[]): void;
  /** The whole programme of a channel, oldest first; [done] may be called again as more of it is read. */
  day(id: string, done: (list: readonly DrmProgramme[]) => void): void;
  details(id: string, p: DrmProgramme, done: (d: DrmDetails) => void): void;

  /** The channel to start with (the one watched last), or null when the list should open instead. */
  last(): { id: string; category: string } | null;
  open(id: string, category: string): void;
  /**
   * The recording of [id] from the moment [at]; false when the channel keeps none there. Not [exact]: a programme left
   * part way goes on from where it was left.
   */
  openAt(id: string, at: number, exact: boolean): boolean;
  live(): void;
  pause(on: boolean): void;
  restart(): void;
  /** The next picture shape; its name comes back. */
  zoom(done: (name: string) => void): void;
  tracks(kind: DrmTrackKind, done: (list: readonly DrmTrack[]) => void): void;
  pickTrack(kind: DrmTrackKind, id: string | null): void;
  /** Where the picture goes; null for the whole screen. [open]: a page or a programme's words stand over it. */
  picture(box: DrmBox | null, open: boolean): void;
  /** The design was taken off the memory while its channel played and is wanted again: it comes back to the bare picture. */
  again?: boolean;

  favorite(id: string): void;
  /** Puts a channel of the category [key] before the channel [before], null for the end: the order the app's own lists keep. */
  move(key: string, id: string, before: string | null): void;
  /** The same for a category of the playlist. */
  moveCategory(key: string, before: string | null): void;
  /** Out of every list; the app's own settings bring it back. */
  hide(id: string): void;
  hideCategory(key: string): void;
  /** The programmes of several channels between two moments, a channel at a time, as they are read. */
  grid(ids: readonly string[], from: number, to: number, done: (id: string, list: readonly DrmProgramme[]) => void): void;
  /** The app's own search, where a page cannot call the keyboard up by itself. */
  search?(): void;
  playlist(id: string): void;
  /** Reads the playlist and the guide again. */
  reload(): void;

  /** The design's own settings: one string, kept with the app's settings. */
  loadPrefs(): string | null;
  savePrefs(text: string): void;
  language(): string;
  /** The app's text size: 1 is the usual one, larger gives larger letters and fewer rows. "look" tells it changed. */
  text?(): number;
  /** The app's size of windows over the picture, on top of [text]: the channel's info follows it. */
  popup?(): number;
  /** The app's "Channels on screen": 0 for Auto. "look" tells it changed. */
  rows?(): number;
  /** The app's size of the preview window: 0 the usual one, 1 and 2 larger. "look" tells it changed. */
  window?(): number;
  /** One of the oldest TVs: beside a list nothing moves by itself but whole lines, at once. A step is slower while something glides. */
  weak?: boolean;
  /** The remote has red, green, yellow and blue keys. */
  colours: boolean;

  /** The app's own settings, over the picture. */
  settings(page: "all" | "playlists"): void;
  /** Back to the Standard version. */
  leave(): void;
  exit(): void;
  /** The design is on the screen and works. */
  ready(): void;
  /** Something broke: the app goes back to its own design. */
  failed(message: string): void;
}
