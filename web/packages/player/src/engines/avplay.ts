import { PlayFailure, type PlayerEngine, type Source } from "../engine";
import type { EngineFacts } from "../facts";
import { afterPaint, onPictureMoved } from "../place";
import { saidLanguage, type TrackOption, type TrackSource } from "../tracks";

/*
 * Samsung's own player (webapis.avplay, Tizen): the one way to choose the sound of a raw MPEG-TS stream with several
 * tracks, which the page's <video> neither lists nor switches (#822). It draws on the TV's video plane under the page,
 * in the box of an <object type="application/avplayer"> laid over the <video> (kept empty meanwhile). Used when asked
 * for (the "Sound" tile, the settings, a stream with a User-Agent), and on Auto when no other player opened the stream.
 */

interface AvTrack { index: number; type: string; extra_info: string }
interface AvPlay {
  open(url: string): void;
  close(): void;
  stop(): void;
  play(): void;
  pause?(): void;
  getCurrentTime?(): number;
  getDuration?(): number;
  prepareAsync(ok: () => void, fail: (e: unknown) => void): void;
  seekTo?(ms: number, ok?: () => void, fail?: (e: unknown) => void): void;
  setListener(l: Record<string, (...a: unknown[]) => void>): void;
  setDisplayRect(x: number, y: number, w: number, h: number): void;
  setDisplayMethod?(m: string): void;
  getTotalTrackInfo(): AvTrack[];
  getCurrentStreamInfo?(): AvTrack[];
  setSelectTrack(type: string, index: number): void;
  getState?(): string;
  /** The Windows and Linux app alone (ui/bridge/player.js of the branch `desktop`): its player can be muted, takes any header and a place in fractions of a dot. */
  setMuted?(on: boolean): void;
  setSource?(source: Source): void;
  setSpeed?(rate: number): void;
  getSpeed?(): number;
  setStreamingProperty?(name: string, value: string): void;
  setBufferingParam?(option: string, unit: string, amount: number): void;
}

function avplay(): AvPlay | null {
  const w = (typeof window !== "undefined" ? window : {}) as { webapis?: { avplay?: AvPlay } };
  return w.webapis?.avplay ?? null;
}

/** The User-Agent a stream asks for (`#EXTVLCOPT:http-user-agent`, or the one chosen in the settings), or null. */
export function agentOf(headers: Record<string, string> | undefined): string | null {
  for (const [k, v] of Object.entries(headers ?? {})) if (k.toLowerCase() === "user-agent" && v.trim()) return v.trim();
  return null;
}

function isTizen(): boolean {
  return typeof window !== "undefined" && ("skmateMpv" in window || !!(window as unknown as { tizen?: unknown }).tizen || /Tizen/i.test(navigator.userAgent));
}

/** What the player of the Windows and Linux app tells of the stream; null on a TV. */
interface DesktopPlayer { facts(): { video: string; width: number; height: number; fps: number } | null }
const desktop = (): DesktopPlayer | null => (typeof window !== "undefined" ? (window as unknown as { skmateMpv?: DesktopPlayer }).skmateMpv ?? null : null);

/** Samsung's webapis.js, where the page did not load it (a shell from before 2.7.1 has no tag for it). */
let loading: Promise<void> | null = null;
export function loadWebapis(): Promise<void> {
  if (avplay() || !isTizen()) return Promise.resolve();
  if (!loading) {
    loading = new Promise<void>((resolve) => {
      const s = document.createElement("script");
      s.src = "$WEBAPIS/webapis/webapis.js";
      s.onload = () => resolve();
      s.onerror = () => resolve();
      document.head.appendChild(s);
      setTimeout(resolve, 3000);
    });
  }
  return loading;
}

