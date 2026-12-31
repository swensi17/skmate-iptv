import { useEffect, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { askServer, clipOf } from "./kino";
import { lookupFacts, numberOf, type FactsSettings } from "./filmFacts";

/*
 * The ads and the intro of what plays, as viewers marked them: a YouTube video by SponsorBlock, an episode or a film by
 * TheIntroDB. The server asks both, once for everybody. The marks of a YouTube video were made on this very file, so
 * they may be left by themselves; an episode of a playlist or of the library may be cut otherwise, and only gets a button.
 */

export type SkipKind = "ad" | "intro" | "recap" | "ask";
export interface Skip { from: number; to: number; kind: SkipKind; /** It may be left without being asked. */ sure: boolean }
export interface Marks { /** The length of the marked video in seconds, 0: not known. */ length: number; parts: Skip[] }

/** The button stands so long before the part is left by itself, in seconds of the film. */
export const SKIP_WAIT_S = 4;
/** Another cut of the video: its marks are somewhere else. */
const SAME_S = 3;
/** So little left of a part is not worth a button. */
const LEAST_S = 2;

export function readMarks(text: string): Marks {
  const got = JSON.parse(text) as { d?: number; s?: Array<[number, number, SkipKind]> };
  const length = got.d ?? 0;
  return { length, parts: (got.s ?? []).filter((x) => x[1] > x[0]).map((x) => ({ from: x[0], to: x[1], kind: x[2], sure: length > 0 })) };
}

/** What the viewer lets be skipped: null, nothing of this kind; else whether it may go by itself. */
export function mayGo(mode: "auto" | "ads" | "intros" | "ask" | "off", kind: SkipKind): boolean | null {
  if (mode === "off") return null;
  if (mode === "ask") return false;
  const ad = kind === "ad" || kind === "ask";
  return mode === "auto" || (mode === "ads") === ad ? true : null;
}

/** The part that plays at [at], both in seconds. One that runs to the very end is never left by itself: it would close the film. */
export function skipAt(marks: Marks | null, at: number, length: number): Skip | null {
  if (!marks || !(length > 0) || !isFinite(length)) return null;
  if (marks.length > 0 && Math.abs(marks.length - length) > SAME_S) return null;
  const x = marks.parts.filter((p) => at >= p.from - .3 && at < p.to - LEAST_S && p.from < length)[0];
  return x ? (x.to >= length - SAME_S ? { ...x, to: length, sure: false } : x) : null;
}

/** The name the server knows the marks by; null: nobody marks this. */
export async function skipName(url: string, item: Movie | Show | undefined, kind: "movie" | "series" | undefined, part: { season: number; episode: number } | null, s: FactsSettings): Promise<string | null> {
  const clip = clipOf(url);
  if (clip && /^[\w-]{11}$/.test(clip)) return `yt-${clip}`;
  if (!item || !kind || (kind === "series" && !part)) return null;
  const type = kind === "movie" || (item as { film?: boolean }).film ? "movie" : "tv";
  if (type === "movie" && kind === "series") return null; // a film in parts: the marks are of the whole
  // A film on a site (Rutube) is asked for by its own number alone: a channel's video or a programme only sounds like one.
  const id = numberOf(item, type) ?? (clip ? null : (await lookupFacts(item, type, s))?.id);
  return !id ? null : type === "movie" ? `movie-${id}` : `tv-${id}-${part!.season}-${part!.episode}`;
}

export function useSkips(on: boolean, url: string, item: Movie | Show | undefined, kind: "movie" | "series" | undefined, part: { season: number; episode: number } | null, s: FactsSettings): Marks | null {
  const [got, setGot] = useState<{ url: string; marks: Marks } | null>(null);
  useEffect(() => {
    if (!on) return;
    let live = true;
    void skipName(url, item, kind, part, s).then((name) => (name ? askServer(`skip-${name}.json`) : null))
      .then((text) => { if (live && text) setGot({ url, marks: readMarks(text) }); }).catch(() => undefined); // no marks: it plays as it is
    return () => { live = false; };
  }, [on, url]);
  return on && got?.url === url ? got.marks : null;
}
