import type { Channel } from "@skmate/core";
import { agentOf, engineMemory, hlsFile, looksLikeHls, type EnginePreference } from "@skmate/player";
import { detectPlatform } from "../platform";
import { afterFirstScreen, whenQuiet } from "../platform/idle";

/*
 * hls.js ahead of the first channel. Reading and starting it holds an old engine for a second or more (Chromium 53),
 * and it used to fall under the first press. The TV's own decoder opens most channels without it.
 */

/** Channels looked at, and providers among them. */
const LOOKED_AT = 60, SERVERS = 3;

/** "run": it opens these channels. "fetch": it may be needed, only its file is brought near. "none": others play them. */
export type Need = "none" | "fetch" | "run";

export function needOf(channels: readonly Pick<Channel, "url" | "headers">[], engine: EnginePreference, own: boolean, tizen: boolean, memory: Pick<typeof engineMemory, "get" | "ofServer"> = engineMemory): Need {
  const servers: string[] = [];
  let need: Need = "none";
  for (let i = 0; i < channels.length && i < LOOKED_AT && servers.length < SERVERS; i++) {
    const c = channels[i] as Pick<Channel, "url" | "headers">;
    if (!looksLikeHls(c.url)) continue;
    // The page's own decoder sends no headers; Samsung's sends the one name.
    const headers = Object.keys(c.headers ?? {}).length > 0;
    if (headers && !(tizen && agentOf(c.headers) !== null)) return "run";
    if (engine === "hls") return "run";
    const server = c.url.split("/", 3).join("/");
    if (servers.indexOf(server) >= 0) continue;
    servers.push(server);
    // A player chosen by hand goes first whatever opened the channel before.
    const known = engine === "auto" ? memory.get(c.url) ?? memory.ofServer(c.url) : null;
    if (known === "hlsjs" || (!known && !own)) return "run";
    if (!known) need = "fetch";
  }
  return need;
}

/** The page's `<video>` says it opens a playlist itself. */
const ownHls = (): boolean => { try { return document.createElement("video").canPlayType("application/vnd.apple.mpegurl") !== ""; } catch { return false; } };

/** Into the browser's cache and no further: nothing is read or started. A package on the TV has it at hand. */
function fetchHls(): void {
  const file = hlsFile();
  if (!file || !/^https?:/.test(file)) return;
  const l = document.createElement("link");
  l.rel = "prefetch"; l.href = file;
  document.head.appendChild(l);
}

let done: Need = "none", library: (() => void) | null = null;
/** What reads and starts the library (main.tsx); without it nothing is made ready. */
export const readyStreams = (run: () => void): void => { library = run; };
/** Called with each list; what was done for an earlier one is not done again. Returns what calls it off. */
export function prepareStreams(channels: readonly Channel[], engine: EnginePreference): () => void {
  const run = library;
  if (!run || channels.length === 0 || done === "run" || typeof MediaSource === "undefined") return () => undefined;
  let off = false, stop = () => { /* not waiting yet */ };
  afterFirstScreen(() => {
    if (off) return;
    const need = needOf(channels, engine, ownHls(), detectPlatform() === "tizen");
    if (need === "none" || done === "run") return;
    if (done === "none") { done = "fetch"; fetchHls(); }
    if (need === "run") stop = whenQuiet(() => { done = "run"; run(); });
  });
  return () => { off = true; stop(); };
}
