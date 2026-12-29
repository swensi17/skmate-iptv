/*
 * Players of other sites in a frame. Each is told and heard in its own words; what cannot be told (a plain player) is
 * shown as it is, with the site's own buttons for a mouse and a finger.
 */

/** What a player said, in one word for all. "ad": the site's advertisement is on, "on": it is over. */
export interface Heard { at?: number; length?: number; quiet?: boolean; state?: "play" | "pause" | "end" | "error" | "ad" | "on" }
export interface Talk {
  play: object; pause: object; loud: object; hush: object; seek: (to: number) => object;
  /** Said when the page of the player has loaded, and when it begins to play. */
  hello: object[]; begun: object[];
  hear: (d: any) => Heard;
}
const tube = (func: string, args: unknown[] = []) => ({ event: "command", func, args, id: 1, channel: "widget" });
const YOUTUBE: Talk = {
  play: tube("playVideo"), pause: tube("pauseVideo"), loud: tube("unMute"), hush: tube("mute"), seek: (to) => tube("seekTo", [to, true]),
  hello: [{ event: "listening", id: 1, channel: "widget" }, tube("addEventListener", ["onError"])],
  begun: [tube("setOption", ["captions", "track", {}]), tube("unloadModule", ["captions"])],
  hear: (d) => {
    if (d.event === "onError") return { state: "error" };
    const i = d.info && typeof d.info === "object" ? d.info : {}, s = i.playerState;
    return { ...(typeof i.currentTime === "number" ? { at: i.currentTime } : {}), ...(i.duration ? { length: i.duration } : {}), ...(s === 1 ? { state: "play" as const } : s === 2 ? { state: "pause" as const } : s === 0 ? { state: "end" as const } : {}) };
  },
};
const ru = (type: string, data: object = {}) => ({ type: `player:${type}`, data });
const RUTUBE: Talk = {
  play: ru("play"), pause: ru("pause"), loud: ru("unMute"), hush: ru("mute"), seek: (time) => ru("setCurrentTime", { time }),
  // Its own buttons would stand under ours.
  hello: [], begun: [{ type: "player:hideControls" }],
  hear: (d) => {
    const x = d.data ?? {};
    switch (d.type) {
      case "player:durationChange": return x.duration > 0 ? { length: x.duration } : {};
      case "player:currentTime": return { ...(typeof x.time === "number" ? { at: x.time } : {}), ...(x.duration > 0 ? { length: x.duration } : {}) };
      case "player:changeState": return x.state === "playing" ? { state: "play" } : x.state === "paused" || x.state === "pause" ? { state: "pause" } : {};
      case "player:volumeChange": return { quiet: !!x.muted };
      case "player:adStart": return { state: "ad" };
      case "player:adEnd": return { state: "on" };
      case "player:rollState": return { state: x.state === "play" ? "ad" : "on" };
      case "player:playComplete": return { state: "end" };
      case "player:error": return { state: "error" };
      default: return {};
    }
  },
};
const vm = (method: string, value?: unknown) => (value === undefined ? { method } : { method, value });
const VIMEO: Talk = {
  play: vm("play"), pause: vm("pause"), loud: vm("setVolume", 1), hush: vm("setVolume", 0), seek: (to) => vm("setCurrentTime", to),
  hello: ["playProgress", "play", "pause", "finish", "error"].map((x) => vm("addEventListener", x)), begun: [],
  hear: (d) => {
    const x = d.data ?? {}, place = { ...(typeof x.seconds === "number" ? { at: x.seconds } : {}), ...(x.duration > 0 ? { length: x.duration } : {}) };
    switch (d.event) {
      case "playProgress": return { ...place, state: "play" };
      case "play": return { ...place, state: "play" };
      case "pause": return { ...place, state: "pause" };
      case "finish": case "ended": return { state: "end" };
      case "error": return { state: "error" };
      default: return {};
    }
  },
};
const HOSTS: ReadonlyArray<readonly [RegExp, Talk]> = [[/^https:\/\/rutube\.ru\//, RUTUBE], [/^https:\/\/player\.vimeo\.com\//, VIMEO]];
/** How to talk to the player of [clip]: a key is YouTube's, an address a site's. Null: a plain player. */
export const talkOf = (clip: string): Talk | null => (/^https?:/.test(clip) ? HOSTS.find(([at]) => at.test(clip))?.[1] ?? null : YOUTUBE);
/** The address to open a site's player with: it begins by itself. */
export function siteUrl(clip: string): string {
  if (/^https:\/\/rutube\.ru\//.test(clip)) return clip;
  return clip + (clip.indexOf("?") < 0 ? "?" : "&") + "autoplay=1" + (/^https:\/\/player\.vimeo\.com\//.test(clip) ? "&controls=0&playsinline=1" : "");
}