/** A track's language and name from its extra_info (JSON on most models, a loose text on some). */
export function avTrackOption(t: AvTrack, n: number, selected: boolean): TrackOption {
  let lang = "";
  let label = "";
  try {
    const x = JSON.parse(t.extra_info) as { language?: string; track_lang?: string; name?: string };
    lang = x.language || x.track_lang || "";
    label = x.name || "";
  } catch {
    const m = /language"?\s*[:=]\s*"?([A-Za-z-]{2,8})/.exec(t.extra_info || "");
    lang = m ? (m[1] as string) : "";
  }
  lang = saidLanguage(lang);
  // With no name and no language its number stands for a name: the choice is remembered by it.
  const codec = /"?fourCC"?\s*[:=]\s*"?([\w-]+)/i.exec(t.extra_info || "")?.[1];
  return { id: t.index, label: label || (lang ? "" : `${n + 1}`), lang, selected, ...(codec ? { codec } : {}) };
}

/** The object and the page's (empty, hidden) video carry this while the picture stands: the page is see-through over it (platform/videoPlane.ts). */
export const PLANE_ATTR = "data-plane";

/** How often the picture is looked for after the start, and how many looks with none move on: place it again, give up. */
const LOOK_MS = 2_000;
const LOOKS = 3;
/** Nothing to tell by after so many looks (an old model names no streams): taken as fine. */
const LOOKS_MAX = 10;

/**
 * Whether the TV's player shows a picture: "none" only when the stream has a video track and the player, asked what it
 * plays, names the sound alone or a picture with no size. "unknown": it says nothing to judge by.
 */
export function avPicture(total: readonly AvTrack[] | null | undefined, current: readonly AvTrack[] | null | undefined): "yes" | "none" | "unknown" {
  if (!total?.length || !current?.length) return "unknown";
  if (!total.some((t) => t.type === "VIDEO")) return "yes"; // radio: nothing is missing
  const v = current.find((t) => t.type === "VIDEO" && t.index >= 0);
  if (!v) return current.some((t) => t.type === "AUDIO") ? "none" : "unknown";
  const size = /"?width"?\s*[:=]\s*"?(\d+)/i.exec(v.extra_info || "");
  return size && Number(size[1]) === 0 ? "none" : "yes";
}

/** The size of the picture that plays, null when the TV does not tell it. */
function streamSize(av: AvPlay): { w: number; h: number } | null {
  try {
    const info = av.getCurrentStreamInfo?.().find((t) => t.type === "VIDEO")?.extra_info || "";
    const read = (name: string) => Number(new RegExp(`"?${name}"?\\s*[:=]\\s*"?(\\d+)`, "i").exec(info)?.[1] ?? 0);
    const w = read("width"), h = read("height");
    return w > 0 && h > 0 ? { w, h } : null;
  } catch { return null; }
}

/** No subtitles, said to the Windows and Linux app's player. */
const NO_TRACK = -1;
/** What the TV tells of the stream it plays: the page's element is empty meanwhile, and the info named the player alone (#5843). */
export function avFacts(current: readonly AvTrack[] | null | undefined): EngineFacts | null {
  const of = (type: string, name: string): string =>
    new RegExp(`"?\\b${name}"?\\s*[:=]\\s*"?([\\w.-]+)`, "i").exec(current?.find((t) => t.type === type)?.extra_info || "")?.[1] ?? "";
  const n = (s: string) => (Number(s) > 0 ? Number(s) : null);
  const codec = of("VIDEO", "fourCC"), height = n(of("VIDEO", "height")), channels = n(of("AUDIO", "channels")), bits = n(of("VIDEO", "bit_rate"));
  return codec || height || channels ? { codec: codec || null, height, channels, kbps: bits ? Math.round(bits / 1000) : null } : null;
}

type Box = [number, number, number, number];
/**
 * The largest box of the picture's own shape inside [b]. Null for a size not known and for SD, whose pixels are not
 * square (720x576 is 4:3 or 16:9): there only the TV's own letterbox knows the shape.
 */
export function fitted(b: Box, size: { w: number; h: number } | null): Box | null {
  if (!size || size.w < 1280) return null;
  const s = Math.min(b[2] / size.w, b[3] / size.h);
  const w = Math.round(size.w * s), h = Math.round(size.h * s);
  return [b[0] + Math.round((b[2] - w) / 2), b[1] + Math.round((b[3] - h) / 2), w, h];
}

/** The engine the TV's one player works for: another one, stopped later, must not close it. */
let owner: AvPlayEngine | null = null;

