/**
 * Settings > Remote buttons, as the Android player reads them (engine/core LiveKeys.kt, player/PlayerHud.kt:660-770): the
 * job the viewer gave OK and the arrows on a channel. The page stores the label key of the chosen action per key
 * (`ok`, `up`, `down`, `left`, `right`); a key left alone does what it always did.
 */
import type { Key } from "../i18n";

export type LiveKeyName = "ok" | "up" | "down" | "left" | "right" | "back";
export type LiveJob = "info" | "list" | "history" | "next" | "previous" | "last" | "rewind" | "forward" | "pause" | "describe" | "restart" | "archive" | "guide" | "nothing"
  | "all" | "live" | "settings" | "favorite" | "audio" | "subtitles" | "aspect" | "multiview" | "sleep" | "exit" | "library" | "search" | "leave";

/** The jobs that press a button of the player (state/playerTiles.ts). */
export const LIVE_JOB_TILES: Partial<Record<LiveJob, string>> = {
  library: "tb-library", search: "tb-search", settings: "tb-settings", favorite: "tb-fav", audio: "tb-audio", subtitles: "tb-subs", aspect: "tb-aspect", multiview: "tb-mv", sleep: "tb-sleep", exit: "tb-exit",
};

/** LiveKeyMap.defaultFor: OK info, ▲ next channel, ▼ previous channel, ◀ the list, ▶ the history, Back out to the channels. */
export const LIVE_KEY_DEFAULT: Record<LiveKeyName, LiveJob> = { ok: "info", up: "next", down: "previous", left: "list", right: "history", back: "leave" };

export const BY_LABEL: Record<string, LiveJob> = {
  sa_settings_live_key_action_info: "info",
  sa_settings_live_key_action_list: "list",
  sa_settings_live_key_action_history: "history",
  sa_settings_live_key_action_next: "next",
  sa_settings_live_key_action_previous: "previous",
  sa_settings_live_key_action_last: "last",
  sa_settings_live_key_action_rewind: "rewind",
  sa_settings_live_key_action_forward: "forward",
  sa_settings_live_key_action_pause: "pause",
  sa_settings_live_key_action_describe: "describe",
  sa_settings_live_key_action_restart: "restart",
  sa_settings_live_key_action_archive: "archive",
  sa_settings_live_key_action_guide: "guide",
  sa_settings_live_key_action_nothing: "nothing",
  allChannels: "all",
  // Named as the buttons they press.
  tbGoLive: "live",
  tbLibrary: "library",
  navSearch: "search",
  navSettings: "settings",
  tbFavorite: "favorite",
  pfAudio: "audio",
  pfSubtitles: "subtitles",
  tbAspect: "aspect",
  tbMultiview: "multiview",
  tbSleep: "sleep",
  sa_common_exit: "exit",
  backUsual: "leave",
};

/** Said plainer than Android's words, which left viewers looking for what was already there (#5045). */
const WORDS: Record<string, Key> = { sa_settings_live_key_action_history: "tbRecent", sa_settings_live_key_action_archive: "keyProgramme" };
export const wordOf = (label: string): Key => WORDS[label] ?? (label as Key);

/** What the viewer chose for [key] (the key's usual job when nothing, or something unknown, is stored). */
export function liveKeyJob(map: Record<string, string> | undefined, key: LiveKeyName): LiveJob {
  return BY_LABEL[map?.[key] ?? ""] ?? LIVE_KEY_DEFAULT[key];
}

/** LiveKeyMap.isCustom: something other than the key's usual job. */
export function liveKeyIsCustom(map: Record<string, string> | undefined, key: LiveKeyName): boolean {
  return liveKeyJob(map, key) !== LIVE_KEY_DEFAULT[key];
}

/**
 * Whether the viewer's job applies now (PlayerHud.kt:`free`): with the controls hidden always; on the info line for OK and
 * the sideways arrows (▲ ▼ move through the controls there). The timeline and the tiles keep their keys.
 */
export function liveKeyFree(shown: boolean, step: "info" | "seek" | "tiles", key: LiveKeyName): boolean {
  if (key === "back") return !shown; // on the controls it puts them away
  return !shown || (step === "info" && key !== "up" && key !== "down");
}

/** LIVE_KEY_REPEATS: a held key goes on zapping and rewinding; the other jobs happen once. */
export function liveJobRepeats(job: LiveJob): boolean {
  return job === "next" || job === "previous" || job === "rewind" || job === "forward";
}

/** Back given a job of its own still leaves the player: pressed again this soon after the last Back, it always does (#4927). */
export const BACK_TWICE_MS = 2500;
export const backLeaves = (map: Record<string, string> | undefined, last: number, now: number): boolean =>
  liveKeyJob(map, "back") === "leave" || now - last < BACK_TWICE_MS;

/**
 * Whether Back on the channel list over the picture leaves the picture too: the list was opened by Back itself. Not when
 * other channels were put on from the list meanwhile: then Back brings the first one again, as from a list opened with OK (#5975).
 */
export const listBackLeaves = (byBack: boolean, openedByBack: boolean, start: string | null, playing: string): boolean =>
  byBack && openedByBack && (start === null || start === playing);
