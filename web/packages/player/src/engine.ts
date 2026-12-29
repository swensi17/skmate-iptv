import type { EngineFacts } from "./facts";
import type { TrackOption, TrackSource } from "./tracks";

/** What a player engine must offer; the ladder and the UI know nothing beyond this. */
export interface Source {
  url: string;
  headers?: Record<string, string>;
  /**
   * A recording: played from its first second. The archive of a programme still on air is a growing playlist, and a
   * player takes such a playlist for live and starts near its end: "1 min back" played 30-40 s back (Tizen 10).
   */
  fromStart?: boolean;
  /** A live channel (true), a film or a recording (false); absent: not said. Read by the Windows and Linux app alone. */
  live?: boolean;
  /**
   * The sound track to begin with, asked as soon as the engine knows the list: before the first of it is heard. null: as it
   * is. [anew]: the stream has just been opened, whatever was tried on it before.
   */
  sound?: (tracks: TrackOption[], anew?: boolean) => TrackOption | null;
}

export type FailReason = "error" | "timeout" | "unsupported";

export interface PlayerEngine {
  readonly id: string;
  /** The only kind of stream it plays (hls.js an HLS playlist, mpegts.js raw MPEG-TS); absent: whatever the device takes. */
  readonly plays?: "hls" | "ts";
  /** Cheap check, no network: can this engine even try this source on this device? */
  supports(source: Source): boolean;
  /** Resolves when the first frame is playing, rejects with a [PlayFailure] otherwise. */
  start(video: HTMLVideoElement, source: Source): Promise<void>;
  /**
   * Called when the engine gives up on a stream it already plays (the line cut, its retries spent): what is buffered
   * may still play out, nothing comes after it. Set by who plays; unheard, the freeze was only noticed by its length.
   */
  onBroken?: ((why: string) => void) | undefined;
  /** Answers once whether what plays has its picture: false = the sound alone, though the stream has one. Absent: not known. */
  watchPicture?(done: (seen: boolean) => void): void;
  /** The element it plays in was moved to another place on the page, playing on. */
  moved?(): void;
  /** Releases everything; safe to call twice. */
  stop(): void;
  /** The audio and subtitle tracks of what plays, once [start] resolved; absent where the engine has no say. */
  tracks?(): TrackSource | null;
  /** What the engine knows of the stream (codec, sound, declared frame rate), for the info's facts; absent: nothing. */
  facts?(): EngineFacts | null;
  /** The tallest picture from now on, without opening the stream again; absent where the engine has no say. */
  limitHeight?(lines: number | undefined): void;
  /** Seconds kept ahead of the picture from now on (0: its own amount); absent where the engine has no say. */
  keepAhead?(seconds: number): void;
}

export class PlayFailure extends Error {
  constructor(readonly engineId: string, readonly reason: FailReason, detail?: string) {
    super(`${engineId}: ${reason}${detail ? ` (${detail})` : ""}`);
    this.name = "PlayFailure";
  }
}
