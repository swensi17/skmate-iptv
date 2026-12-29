import type { Channel } from "@skmate/core";
import { engineMemory, inDesktop, pageUrl, warmUp, warmer, type EnginePreference } from "@skmate/player";
import { OLD_TV } from "../platform/oldTv";

/** The picture plays this long before the next channel is looked at: the channel just opened has the line to itself first. */
export const WARM_AFTER_MS = 1_200;
/** How many streams the account has open changes as others in the house watch. */
const ASKED_MS = 30_000;

/** The login in an Xtream channel's address: `…/live/user/pass/12.m3u8`, or without `/live`. */
export function loginIn(url: string): { base: string; user: string; pass: string } | null {
  const m = /^(https?:\/\/[^/?#]+)\/(?:live\/)?([^/?#]+)\/([^/?#]+)\/\d+\.m3u8(?:[?#]|$)/i.exec(url);
  return m ? { base: m[1] as string, user: m[2] as string, pass: m[3] as string } : null;
}

const asked = new Map<string, { at: number; spare: Promise<boolean> }>();

/** The account says it allows one more stream beside those open now (the one on screen among them). */
function spare(l: { base: string; user: string; pass: string }): Promise<boolean> {
  const key = `${l.base}|${l.user}`;
  const had = asked.get(key);
  if (had && Date.now() - had.at < ASKED_MS) return had.spare;
  const answer = fetch(pageUrl(`${l.base}/player_api.php?username=${l.user}&password=${l.pass}`))
    .then((r) => r.json() as Promise<{ user_info?: { max_connections?: string | number; active_cons?: string | number } }>)
    .then((j) => roomFor(j.user_info))
    .catch(() => false);
  asked.set(key, { at: Date.now(), spare: answer });
  return answer;
}

/** Room for one more stream; an account that does not say how many it allows has none. */
export function roomFor(info: { max_connections?: string | number | null; active_cons?: string | number | null } | undefined): boolean {
  const max = Number(info?.max_connections ?? NaN), open = Number(info?.active_cons ?? NaN);
  return max > 0 && Number.isFinite(open) && max - Math.max(1, open) >= 1;
}

/**
 * May [next] be asked for while another channel plays? A provider that allows one connection would cut the picture on
 * screen for it, so only where the account itself says it has room; any other address is opened when chosen, as ever.
 */
export function mayWarm(next: string): Promise<boolean> {
  const login = loginIn(next);
  return login ? spare(login) : Promise.resolve(false);
}

/** hls.js is what would open it: the TV's own decoder fetches a stream itself and takes nothing prepared here. */
function onHls(url: string, engine: EnginePreference): boolean {
  return engine === "hls" || (engine === "auto" && (engineMemory.get(url) ?? engineMemory.ofServer(url)) === "hlsjs");
}

/** Makes [next] ready for CH+ / CH- after a while of [playing]; the answer calls it off. */
export function warmNext(next: Channel, playing: Channel, engine: EnginePreference): () => void {
  if (OLD_TV || inDesktop() || next.url === playing.url || !/\.m3u8(\?|$)/i.test(next.url) || !onHls(next.url, engine)) return () => undefined;
  let off = false;
  const id = setTimeout(() => {
    void mayWarm(next.url).then((ok) => { if (ok && !off) void warmUp({ url: next.url, ...(next.headers ? { headers: next.headers } : {}) }); });
  }, WARM_AFTER_MS);
  return () => { off = true; clearTimeout(id); };
}

/** [url] opens now (null: the player closes): nothing else is loaded beside it. */
export const warmOnly = (url: string | null): void => warmer.only(url);
