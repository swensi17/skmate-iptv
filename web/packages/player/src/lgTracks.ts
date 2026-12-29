/*
 * The subtitles inside a stream or a file on an LG TV (teletext, DVB, the ones in an mkv). The page's <video> tells of its
 * sound tracks there and not of these: the player had a Sound button and no Subtitles one (#5170). The TV's media service
 * does list them (`sourceInfo`), and picks and draws them itself. Asked as other open players for webOS do it (Lampa,
 * Stremio): the element's `mediaId` names the pipeline. A TV or a page without the service tells nothing, as before.
 */
import { elementTracks, namedBy, saidLanguage, type TrackOption, type TrackSource } from "./tracks";

/** Ids at and above this name a subtitle track of the TV's own, not a text track of the element. */
export const LG_SUBTITLE_BASE = 2000;

interface Bridge { onservicecallback: ((answer: string) => void) | null; call(uri: string, params: string): void; cancel?(): void }
type BridgeMaker = new () => Bridge;

const makerHere = (): BridgeMaker | null => {
  const g = globalThis as unknown as { PalmServiceBridge?: BridgeMaker; WebOSServiceBridge?: BridgeMaker };
  return g.PalmServiceBridge ?? g.WebOSServiceBridge ?? null;
};

/** How often, and how many times, the element is asked for its pipeline's name. */
const ASK_MS = 250;
const ASK_TIMES = 60;

/** The subtitle tracks of a `sourceInfo` answer; null when the answer is about something else. */
export function lgSubtitles(answer: string): Array<{ lang: string }> | null {
  try {
    const info = (JSON.parse(answer) as { sourceInfo?: { programInfo?: Array<{ subtitleTrackInfo?: Array<{ language?: string }> }> } }).sourceInfo;
    if (!info) return null;
    return (info.programInfo?.[0]?.subtitleTrackInfo ?? []).map((t) => ({ lang: /^(und|\(null\)|null)$/i.test(t.language ?? "") ? "" : t.language ?? "" }));
  } catch { return null; }
}

/** The languages and codecs of the sound tracks in the same answer (`audioTrackInfo`): the element of many LG models counts them and names none (#6017). */
export function lgAudio(answer: string): Array<{ lang: string; codec?: string }> {
  try {
    const info = (JSON.parse(answer) as { sourceInfo?: { programInfo?: Array<{ audioTrackInfo?: Array<{ language?: string; codec?: string }> }> } }).sourceInfo;
    return (info?.programInfo?.[0]?.audioTrackInfo ?? []).map((t) => ({ lang: saidLanguage(t.language), ...(t.codec ? { codec: t.codec } : {}) }));
  } catch { return []; }
}

/** The TV's subtitles for the stream [video] is opening. Made before the address is set, so an earlier pipeline is not taken for this one's. */
export class LgSubtitles {
  private list: Array<{ lang: string }> = [];
  /** The sound tracks as the TV names them. */
  sounds: Array<{ lang: string; codec?: string }> = [];
  private shown: number | null = null;
  private id = "";
  private timer: ReturnType<typeof setInterval> | null = null;
  private listener: Bridge | null = null;
  private told: Array<() => void> = [];

  constructor(private readonly video: HTMLVideoElement, private readonly maker: BridgeMaker | null = makerHere()) {
    if (!maker) return;
    const before = this.mediaId();
    let left = ASK_TIMES;
    this.timer = setInterval(() => {
      const now = this.mediaId();
      if (now && now !== before) { this.stopAsking(); this.id = now; this.listen(); } else if (--left <= 0) this.stopAsking();
    }, ASK_MS);
  }

  private mediaId(): string {
    const id = String((this.video as unknown as { mediaId?: string }).mediaId ?? "").trim();
    return id === "<invalid mediaId>" ? "" : id;
  }

  /** It plays: the pipeline is this stream's by now, even one that kept its name. */
  playing(): void {
    if (!this.timer) return;
    const now = this.mediaId();
    if (now) { this.stopAsking(); this.id = now; this.listen(); }
  }

  private stopAsking(): void { if (this.timer) clearInterval(this.timer); this.timer = null; }

  private ask(method: string, params: Record<string, unknown>, answer?: (text: string) => void): Bridge | null {
    if (!this.maker || !this.id) return null;
    try {
      const b = new this.maker();
      b.onservicecallback = answer ?? (() => undefined);
      b.call(`luna://com.webos.media/${method}`, JSON.stringify({ mediaId: this.id, ...params }));
      return b;
    } catch { return null; }
  }

  private listen(): void {
    this.listener = this.ask("subscribe", { subscribe: true }, (text) => {
      const list = lgSubtitles(text);
      if (!list || !this.id) return;
      this.list = list;
      this.sounds = lgAudio(text);
      this.told.forEach((f) => f());
    });
  }

  options(): TrackOption[] {
    return this.list.map((t, i) => ({ id: LG_SUBTITLE_BASE + i, label: "", lang: t.lang, selected: this.shown === i }));
  }

  /** null turns them off. */
  select(index: number | null): void {
    if (index === null && this.shown === null) return;
    this.shown = index;
    // Switched on first and picked once that is answered: the TV drops a track picked while they are off.
    let picked = false;
    this.ask("setSubtitleEnable", { enable: index !== null }, () => {
      if (index === null || picked || this.shown !== index) return;
      picked = true;
      this.ask("selectTrack", { type: "text", index });
    });
    this.told.forEach((f) => f());
  }

  watch(f: () => void): () => void {
    this.told.push(f);
    return () => { this.told = this.told.filter((x) => x !== f); };
  }

  stop(): void {
    this.stopAsking();
    try { this.listener?.cancel?.(); } catch { /* already gone with the stream */ }
    this.listener = null;
    this.id = "";
    this.list = [];
    this.sounds = [];
    this.told = [];
  }
}

/** The element's tracks, with the TV's own subtitles where the element names none. */
export function lgTracks(video: HTMLVideoElement, tv: LgSubtitles): TrackSource {
  const own = elementTracks(video);
  return {
    audio: () => namedBy(own.audio(), tv.sounds),
    subtitles: () => { const subs = own.subtitles(); return subs.length > 0 ? subs : tv.options(); },
    selectAudio: (id) => own.selectAudio(id),
    selectSubtitle(id) {
      if (id !== null && id >= LG_SUBTITLE_BASE) { tv.select(id - LG_SUBTITLE_BASE); return; }
      tv.select(null);
      own.selectSubtitle(id);
    },
    watch(fn) { const a = own.watch(fn), b = tv.watch(fn); return () => { a(); b(); }; },
  };
}
