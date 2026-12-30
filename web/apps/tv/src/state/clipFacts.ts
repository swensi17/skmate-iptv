import { useEffect, useState } from "preact/hooks";
import type { Movie, Show } from "@skmate/core";
import { askServer, kinoHall, tubeHere, type KinoFilm, type KinoItem } from "./kino";

/*
 * What the page of a video says about it: a channel's video, or one that SkMate's author added from any site and that no
 * base of films knows. The server asks the site itself, once for everybody; the page opens without waiting for it.
 */

/** [by]: whose it is, [at]: its day, [channel]: the other videos of its channel, when that channel is in the hall. */
export interface ClipFacts { text: string; at: string; views: number; by: string; seconds: number; channel: string }
const kept = new Map<string, ClipFacts>();

/** The name the server knows the video by; null: a film, which TMDB tells of. */
export function clipName(item: Movie | Show): string | null {
  const f = (item as { kino?: KinoFilm }).kino;
  return f && (f.w === "tube" || (f.w === "mine" && /^x[0-9a-f]{10}$/.test(f.id))) ? f.id : null;
}

export async function clipFacts(name: string, ask: (path: string) => Promise<string> = askServer): Promise<ClipFacts | null> {
  const had = kept.get(name);
  if (had) return had;
  try {
    const x = JSON.parse(await ask(`about-${name}.json`)) as { d?: string; a?: string; v?: number; by?: string; s?: number; c?: string };
    const got = { text: x.d ?? "", at: x.a ?? "", views: x.v ?? 0, by: x.by ?? "", seconds: x.s ?? 0, channel: x.c ?? "" };
    kept.set(name, got);
    return got;
  } catch { return null; } // the page does without it, and it is asked again the next time
}

const MORE = 20;
/** The channel's videos around this one: those that came before it first, as they stand in the channel, then the newer ones. */
export function around(all: readonly KinoItem[], id: string): KinoItem[] {
  const at = all.findIndex((x) => x.id === id);
  return [...all.slice(at + 1), ...all.slice(0, Math.max(0, at))].slice(0, MORE);
}

export function useClipFacts(item: Movie | Show): { name: string | null; facts: ClipFacts | null; asked: boolean; more: { name: string; items: KinoItem[] } | null } {
  const name = clipName(item);
  const [got, setGot] = useState<{ name: string; facts: ClipFacts | null } | null>(null);
  const [more, setMore] = useState<{ of: string; name: string; items: KinoItem[] } | null>(null);
  const facts = name === null ? null : got?.name === name ? got.facts : kept.get(name) ?? null;
  useEffect(() => {
    if (name === null) return;
    let live = true;
    void clipFacts(name).then((x) => { if (live) setGot({ name, facts: x }); });
    return () => { live = false; };
  }, [name]);
  const channel = facts?.channel ?? "";
  useEffect(() => {
    if (name === null) return;
    let live = true;
    void kinoHall().then((hall) => {
      const x = (hall.tubes ?? []).find((c) => c.id === channel || tubeHere(c).some((it) => it.id === item.id));
      const items = x ? around(tubeHere(x), item.id) : [];
      if (live && x && items.length > 0) setMore({ of: name, name: x.name, items });
    }, () => undefined);
    return () => { live = false; };
  }, [name, channel]);
  return { name, facts, asked: name === null || got?.name === name, more: more && more.of === name ? more : null };
}

/** "1,2 млн просмотров" by [words]; a small number is named after its word, so that no ending has to agree with it. */
export function viewsText(n: number, words: Record<string, string>, comma: string): string {
  const short = (x: number) => (x < 10 ? String(Math.floor(x * 10) / 10).replace(".", comma) : String(Math.floor(x)));
  if (n >= 1e6) return (words.viewsM as string).replace("{n}", short(n / 1e6));
  if (n >= 1e3) return (words.viewsK as string).replace("{n}", short(n / 1e3));
  return n > 0 ? (words.views as string).replace("{n}", String(n)) : "";
}