export class AvPlayEngine implements PlayerEngine {
  readonly id = "avplay";
  private video: HTMLVideoElement | null = null;
  private object: HTMLElement | null = null;
  private timer: ReturnType<typeof setInterval> | undefined;
  private rect = "";
  /** The display method set last: stretched into the box (a "fill" zoom) or letterboxed. */
  private filled = false;
  private listeners: Array<() => void> = [];
  private chosen: number | null = null;
  private mirrored: HTMLVideoElement | null = null;
  /** [stop] was called: a start still on its way must not touch the TV's one player, which the next channel uses. */
  private stopped = false;
  onBroken: ((why: string) => void) | undefined;

  /** [startSeconds]: how much of the stream is loaded before the first picture; without it the TV's own amount (up to 10 s). */
  constructor(private readonly startSeconds?: number) {}
  /** The place last read while it played, and whether the stream is over: some models then answer 0. */
  private at = 0;
  private over = false;

  supports(source: Source): boolean {
    // The page's players cannot send a User-Agent (a browser drops it); Samsung's own can (USER_AGENT), so a stream that
    // asks for one is opened here. Other headers (Referer) it cannot send: such a stream is left to the others.
    const keys = Object.keys(source.headers ?? {}).map((k) => k.toLowerCase());
    return isTizen() && (desktop() !== null || keys.every((k) => k === "user-agent"));
  }

  async start(video: HTMLVideoElement, source: Source): Promise<void> {
    this.stopped = false;
    this.at = 0;
    this.over = false;
    this.buffering = false;
    await loadWebapis();
    // The channel was left while the TV's player was still loading: nothing of this start may open over the next one.
    if (this.stopped) throw new PlayFailure(this.id, "error", "replaced by a newer request");
    const av = avplay();
    if (!av) throw new PlayFailure(this.id, "unsupported", "no webapis.avplay");
    this.video = video;
    av.setMuted?.(video.muted);
    const host = video.parentElement;
    if (!host) throw new PlayFailure(this.id, "unsupported", "no box");
    if (owner && owner !== this) owner.stop();
    owner = this;
    this.object = null;
    this.shows = false;
    this.lay(video, host, !this.whole(video));
    video.style.visibility = "hidden";
    try { av.stop(); } catch { /* nothing played */ }
    try { av.close(); } catch { /* nothing was open */ }
    return new Promise<void>((resolve, reject) => {
      let plays = false;
      try {
        av.open(source.url);
        const agent = agentOf(source.headers);
        if (av.setSource) av.setSource(source);
        else if (agent) { try { av.setStreamingProperty?.("USER_AGENT", agent); } catch { /* an older model: its own agent */ } }
        // Only before prepare, and only the start: after a stall the TV loads as much as it always did.
        if (this.startSeconds) { try { av.setBufferingParam?.("PLAYER_BUFFER_FOR_PLAY", "PLAYER_BUFFER_SIZE_IN_SECOND", this.startSeconds); } catch { /* refused: its own amount */ } }
        av.setListener({
          onerror: (e: unknown) => { if (plays) this.fail(String(e)); else reject(new PlayFailure(this.id, "error", String(e))); },
          // Short of data while it plays (it says so while opening too, when the spinner is there anyway).
          onbufferingstart: () => { if (plays) { this.buffering = true; this.tell("waiting"); } },
          onbufferingprogress: (percent: unknown) => { if (!plays && !this.stopped) { try { this.video?.dispatchEvent(new CustomEvent("skmate-come", { detail: percent })); } catch { /* the oldest TVs: the name stands as it is */ } } },
          onbufferingcomplete: () => { if (this.buffering) { this.buffering = false; this.tell("playing"); } },
          ...(av.setSource ? { ontracks: () => this.listeners.forEach((f) => f()) } : {}),
          onstreamcompleted: () => { if (this.stopped) return; this.over = true; this.tell("ended"); },
          // About twice a second; the page's own element says it four times, once is enough for a clock.
          oncurrentplaytime: () => { const at = Date.now(); if (at - this.toldAt >= 1000) { this.toldAt = at; this.tell("timeupdate"); } },
        });
        // Before the first place(), which stretches the picture where the viewer's zoom asks for it.
        try { av.setDisplayMethod?.("PLAYER_DISPLAY_MODE_LETTER_BOX"); } catch { /* older models */ }
        this.place();
        av.prepareAsync(() => {
          if (this.stopped) { reject(new PlayFailure(this.id, "error", "replaced by a newer request")); return; }
          try {
            // A recording from its first second (see Source.fromStart); a TV that refuses plays where it opened.
            if (source.fromStart && !av.setSource) { try { av.seekTo?.(0, () => undefined, () => undefined); } catch { /* refused */ } }
            av.play();
            plays = true;
            // The TV takes a sound track only once it plays (AVPlay API): asked at once, before the first of it is heard.
            const own = this.tracks();
            const sound = own && source.sound?.(own.audio(), true);
            if (own && sound) own.selectAudio(sound.id);
            // The picture lies on the plane under the page: from now on the page is see-through over it.
            this.shows = true;
            this.object?.setAttribute(PLANE_ATTR, "on");
            video.setAttribute?.(PLANE_ATTR, "on");
            // Asked once more now that it plays: the box given before the stream was ready does not hold on every model.
            this.rect = "";
            this.place();
            this.mirror(video, av);
            this.unfollow = onPictureMoved(() => this.follow());
            this.timer = setInterval(() => { this.place(); if (!this.over) { const t = video.currentTime; if (t > 0) this.at = t; } }, 400); // the box moves (the panel's corner, full screen)
            if (av.setSource) this.watchBox(video);
            resolve();
            // What the page's element would say by itself: a film goes on from its saved place at the first, the spinner
            // goes at the second, its clock follows the time, the next episode or piece of an archive starts at the end.
            this.tell("loadedmetadata");
            this.tell("playing");
          } catch (e) { reject(new PlayFailure(this.id, "error", String(e))); }
        }, (e) => reject(new PlayFailure(this.id, "error", String(e))));
      } catch (e) {
        reject(new PlayFailure(this.id, "error", String(e)));
      }
    });
  }

