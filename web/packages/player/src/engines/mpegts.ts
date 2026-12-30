import type Mpegts from "mpegts.js";
import { loadTwice } from "../again";
import { playWithSound } from "../autoplay";
import { LIBRARY_LOST } from "../diagnose";
import { PlayFailure, type PlayerEngine, type Source } from "../engine";
import type { EngineFacts } from "../facts";
import { elementTracks, type TrackSource } from "../tracks";

/**
 * mpegts.js: a raw MPEG-TS stream over HTTP (the `.ts` links of many IPTV providers, which hls.js does not take
 * and which a TV's own decoder often refuses) played through Media Source. Loaded only when the ladder gets here.
 */
export class MpegTsEngine implements PlayerEngine {
  readonly id = "mpegts";
  readonly plays = "ts" as const;
  private player: Mpegts.Player | null = null;
  private video: HTMLVideoElement | null = null;
  private stopped = false;
  onBroken: ((why: string) => void) | undefined;

  /** [least]: nothing kept ahead but what one read brings (Settings › live buffer, "No buffer"). */
  constructor(private readonly least = false) {}

  supports(source: Source): boolean {
    return typeof MediaSource !== "undefined" && !/\.m3u8?(\?|$)/i.test(source.url);
  }

  async start(video: HTMLVideoElement, source: Source): Promise<void> {
    this.stopped = false;
    this.video = video;
    const { default: lib } = await loadTwice(() => import("mpegts.js")).catch(() => { throw new PlayFailure(this.id, "error", LIBRARY_LOST); });
    if (this.stopped || !lib.isSupported()) throw new PlayFailure(this.id, "unsupported");
    return new Promise<void>((resolve, refuse) => {
      let plays = false;
      const reject = (f: PlayFailure) => { if (plays) { if (!this.stopped) this.onBroken?.(f.message); } else refuse(f); };
      const player = lib.createPlayer(
        { type: "mpegts", isLive: true, url: source.url, ...(source.headers ? { headers: source.headers } : {}) },
        {
          enableWorker: true, lazyLoad: false,
          // A recording has no edge to chase: sent faster than it plays, it jumped to the end of what had come, minutes on.
          liveBufferLatencyChasing: !source.fromStart,
          // Chasing the live edge with mpegts.js' defaults (1.5 s behind, 0.5 s kept) made a TV's picture jump and
          // stall; a little more room keeps it smooth, still close to live.
          liveBufferLatencyMaxLatency: this.least ? 1.5 : 3.0, liveBufferLatencyMinRemain: this.least ? 0.5 : 1.0,
          // A provider that redirects to its stream server: the next reads go there straight.
          reuseRedirectedURL: true,
          // A small stash smooths a provider's uneven delivery (mpegts.js documents stalls on network jitter without it);
          // 128 KB is a fraction of a second of picture, so the first frame is not held back. Played picture is let go soon: a minute of 4K behind the playhead is hundreds of MB a TV's browser has to hold.
          enableStashBuffer: !this.least, stashInitialSize: 128 * 1024, autoCleanupSourceBuffer: true,
          autoCleanupMaxBackwardDuration: 20, autoCleanupMinBackwardDuration: 10,
        },
      );
      this.player = player;
      // An HTTP status of the request goes with the failure ("http error 404"): it names the reason on the error screen.
      player.on(lib.Events.ERROR, (type: string, detail: string, info?: { code?: number }) =>
        reject(new PlayFailure(this.id, "error", `${type}/${detail}${info?.code && info.code >= 100 ? ` http error ${info.code}` : ""}`)));
      video.addEventListener("playing", () => { plays = true; resolve(); }, { once: true });
      player.attachMediaElement(video);
      player.load();
      void Promise.resolve(player.play()).catch(() => playWithSound(video)); // refused: muted until the next key
    });
  }

  /** mpegts.js plays the stream's first audio; whatever the element itself reports is offered. */
  tracks(): TrackSource | null {
    return this.video ? elementTracks(this.video) : null;
  }

  /** What mpegts.js read from the stream: the video codec, the frame rate it declares, the sound's channels. */
  facts(): EngineFacts | null {
    const info = (this.player as unknown as { mediaInfo?: { videoCodec?: string; fps?: number; audioChannelCount?: number } } | null)?.mediaInfo;
    if (!info) return null;
    return { codec: info.videoCodec ?? null, fps: info.fps && info.fps > 0 ? info.fps : null, channels: info.audioChannelCount ?? null };
  }

  stop(): void {
    this.stopped = true;
    this.video = null;
    try { this.player?.destroy(); } catch { /* already gone */ }
    this.player = null;
  }
}
