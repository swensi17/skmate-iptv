import { PlayFailure, type PlayerEngine, type Source } from "../engine";
import { playWithSound } from "../autoplay";
import { LgSubtitles, lgTracks } from "../lgTracks";
import type { TrackSource } from "../tracks";

/** The TV's own decoder through `<video src>`: the lightest path, and the one that knows the TV's codecs. */
export class NativeEngine implements PlayerEngine {
  readonly id = "native";
  private video: HTMLVideoElement | null = null;
  /** What an LG TV tells of the subtitles inside the stream. */
  private inside: LgSubtitles | null = null;
  /** Takes the listeners of the start in progress off the element. */
  private off: (() => void) | null = null;

  supports(source: Source): boolean {
    // Request headers cannot be set on <video src>; such a source needs an engine that can.
    return !source.headers || Object.keys(source.headers).length === 0;
  }

  start(video: HTMLVideoElement, source: Source): Promise<void> {
    this.off?.();
    this.video = video;
    this.inside?.stop();
    this.inside = new LgSubtitles(video);
    return new Promise<void>((resolve, reject) => {
      let toStart: (() => void) | null = null;
      const off = () => {
        video.removeEventListener("playing", onPlaying);
        video.removeEventListener("error", onError);
        unwatch();
        // Left before its metadata came: the next channel, on the same element, must not be sent to the start of its window.
        if (toStart) video.removeEventListener("loadedmetadata", toStart);
        if (this.off === off) this.off = null;
      };
      // The TV lists the sounds before the picture stands: the right one is on from the first word.
      const own = source.sound ? this.tracks() : null;
      const listed = () => { const sound = source.sound?.(own?.audio() ?? []); if (own && sound) own.selectAudio(sound.id); };
      const stopListening = own?.watch(listed);
      if (own) video.addEventListener("loadedmetadata", listed);
      const unwatch = () => { stopListening?.(); video.removeEventListener("loadedmetadata", listed); };
      const onPlaying = () => { off(); this.inside?.playing(); resolve(); };
      // An old TV engine reports the emptied element of the channel left a moment ago as an error after the new address
      // is set; by then the element has no error of its own, and that one is not this stream's failure.
      const onError = () => { if (!video.error) return; off(); reject(new PlayFailure(this.id, "error", String(video.error.code))); };
      this.off = off;
      video.addEventListener("playing", onPlaying);
      video.addEventListener("error", onError);
      if (source.fromStart) {
        // A recording from its first second (Source.fromStart): a growing playlist opens near its end otherwise.
        toStart = () => {
          if (toStart) video.removeEventListener("loadedmetadata", toStart);
          try { const r = video.seekable; if (r.length > 0 && video.currentTime - r.start(0) > 5) video.currentTime = r.start(0); } catch { /* stays */ }
        };
        video.addEventListener("loadedmetadata", toStart);
      }
      video.src = source.url;
      playWithSound(video); // refused for want of a gesture: muted until the next key (autoplay.ts)
    });
  }

  /** The element's own lists: `textTracks`, and `audioTracks` where the browser or the TV has it; on LG the subtitles inside the stream too. */
  tracks(): TrackSource | null {
    return this.video && this.inside ? lgTracks(this.video, this.inside) : null;
  }

  stop(): void {
    this.off?.();
    this.inside?.stop();
    this.inside = null;
    const v = this.video;
    this.video = null;
    if (!v) return;
    v.removeAttribute("src");
    v.load();
  }
}