  /**
   * The (hidden) video element speaks for Samsung's player: its time, length, pause and play are the TV player's. The
   * app reads the place in a recording and pauses through the element alone, so on this engine pause did nothing and
   * the place stood at 0, and a rewind in the archive counted from where it opened (Tizen 10, Margarita #2711).
   * [stop] takes the stand-ins off again.
   */
  private mirror(video: HTMLVideoElement, av: AvPlay): void {
    const state = (): string => { try { return av.getState?.() ?? ""; } catch { return ""; } };
    // Paused for long, or behind another app: the TV may have closed its player. It is a pause still, at its place, or the
    // viewer's play would be taken for one more pause.
    const gone = (): boolean => /^(NONE|IDLE)$/.test(state());
    let held = false;
    const own = (name: string, d: PropertyDescriptor) => { try { Object.defineProperty(video, name, { configurable: true, ...d }); } catch { /* a locked element */ } };
    own("currentTime", {
      get: () => { if (this.over || held && gone()) return this.at; try { return (av.getCurrentTime?.() ?? 0) / 1000; } catch { return 0; } },
      set: (t: number) => { this.over = false; try { av.seekTo?.(Math.max(0, t * 1000), () => undefined, () => undefined); } catch { /* refused */ } },
    });
    own("duration", { get: () => { try { const ms = av.getDuration?.() ?? 0; return ms > 0 ? ms / 1000 : Infinity; } catch { return Infinity; } } });
    if (desktop()) {
      own("videoWidth", { get: () => desktop()?.facts()?.width ?? 0 });
      own("videoHeight", { get: () => desktop()?.facts()?.height ?? 0 });
      own("readyState", { get: () => 4 });
    }
    if (av.setSpeed) own("playbackRate", { get: () => av.getSpeed?.() ?? 1, set: (v: number) => av.setSpeed?.(v) });
    if (av.setMuted) { const say = () => { if (!this.stopped) av.setMuted?.(video.muted); }; video.addEventListener("volumechange", say); this.hush = () => video.removeEventListener("volumechange", say); }
    own("paused", { get: () => state() === "PAUSED" || held && gone() });
    own("pause", { value: () => { this.at = video.currentTime || this.at; held = true; try { av.pause?.(); } catch { /* not playing */ } video.dispatchEvent(new Event("pause")); } });
    own("play", { value: () => {
      const closed = gone(); // then play() goes nowhere
      held = false;
      try { av.play(); } catch { /* not ready */ }
      video.dispatchEvent(new Event("play"));
      if (closed) this.fail("closed while paused");
      return Promise.resolve();
    } });
    this.mirrored = video;
  }

