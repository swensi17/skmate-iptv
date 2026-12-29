export * from "./engine";
export * from "./ladder";
export * from "./tracks";
export * from "./place";
export { LG_SUBTITLE_BASE } from "./lgTracks";
export * from "./zoom";
export * from "./memory";
export * from "./facts";
export * from "./diagnose";
export * from "./engineMemory";
export * from "./probe";
export * from "./wake";
export { NativeEngine } from "./engines/native";
export * from "./warm";
export { HlsJsEngine, preloadHls, warmUp, type HlsOptions } from "./engines/hls";
export { MpegTsEngine } from "./engines/mpegts";
export { AvPlayEngine, agentOf, avFacts, avPicture, avTrackOption, PLANE_ATTR } from "./engines/avplay";

import { HlsJsEngine } from "./engines/hls";
import { MpegTsEngine } from "./engines/mpegts";
import { NativeEngine } from "./engines/native";
import { AvPlayEngine } from "./engines/avplay";
import { AV_LEAST_S, leastBuffer } from "./least";
import type { PlayerEngine } from "./engine";

/** Which decoder opens a channel: the TV's own, hls.js, mpegts.js, or in turn (auto). */
export type EnginePreference = "auto" | "native" | "hls" | "mpegts" | "avplay";

export interface EngineOptions {
  preference?: EnginePreference;
  /** Seconds of video hls.js keeps ahead of the picture. */
  bufferSeconds?: number;
  /** Timeshift: open the live stream this many seconds behind its edge. Only hls.js can, so it alone is used. */
  liveBehindSeconds?: number;
  /** Take no picture taller than this many lines (hls.js can; a tile of the multiview that has no sound). */
  maxHeight?: number;
  /**
   * hls.js before the decoder of the page. A desktop browser reports native HLS as possible, then spends the first
   * segment (seconds, on a slow provider) finding out that it cannot play the stream, and hls.js starts over.
   * A TV's own decoder is the lightest and knows its codecs, so there native stays first.
   */
  hlsFirst?: boolean;
  /**
   * The stream asks for a User-Agent: only Samsung's own player sends one (a browser drops it), so on a Tizen it goes
   * first. Elsewhere it takes nothing and the order is as usual.
   */
  agentFirst?: boolean;
  /** The picture has to stay silent (the preview with its sound off): Samsung's own player cannot be muted, so it is left out. */
  silent?: boolean;
  /** Seconds Samsung's own player loads before the first picture (a live channel on the oldest TVs); its own amount without it. */
  avStartSeconds?: number;
}

/** The engines in the order they are tried. By default the TV's own decoder first, then hls.js for `.m3u8`, then mpegts.js for raw `.ts`. */
export function defaultEngines(options: EngineOptions = {}): PlayerEngine[] {
  const all = enginesFor(options);
  return options.silent && !inDesktop() ? all.filter((e) => e.id !== "avplay") : all;
}

/** The Windows and Linux app: libmpv plays everything under the page (branch `desktop`, ui/bridge/player.js). */
export const inDesktop = (): boolean => typeof window !== "undefined" && "skmateMpv" in window;

function enginesFor(options: EngineOptions): PlayerEngine[] {
  if (inDesktop()) return [new AvPlayEngine()];
  const native = new NativeEngine();
  const hls = new HlsJsEngine({ bufferSeconds: options.bufferSeconds, liveBehindSeconds: options.liveBehindSeconds, maxHeight: options.maxHeight });
  if (options.liveBehindSeconds) return [hls];
  // A capped picture is only possible on hls.js: it goes first, the TV's own decoder takes what hls.js cannot open.
  if (options.maxHeight && (options.preference ?? "auto") === "auto") return [hls, native, new MpegTsEngine()];
  const least = leastBuffer(options.bufferSeconds);
  const mpegts = new MpegTsEngine(least);
  const samsung = new AvPlayEngine(options.avStartSeconds ?? (least ? AV_LEAST_S : undefined));
  const auto = options.hlsFirst ? [hls, native, mpegts] : [native, hls, mpegts];
  // A chosen player goes first and the others follow: each takes only its own kind of address (MPEG-TS a raw `.ts`
  // stream, hls.js an `.m3u8`), so a choice of one alone left most channels black ("MPEG-TS does not work at all",
  // webOS 25 #1452). The engine that plays is named on screen, so the choice stays visible.
  const first = (e: PlayerEngine) => [e, ...auto.filter((x) => x !== e)];
  switch (options.preference ?? "auto") {
    case "native": return first(native);
    case "hls": return first(hls);
    case "mpegts": return first(mpegts);
    // Samsung's player: chosen in the settings (Tizen), or asked for to choose the sound of a raw stream.
    case "avplay": return first(samsung);
    // Samsung's own player is the last resort on every Tizen, not only the oldest: a stream the page's decoders refuse
    // often still plays in the TV's own pipeline (it takes HLS and raw TS with no work in the page). Elsewhere it
    // takes nothing (supports() is false off Tizen), so it costs nothing there.
    default: return options.agentFirst ? [samsung, ...auto] : [...auto, samsung];
  }
}
