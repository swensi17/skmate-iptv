import type Hls from "hls.js";
import { loadTwice } from "../again";
import { playWithSound } from "../autoplay";
import { PlayFailure, type PlayerEngine, type Source } from "../engine";
import { isDenyClip, LIBRARY_LOST } from "../diagnose";
import { codecName, type EngineFacts } from "../facts";
import { hlsTracks, type HlsTrackApi, type TrackSource } from "../tracks";
import { leastBuffer, mostAhead } from "../least";
import { lineFor, warmer, warmLoader } from "../warm";

/** How many times the whole decoder is rebuilt, and how many times one decoder tries to heal itself. */
const REBUILDS = 2;
const MEDIA_RECOVERIES = 2;
const NETWORK_RETRIES = 1;
/** A damaged picture this long after the last one is a new trouble with recoveries of its own. */
const MEDIA_CALM_MS = 60_000;

/** `localStorage.setItem("skmate.hlsdebug", "1")` turns on hls.js' own log: the way to see why one channel will not play. */
function debugOn(): boolean {
  try { return localStorage.getItem("skmate.hlsdebug") === "1"; } catch { return false; }
}

/** A stream that changes its codec on the fly needs a fresh decoder: hls.js says so with this reason. */
class NeedsRebuild extends PlayFailure {}

/**
 * hls.js on top of Media Source: for TVs whose own decoder does not take HLS, and for playlists that need
 * headers. The library is large, so it is fetched only when the ladder actually reaches this engine.
 * Fatal errors are healed the way hls.js documents (media recovery, one network retry, a rebuilt decoder)
 * before the engine gives up and lets the ladder move on.
 */
export interface HlsOptions {
  bufferSeconds?: number | undefined;
  /** Timeshift: start this many seconds behind the live edge and keep the played picture to wind back in. */
  liveBehindSeconds?: number | undefined;
  /** The tallest picture to take, in lines (a multiview tile without the sound: 720, as on Android); absent for the best there is. */
  maxHeight?: number | undefined;
}

/**
 * The quality level to cap at: the best one whose picture is no taller than [maxHeight] lines, else the lowest.
 * [heights] are the levels' heights in hls.js's order (by bitrate); a level that names none (0) is never preferred.
 */
export function capLevelFor(heights: readonly number[], maxHeight: number): number {
  let best = -1;
  let lowest = -1;
  heights.forEach((h, i) => {
    if (!(h > 0)) return;
    if (h <= maxHeight && (best < 0 || h >= (heights[best] as number))) best = i;
    if (lowest < 0 || h < (heights[lowest] as number)) lowest = i;
  });
  return best >= 0 ? best : Math.max(0, lowest);
}

/**
 * What the last stream measured of the connection, carried to the next one: a fresh hls.js guesses 0.5 Mbit/s,
 * starts on the lowest picture and spends a fragment or two climbing. Starting from the real figure, a zap opens
 * on the level it will stay on.
 */