  private hush: (() => void) | undefined;
  private unmirror(): void {
    this.hush?.();
    this.hush = undefined;
    const v = this.mirrored;
    if (!v) return;
    for (const k of ["currentTime", "duration", "paused", "pause", "play", "videoWidth", "videoHeight", "readyState", "playbackRate"]) { try { delete (v as unknown as Record<string, unknown>)[k]; } catch { /* kept */ } }
    this.mirrored = null;
  }

  /** On a computer the window is dragged to any size: the picture goes with its box at once, not at the next look. */
  private unwatch: (() => void) | undefined;
  private watchBox(video: HTMLVideoElement): void {
    const go = () => this.place();
    const box = new ResizeObserver(go);
    box.observe(video);
    window.addEventListener("resize", go);
    this.unwatch = () => { box.disconnect(); window.removeEventListener("resize", go); };
  }

  private toldAt = 0;
  private buffering = false;
  private tell(name: string): void { if (!this.stopped) this.video?.dispatchEvent(new Event(name)); }

  private fail(detail: string): void {
    if (this.stopped) return;
    this.onBroken?.(`${this.id}: ${detail}`);
    this.tell("waiting"); // nothing is played out of a buffer here: the picture stands already
  }

  /** The picture is on its plane. */
  private shows = false;
  /**
   * Lays the object down, in place of the one before. A window (the preview, the guide, the channel list over the
   * picture): the stage it lies in is scaled and the window clips its corners, and an object in there is painted off its
   * place, by the scale once more. It goes straight on the page, in the page's own pixels; over the whole screen it lies
   * beside the video. The new one stands before the old one goes: the TV's player must not be left without any.
   */
  private lay(video: HTMLVideoElement, host: HTMLElement, window: boolean): void {
    const before = this.object;
    const obj = document.createElement("object");
    obj.setAttribute("type", "application/avplayer");
    obj.style.cssText = "position:absolute;left:0;top:0;width:100%;height:100%;pointer-events:none;";
    if (this.shows) obj.setAttribute(PLANE_ATTR, "on");
    const page = window && typeof document.body !== "undefined" && document.body ? document.body : null;
    this.onPage = page !== null;
    if (page) { obj.style.position = "fixed"; obj.style.zIndex = "-1"; page.appendChild(obj); } else host.insertBefore(obj, video);
    this.object = obj;
    before?.parentElement?.removeChild(before);
  }

  /** The video went to another screen, its picture with it: the place it lay in is about to go from the page. */
  moved(): void {
    const v = this.video, host = v?.parentElement;
    if (!v || !host || !this.object) return;
    if (!this.onPage) this.lay(v, host, true);
    this.rect = "";
    this.follow();
  }

  private unfollow: (() => void) | undefined;
  /** The page's box the picture stood in last. */
  private stood: DOMRect | null = null;
  /**
   * The picture's place changed this moment. A larger one is taken at once, under the page as it still is. A smaller one
   * only when the page has been drawn: the TV moves the plane before the page draws what comes round it, and the picture
   * stood small on black until the channel list was there (#5696).
   */
  private follow(): void {
    const r = this.video?.getBoundingClientRect(), was = this.stood;
    if (!r || r.width < 1) return;
    if (was && r.width * r.height < was.width * was.height) afterPaint(() => { if (!this.stopped) this.place(); });
    else this.place();
  }

