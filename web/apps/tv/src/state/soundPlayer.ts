import { lastingKey, type TrackOption } from "@skmate/player";
import { useEffect, useState } from "preact/hooks";
import { detectPlatform } from "../platform";
import type { PlayState } from "./usePlayback";

/*
 * A TV's own page decoder may neither list the tracks nor switch them. A track picked by hand is then played by another
 * player, and the channel (or the film) opens on it from then on: the choice was forgotten with the player (#935).
 */
export type SoundPlayer = "avplay" | "hls";
const NAMES: Record<SoundPlayer, string> = { avplay: "skmate.avplay.", hls: "skmate.hlsSubs." };

/** The player [key] opens on for a track picked before; null: the usual one. The key as it was written before 2.9.28 is read too. */
export function playerFor(key: string, live = true): SoundPlayer | null {
  const on = (p: SoundPlayer): boolean => {
    try { return localStorage.getItem(NAMES[p] + lastingKey(key)) === "1" || localStorage.getItem(NAMES[p] + key) === "1"; } catch { return false; }
  };
  return live && detectPlatform() === "tizen" && on("avplay") ? "avplay" : on("hls") ? "hls" : null;
}

export function rememberPlayer(key: string, player: SoundPlayer): void {
  try { localStorage.setItem(NAMES[player] + lastingKey(key), "1"); } catch { /* not remembered */ }
}

/** How long Samsung's player is waited for to list its tracks; one track only: the window says so. */
const LIST_MS = 2_500;

/**
 * Samsung, a stream the page's decoder plays without telling its sound: the Sound button opens Samsung's own player
 * there ([toAvplay]), and the choice once that lists the tracks (#822). Null where there is nothing to ask.
 */
export function useSoundAsk(p: { of: string; state: PlayState; engine: string | null; tracks: readonly TrackOption[]; toAvplay: () => void; open: () => void }): (() => void) | null {
  const [asked, setAsked] = useState(false);
  const { state, engine, tracks } = p;
  useEffect(() => { setAsked(false); }, [p.of]);
  useEffect(() => {
    if (!asked || engine !== "avplay" || state !== "playing") return;
    const open = () => { setAsked(false); p.open(); };
    if (tracks.length > 1) { open(); return; }
    const id = setTimeout(open, LIST_MS);
    return () => clearTimeout(id);
  }, [asked, engine, state, tracks.length]);
  if (detectPlatform() !== "tizen" || engine === null || engine === "avplay" || state !== "playing" || tracks.length > 1) return null;
  return () => { setAsked(true); p.toAvplay(); };
}