let lastBandwidth = 0;
/** Kept between runs as well, so the first channel after the app starts opens on its level too; a little less is trusted. */
const BANDWIDTH_KEY = "skmate.bandwidth.v1";
const KEPT_SHARE = 0.7;
function knownBandwidth(): number {
  if (lastBandwidth > 0) return lastBandwidth;
  try { const v = Number(localStorage.getItem(BANDWIDTH_KEY)); return Number.isFinite(v) && v > 0 ? v * KEPT_SHARE : 0; } catch { return 0; }
}
function keepBandwidth(bw: number): void {
  lastBandwidth = bw;
  try { localStorage.setItem(BANDWIDTH_KEY, String(Math.round(bw))); } catch { /* full or none: this run only */ }
}
/** The one that plays: its measure is newer than the last stream's. */
let playing: Hls | null = null;
/** Load hls.js ahead (it is the larger part of the player), so the first channel does not wait for it. */
export function preloadHls(): void { void library().catch(() => undefined); }
const library = () => import("hls.js");
/** The address of its file in the built app, read from the import itself (its name carries a hash); null where there is none. */
export function hlsFile(code = String(library), base = import.meta.url): string | null {
  const name = /["'`]([^"'`]*\bhls-[\w-]+\.(?:js|chunk))["'`]/.exec(code)?.[1];
  if (!name) return null;
  try { return new URL(name, base).href; } catch { return null; }
}
/** The channel at [source] made ready to open at once (warm.ts): the caller has made sure the provider allows it. */
export function warmUp(source: Source): Promise<void> {
  const bandwidth = playing?.bandwidthEstimate || knownBandwidth();
  const level = playing?.levels[playing.currentLevel];
  // A slow line belongs to the picture on screen.
  if (!lineFor(bandwidth, Math.max(level?.bitrate ?? 0, level?.realBitrate ?? 0))) return Promise.resolve();
  const dpr = typeof window !== "undefined" ? window.devicePixelRatio || 1 : 1;
  const tall = typeof window !== "undefined" ? Math.max(720, window.innerHeight * dpr) : 1080;
  const plays = (codecs: string) => codecs === "" || (typeof MediaSource !== "undefined" && MediaSource.isTypeSupported(`video/mp4; codecs="${codecs}"`));
  return warmer.start(source.url, { headers: source.headers, bandwidth, maxHeight: tall, plays });
}
/** Played live picture kept behind the playhead: a TV's memory is small and an evening of live TV is long. */
const LIVE_BACK_BUFFER_S = 10;
/** The same for a 4K level. */
const UHD_BACK_BUFFER_S = 3;

/** How much played live picture hls.js keeps to wind back in while timeshifting (the browser may keep less). */
const TIMESHIFT_BACK_BUFFER_S = 900;

/**
 * An `.m3u8` address, or one that names no file type at all (a Stalker channel of the Windows app, a provider's
 * `/play/123`): what it holds is only known once opened, so hls.js has a go before mpegts.js. Pure, so it is tested.
 */
export function looksLikeHls(url: string): boolean {
  if (/\.m3u8(\?|$)/i.test(url)) return true;
  let path: string;
  try { path = new URL(url).pathname; } catch { return false; }
  const last = path.split("/").pop() ?? "";
  return !/\.[a-z0-9]{1,5}$/i.test(last);
}

/**
 * Whether what is asked for goes past the browser's disk cache: a piece of live picture is never asked for twice, yet
 * each one was written to the disk. A recording, a film and winding back in a live channel do ask again for what was
 * played: those are cached as before. Only where hls.js plays; the TV's own player keeps its own cache.
 */
export function pastDisk(context: object, windsBack: boolean, live: (level: number) => boolean | undefined): boolean {
  const frag = (context as { frag?: { level?: number; type?: string } }).frag;
  return !windsBack && !!frag && frag.type === "main" && typeof frag.level === "number" && live(frag.level) === true;
}

type Heard = { video?: string | undefined; channels?: number | undefined };
/** The codec and the number of channels in a piece as hls.js took it apart; [was] stays for what it does not say. */
export function heardIn(tracks: object, was: Heard): Heard {
  const t = tracks as { video?: { codec?: string }; audio?: { metadata?: { channelCount?: number } }; audiovideo?: { codec?: string } };
  const n = t.audio?.metadata?.channelCount;
  const av = t.audiovideo?.codec?.split(",").find((c) => codecName(c)?.startsWith("H."));
  return { video: t.video?.codec || av || was.video, channels: n && n > 0 ? n : was.channels };
}

export class HlsJsEngine implements PlayerEngine {
  readonly id = "hlsjs";
  readonly plays = "hls" as const;

  /** What the pieces themselves hold: a playlist without a master one says nothing of the codecs and the sound. */
  private heard: Heard = {};

  constructor(private readonly options: HlsOptions = {}) {}
  private hls: Hls | null = null;
  private video: HTMLVideoElement | null = null;
  private stopped = false;
  /** This stream has measured the connection: until then the estimate is only the one it was given. */
  private measured = false;
  onBroken: ((why: string) => void) | undefined;

  supports(source: Source): boolean {
    return typeof MediaSource !== "undefined" && looksLikeHls(source.url);
  }

  async start(video: HTMLVideoElement, source: Source): Promise<void> {
    this.stopped = false;
    this.video = video;
    const { default: HlsLib } = await loadTwice(library).catch(() => { throw new PlayFailure(this.id, "error", LIBRARY_LOST); });
    if (this.stopped || !HlsLib.isSupported()) throw new PlayFailure(this.id, "unsupported");
    for (let attempt = 0; ; attempt++) {
      try {
        await this.once(HlsLib, video, source);
        return;
      } catch (e) {
        this.destroy();
        if (this.stopped || !(e instanceof NeedsRebuild) || attempt >= REBUILDS) throw e;
        video.removeAttribute("src");
        video.load(); // a clean element for the new decoder
      }
    }
  }

  private once(HlsLib: typeof Hls, video: HTMLVideoElement, source: Source): Promise<void> {
    const bandwidth = knownBandwidth();
    this.measured = false;
    this.heard = {};
    return new Promise<void>((resolve, refuse) => {
      let plays = false;
      const reject = (f: PlayFailure) => { if (plays) { if (!this.stopped) this.onBroken?.(f.message); } else refuse(f); };
      const hls: Hls = new HlsLib({
        debug: debugOn(),
        ...(this.options.bufferSeconds ? { maxBufferLength: this.options.bufferSeconds, maxMaxBufferLength: mostAhead(this.options.bufferSeconds) } : {}),
        ...(this.options.liveBehindSeconds ? { liveSyncDuration: this.options.liveBehindSeconds, backBufferLength: TIMESHIFT_BACK_BUFFER_S } : { backBufferLength: LIVE_BACK_BUFFER_S, ...(leastBuffer(this.options.bufferSeconds) ? { liveSyncDurationCount: 1 } : {}) }),
        // Known already: the first fragment is not spent on measuring it either (hls.js loads one of the lowest level,
        // throws it away and only then asks for the picture it will show).
        ...(bandwidth > 0 ? { abrEwmaDefaultEstimate: bandwidth, testBandwidth: false } : {}),
        // The first fragment is asked for while the playlist is still being read, not after.
        startFragPrefetch: true,
        ...(source.fromStart ? { startPosition: 0 } : {}),
        // A small picture (the preview, a multiview tile) takes the level that fits it; full screen lifts the cap.
        capLevelToPlayerSize: true,
        // Bytes of picture kept ahead: hls.js' 60 MB is more than a TV's browser comfortably holds.
        maxBufferSize: 30 * 1000 * 1000,
        enableWorker: true,
        lowLatencyMode: false,
        // What was made ready while the channel before played is taken from there.
        pLoader: warmLoader() as unknown as NonNullable<Hls["config"]["pLoader"]>,
        fLoader: warmLoader() as unknown as NonNullable<Hls["config"]["fLoader"]>,
        // Live: the media's duration is left infinite rather than set from the playlist. Setting it stalled live
        // channels on the 2018-2019 Samsung and LG engines (Chromium 53-63; hls.js discussion #5300).
        ...(this.options.liveBehindSeconds ? {} : { liveDurationInfinity: true }),
        // A fragment is parsed as it downloads, not after: on a slow provider with 10 s fragments the picture comes
        // after a part of the first one, not the whole (measured: 2-10 s became 1.3-3.2 s to the first frame).
        progressive: true,
        xhrSetup: (xhr) => {
          for (const [k, v] of Object.entries(source.headers ?? {})) xhr.setRequestHeader(k, v);
        },
        // With `progressive` hls.js loads through fetch where the TV has it, and that loader never calls xhrSetup: the
        // playlist's headers (User-Agent, Referer) were lost on every newer TV. They go on the fetch request too.
        fetchSetup: (context, init: RequestInit & { headers: Headers }) => {
          for (const [k, v] of Object.entries(source.headers ?? {})) init.headers.set(k, v);
          return new Request(context.url, pastDisk(context, !!this.options.liveBehindSeconds, (level) => hls.levels[level]?.details?.live) ? { ...init, cache: "no-store" } : init);
        },
      });
      this.hls = hls;
      playing = hls;
      let media = 0;
      let mediaAt = 0;
      let network = 0;
      hls.on(HlsLib.Events.ERROR, (_e, data) => {
        if (!data.fatal) return;
        if (data.details === "mediaSourceRequiresReset") return reject(new NeedsRebuild(this.id, "error", data.details));
        if (data.type === HlsLib.ErrorTypes.MEDIA_ERROR) {
          if (Date.now() - mediaAt > MEDIA_CALM_MS) media = 0;
          mediaAt = Date.now();
        }
        if (data.type === HlsLib.ErrorTypes.MEDIA_ERROR && media < MEDIA_RECOVERIES) {
          if (media++ === 1) hls.swapAudioCodec(); // the second try also switches the audio codec guess
          hls.recoverMediaError();
          return;
        }
        // The playlist itself is not to be had, and hls.js has retried it already: startLoad() asks for nothing before there
        // is one, so a dead channel (404) stood out the whole opening time here instead of going on to the next player.
        const noManifest = /^manifest(Load|Parsing)/.test(data.details);
        if (data.type === HlsLib.ErrorTypes.NETWORK_ERROR && !noManifest && network < NETWORK_RETRIES) {
          network++;
          hls.startLoad();
          return;
        }
        // The status of a load that failed goes with it: "http error 404" is what names the reason on the error screen.
        const code = (data as { response?: { code?: number } }).response?.code;
        reject(new PlayFailure(this.id, "error", code ? `${data.details} http error ${code}` : data.details));
      });
      // The picture is coming again: the next break of the line, hours later, has its own retry. One was given for the
      // whole evening, and the second break stood until the freeze was noticed and the channel opened anew.
      hls.on(HlsLib.Events.FRAG_BUFFERED, () => { network = 0; this.measured = true; });
      hls.on(HlsLib.Events.BUFFER_CODECS, (_e, d) => { this.heard = heardIn(d, this.heard); });
      // A provider that sends a "deny" clip instead of the channel: shown as "access refused (403)", not a grey picture.
      const denied = (u: string | undefined | null) => {
        if (!isDenyClip(u, source.url)) return;
        reject(new PlayFailure(this.id, "error", "provider deny clip http error 403"));
      };
      hls.on(HlsLib.Events.MANIFEST_LOADED, (_e, d) => denied((d as { networkDetails?: { responseURL?: string } }).networkDetails?.responseURL));
      hls.on(HlsLib.Events.LEVEL_LOADED, (_e, d) => denied((d as { url?: string }).url));
      hls.on(HlsLib.Events.FRAG_LOADING, (_e, d) => denied((d as { frag?: { url?: string } }).frag?.url));
      video.addEventListener("playing", () => { plays = true; resolve(); }, { once: true });
      // A 4K picture is 3-5 MB a second: the played part is let go sooner, so the page's memory stays small;
      // what is read ahead is not cut (less of it stutters).
      hls.on(HlsLib.Events.LEVEL_SWITCHED, (_e, d) => {
        const h = hls.levels[d.level]?.height ?? 0;
        const big = h >= 1800;
        hls.config.backBufferLength = big ? UHD_BACK_BUFFER_S : this.options.liveBehindSeconds ? TIMESHIFT_BACK_BUFFER_S : LIVE_BACK_BUFFER_S;
      });
      hls.on(HlsLib.Events.MANIFEST_PARSED, (_e, data) => {
        const ready = warmer.openOn;
        const at = ready ? hls.levels.findIndex((l) => l.url.indexOf(ready) >= 0) : -1;
        if (at >= 0) hls.startLevel = at;
        const cap = this.options.maxHeight;
        if (cap) hls.autoLevelCapping = capLevelFor(data.levels.map((l) => l.height), cap);
        playWithSound(video);
      });
      // Said while hls.js is still choosing: only this track's playlist and pieces are asked for, not the default's first.
      hls.on(HlsLib.Events.AUDIO_TRACKS_UPDATED, () => {
        const own = plays ? null : this.tracks();
        const sound = own && source.sound?.(own.audio(), true);
        if (own && sound) own.selectAudio(sound.id);
      });
      hls.loadSource(source.url);
      hls.attachMedia(video);
    });
  }

  /** The tallest picture from now on, while it plays (a multiview tile that got or lost the sound); undefined: no limit. */
  keepAhead(seconds: number): void {
    const c = this.hls?.config;
    if (!c || !seconds) return;
    c.maxBufferLength = seconds;
    c.maxMaxBufferLength = mostAhead(seconds);
  }

  limitHeight(lines: number | undefined): void {
    this.options.maxHeight = lines;
    const hls = this.hls;
    if (hls && hls.levels.length > 0) hls.autoLevelCapping = lines ? capLevelFor(hls.levels.map((l) => l.height), lines) : -1;
  }

  /** hls.js' alternate audio and subtitle renditions, and the in-stream captions it puts on the element. */
  tracks(): TrackSource | null {
    const video = this.video;
    return video ? hlsTracks(() => this.hls as unknown as HlsTrackApi | null, video) : null;
  }

  /** The playing level's codec, declared frame rate and bitrate, and the audio rendition's channels. */
  facts(): EngineFacts | null {
    const hls = this.hls;
    if (!hls) return null;
    const level = hls.levels[hls.currentLevel >= 0 ? hls.currentLevel : hls.loadLevel] as
      | { videoCodec?: string; codecSet?: string; frameRate?: number; bitrate?: number; details?: { targetduration?: number } } | undefined;
    const audio = hls.audioTracks[hls.audioTrack] as { channels?: string } | undefined;
    const channels = audio?.channels ? parseInt(audio.channels, 10) : NaN;
    return {
      codec: level?.videoCodec || this.heard.video || null,
      fps: level?.frameRate && level.frameRate > 0 ? level.frameRate : null,
      kbps: level?.bitrate ? level.bitrate / 1000 : null,
      channels: Number.isFinite(channels) ? channels : this.heard.channels ?? null,
      segmentSec: level?.details?.targetduration ?? null,
    };
  }

  private destroy(): void {
    const bw = this.measured ? this.hls?.bandwidthEstimate : 0;
    if (bw && Number.isFinite(bw) && bw > 0) keepBandwidth(bw);
    if (playing === this.hls) playing = null;
    this.hls?.destroy();
    this.hls = null;
  }

  stop(): void {
    this.stopped = true;
    this.video = null;
    this.destroy();
  }
}