  /** The plane in the object's box, in the 1920x1080 frame the TV's player counts in. */
  private place(): void {
    const av = avplay();
    if (!av || !this.object) return;
    // The picture goes where the (hidden) video element is: its box carries the viewer's zoom (2.39:1, 4:3 …) and a
    // transform, and "fill" there stretches the picture into that box rather than letterboxing it (#1670).
    const v = this.video;
    const r = (v ?? this.object).getBoundingClientRect();
    if (r.width < 1 || r.height < 1) return; // no box yet: at the next look
    // From the whole screen into a window or back: the object changes its place with it (#5312).
    if (v?.parentElement && document.body && this.whole(v) === this.onPage) { this.lay(v, v.parentElement, !this.onPage); this.rect = ""; }
    const obj = this.object;
    const fill = v ? getComputedStyle(v).objectFit === "fill" : false;
    const k = 1920 / Math.max(1, window.innerWidth || 1920);
    let box = [r.left, r.top, r.width, r.height].map((n) => (av.setSource ? n * k : Math.round(n * k))) as [number, number, number, number];
    const key = `${box.join(",")},${fill}`;
    if (key === this.rect || box[2] < 1 || box[3] < 1) return; // no box yet: at the next look
    // Once stretched (2.39:1, 4:3 …) the method stays while the stream plays: the channel list takes the picture into a
    // fitted window, and the method switched back and forth there left 4K black (#5273). The window is fitted by hand.
    const size = this.filled && !fill ? streamSize(av) : null;
    // A TV that tells no size: a small window is 16:9 like nearly every channel, over the screen the TV letterboxes.
    const held = !this.filled || fill || av.setSource ? null : size ? fitted(box, size) : box[2] < 1900 ? box : null;
    if (held) box = held;
    else if (fill !== this.filled) {
      try { av.setDisplayMethod?.(fill ? "PLAYER_DISPLAY_MODE_FULL_SCREEN" : "PLAYER_DISPLAY_MODE_LETTER_BOX"); this.filled = fill; } catch { /* older models */ }
    }
    // The object goes with the picture (Samsung asks for it): the page is opened over the object's box.
    const host = obj.parentElement;
    if (this.onPage) {
      const st = obj.style;
      st.left = `${r.left}px`; st.top = `${r.top}px`; st.width = `${r.width}px`; st.height = `${r.height}px`;
    } else if (v && host) {
      const h = host.getBoundingClientRect();
      const s = host.offsetWidth > 0 && h.width > 0 ? h.width / host.offsetWidth : 1;
      const st = obj.style;
      st.left = `${(r.left - h.left) / s}px`; st.top = `${(r.top - h.top) / s}px`; st.width = `${r.width / s}px`; st.height = `${r.height / s}px`;
    }
    // Kept only once the TV took it: refused (not ready), the same box is asked for again.
    this.stood = r;
    if (this.show(av, box)) {
      this.rect = key;
      if (av.setSource) document.dispatchEvent(new Event("resize")); // the page opens over the new place now (videoPlane.ts)
      return;
    }
    // A picture grown past the screen (a crop) is refused for its negative corner: then the part on the screen.
    const x = Math.max(0, box[0]), y = Math.max(0, box[1]);
    if (this.show(av, [x, y, Math.min(1920, box[0] + box[2]) - x, Math.min(1080, box[1] + box[3]) - y])) this.rect = key;
  }

  /** The object lies on the page itself, not beside the video. */
  private onPage = false;
  private whole(v: HTMLVideoElement): boolean {
    const r = v.getBoundingClientRect();
    return r.width < 1 || r.left <= 1 && r.top <= 1 && r.width >= (window.innerWidth || 1920) - 2;
  }

  private show(av: AvPlay, b: readonly [number, number, number, number]): boolean {
    if (b[2] < 1 || b[3] < 1) return false;
    try { av.setDisplayRect(b[0], b[1], b[2], b[3]); return true; } catch { return false; }
  }

  private looking: ReturnType<typeof setInterval> | undefined;

  /**
   * [done] once: true when the picture stands (or nothing can be told), false when only the sound plays though the
   * stream has a picture, also after it was placed anew. Counted only while the stream moves, so a slow start is not
   * taken for it; the first good answer ends the looking.
   */
  watchPicture(done: (seen: boolean) => void): void {
    clearInterval(this.looking);
    let none = 0, looks = 0, stands = 0, last = -1, again = false;
    const end = (seen: boolean) => { clearInterval(this.looking); this.looking = undefined; done(seen); };
    this.looking = setInterval(() => {
      const av = avplay();
      if (!av || this.stopped) { clearInterval(this.looking); return; }
      let at = 0;
      let sees: ReturnType<typeof avPicture> = "unknown";
      try { at = av.getCurrentTime?.() ?? 0; sees = avPicture(av.getTotalTrackInfo(), av.getCurrentStreamInfo?.()); } catch { /* asked too early, or not known here */ }
      if (sees === "yes") { end(true); return; }
      const moves = at > last && last >= 0;
      last = at;
      if (sees === "unknown") { none = 0; if (++looks >= LOOKS_MAX) end(true); return; }
      if (!moves || this.buffering) { if (++stands > LOOKS_MAX * 3) clearInterval(this.looking); return; } // no clock to go by: no answer
      if (++none < LOOKS) return;
      if (again) { end(false); return; }
      again = true;
      none = 0;
      this.rect = "";
      this.place();
    }, LOOK_MS);
  }

  facts(): EngineFacts | null {
    const pc = desktop();
    if (pc) { const f = pc.facts(); return f ? { codec: f.video, fps: f.fps } : null; }
    try { return avFacts(avplay()?.getCurrentStreamInfo?.()); } catch { return null; }
  }

  tracks(): TrackSource | null {
    const playing = (type: string): number | null => (avplay()?.getCurrentStreamInfo?.() || []).find((t) => t.type === type)?.index ?? null;
    const read = (): TrackOption[] => {
      const av = avplay();
      if (!av) return [];
      let all: AvTrack[] = [];
      try { all = av.getTotalTrackInfo() || []; } catch { return []; }
      let current = this.chosen;
      if (current === null) {
        try { current = (av.getCurrentStreamInfo?.() || []).find((t) => t.type === "AUDIO")?.index ?? null; } catch { current = null; }
      }
      const audio = all.filter((t) => t.type === "AUDIO");
      if (av.setSource) { const on = playing("AUDIO"); return audio.map((t, n) => avTrackOption(t, n, t.index === on)); }
      return audio.map((t, n) => avTrackOption(t, n, current !== null ? t.index === current : n === 0));
    };
    return {
      audio: read,
      subtitles: () => {
        const av = avplay();
        if (!av?.setSource) return [];
        const on = playing("TEXT");
        return av.getTotalTrackInfo().filter((t) => t.type === "TEXT").map((t, n) => avTrackOption(t, n, t.index === on));
      },
      selectAudio: (id) => {
        try { avplay()?.setSelectTrack("AUDIO", id); this.chosen = id; } catch { /* the TV refused */ }
        this.listeners.forEach((f) => f());
      },
      selectSubtitle: (id) => { const av = avplay(); if (av?.setSource) av.setSelectTrack("TEXT", id ?? NO_TRACK); },
      watch: (fn) => {
        this.listeners.push(fn);
        const t = setTimeout(fn, 1500); // some models list the tracks a moment after playing starts
        return () => { clearTimeout(t); this.listeners = this.listeners.filter((f) => f !== fn); };
      },
    };
  }

  stop(): void {
    this.stopped = true;
    clearInterval(this.timer);
    this.timer = undefined;
    this.unfollow?.();
    this.unfollow = undefined;
    this.stood = null;
    clearInterval(this.looking);
    this.looking = undefined;
    this.unwatch?.();
    this.unwatch = undefined;
    this.rect = "";
    this.filled = false;
    this.chosen = null;
    this.listeners = [];
    this.unmirror();
    if (owner === this) {
      owner = null;
      const av = avplay();
      try { av?.stop(); } catch { /* not playing */ }
      try { av?.close(); } catch { /* already closed */ }
    }
    this.object?.parentElement?.removeChild(this.object);
    this.object = null;
    const v = this.video;
    this.video = null;
    if (!v) return;
    v.style.visibility = "";
    v.removeAttribute?.(PLANE_ATTR);
    v.dispatchEvent?.(new Event("emptied")); // the page closes over the plane at once
  }
}
