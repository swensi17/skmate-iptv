/*
 * Audio and subtitle tracks, as the Android app offers them (player/TrackMemory.kt, SubtitleLanguage.kt,
 * PlayerHudDialogs.kt TrackDialog): what an engine exposes, how a remembered language is matched to a track,
 * and the two sources a browser has — hls.js' own lists (alternate renditions) and the <video> element's
 * `audioTracks` / `textTracks` (only where the browser has them: feature-checked, never assumed).
 */

import { languageIdentity, saidLanguage, trackLanguage } from "./language";
export * from "./language";

/** One audio or subtitle track (Android TrackOption): an engine-scoped id, the stream's own label and language. */
export interface TrackOption {
  id: number;
  /** The stream's label ("English", "Main"); "" when it gives none. */
  label: string;
  /** The language tag as the stream writes it ("en", "eng", "ger", "en-US"); "" when none. */
  lang: string;
  selected: boolean;
  /** A sound track made for a part of the viewers (a described picture, a commentary): never chosen by itself. */
  aside?: boolean;
  /** The codec, where the player tells it: two tracks of one name are told apart by it. */
  codec?: string;
}

/** What an engine can tell about its tracks and switch. */
export interface TrackSource {
  audio(): TrackOption[];
  subtitles(): TrackOption[];
  selectAudio(id: number): void;
  /** null turns subtitles off. */
  selectSubtitle(id: number | null): void;
  /** Calls [onChange] whenever a list or a choice changes; returns the way to stop. */
  watch(onChange: () => void): () => void;
}

/** The stored subtitle choice meaning "the user turned subtitles off here" (PlaybackPrefsStore.SUBTITLES_OFF). */
export const SUBTITLES_OFF = "off";

/** What is known of the tracks from elsewhere (the playlist, the TV's media service), for those the TV lists bare: only when there are as many, in the same order. */
export function namedBy(tracks: readonly TrackOption[], names: ReadonlyArray<{ label?: string; lang: string; codec?: string; aside?: boolean }>): TrackOption[] {
  if (names.length !== tracks.length) return tracks.slice();
  const bare = !tracks.some((x) => x.label.trim() || x.lang.trim());
  return tracks.map((x, i) => {
    const n = names[i] as (typeof names)[number];
    const more = { ...(n.codec && !x.codec ? { codec: n.codec } : {}), ...(n.aside ? { aside: true } : {}) };
    return bare ? { ...x, label: n.label ?? "", lang: saidLanguage(n.lang), ...more } : { ...x, ...more };
  });
}

/** Android subtitleLanguageMatches: ISO 639-1/2 and regional tags match one another (eng, en, en-US). */
export function languageMatches(preferred: string, actual: string | null | undefined): boolean {
  if (!preferred.trim() || !actual || !actual.trim()) return false;
  return languageIdentity(preferred) === languageIdentity(actual);
}

/** What was picked by hand for a channel or a film (ItemPrefs): the language, the name, and the place among so many tracks. */
export interface KeptSound { audio?: string | undefined; audioName?: string | undefined; audioAt?: number | undefined; audioOf?: number | undefined }

/** Settings › Preferred audio language: the app's own, whatever the stream begins with, or a language's code (ISO 639-2). */
export const SOUND_OF_APP = "app";
export const SOUND_OF_STREAM = "stream";
/** The language asked for by [setting] while the app speaks [app]; "" to leave the stream as it is. */
export const soundLanguage = (setting: string, app: string): string => (setting === SOUND_OF_STREAM ? "" : setting === SOUND_OF_APP ? app : setting);

const ASIDE_RX = /тифло|комментар|для слепых|незряч|слабовидящ|comment|descri(?:bed|ption|ptive)|visual(?:ly)? impair|narrat|(?:^|[^a-z])ad(?:$|[^a-z])/i;
/** A track with a commentary or a description of the picture, by its own mark or its name. */
export const isAside = (x: TrackOption): boolean => x.aside === true || ASIDE_RX.test(x.label);

/** The track picked by hand before, found again in this stream; null when it is not here. */
function keptTrack(tracks: readonly TrackOption[], kept: KeptSound): TrackOption | null {
  const lang = kept.audio?.trim() ?? "";
  const name = kept.audioName?.trim().toLowerCase() ?? "";
  const place = kept.audioAt !== undefined && kept.audioOf === tracks.length ? tracks[kept.audioAt] : undefined;
  // Neither a language nor a name was there to keep: the same place, while the tracks are still as nameless.
  if (!lang && !name) return place && !place.label.trim() && !place.lang.trim() ? place : null;
  let found = lang ? tracks.filter((x) => languageMatches(lang, trackLanguage(x))) : [];
  if (name) {
    // Another language under the same name ("Stereo") is another track.
    const named = tracks.filter((x) => x.label.trim().toLowerCase() === name && (!lang || !trackLanguage(x) || languageMatches(lang, trackLanguage(x))));
    if (named.length > 0) found = named;
  }
  if (found.length === 0) return null;
  return (place && found.indexOf(place) >= 0 ? place : undefined) ?? found.find((x) => x.selected) ?? found.find((x) => !isAside(x)) ?? (found[0] as TrackOption);
}

/**
 * The one rule of the sound: the track picked by hand for this channel or film, else the one in [language], else what
 * the stream begins with. Returns the track to switch to, null to leave everything as it is (it plays already, there is
 * no such language, nothing to choose from).
 */
export function chooseSound(tracks: readonly TrackOption[], kept: KeptSound | null | undefined, language: string): TrackOption | null {
  if (tracks.length < 2) return null;
  const mine = kept ? keptTrack(tracks, kept) : null;
  if (mine) return mine.selected ? null : mine;
  if (!language.trim()) return null;
  const spoken = tracks.filter((x) => !isAside(x) && languageMatches(language, trackLanguage(x)));
  return spoken.some((x) => x.selected) ? null : spoken[0] ?? null;
}

/** How often one list is switched: a TV that takes the switch and goes back is not fought with. */
const SOUND_TRIES = 3;

/** [chooseSound] over a list that comes piece by piece: asked anew when the tracks change, silent once one is picked by hand. */
export class SoundChoice {
  private list = "";
  private left = 0;
  private hand = false;
  constructor(private readonly kept: KeptSound | null, private readonly language: string) {}

  /** [anew]: the stream has just been opened (again): the tries are counted from here. */
  next(tracks: readonly TrackOption[], anew = false): TrackOption | null {
    if (anew) this.list = "";
    if (this.hand || tracks.length < 2) return null;
    const list = JSON.stringify(tracks.map((x) => [x.id, x.lang, x.label]));
    if (list !== this.list) { this.list = list; this.left = SOUND_TRIES; }
    if (this.left <= 0) return null;
    const pick = chooseSound(tracks, this.kept, this.language);
    if (pick) this.left--;
    return pick;
  }

  /** The viewer picked one: it stays. */
  byHand(): void { this.hand = true; }
}

export type SubtitleAction = { kind: "none" } | { kind: "off" } | { kind: "select"; track: TrackOption };

/** TrackMemory.subtitleAction: what a remembered subtitle choice (a language or [SUBTITLES_OFF]) asks for. */
export function subtitleAction(tracks: readonly TrackOption[], choice: string | null | undefined): SubtitleAction {
  if (!choice || !choice.trim()) return { kind: "none" };
  if (choice === SUBTITLES_OFF) return tracks.some((x) => x.selected) ? { kind: "off" } : { kind: "none" };
  if (tracks.some((x) => x.selected && languageMatches(choice, x.lang))) return { kind: "none" };
  const track = tracks.find((x) => languageMatches(choice, x.lang));
  return track ? { kind: "select", track } : { kind: "none" };
}

/** The audio tile is there only with a choice to make (PlayerHud.kt: `audioCount > 1`), subtitles with any track. */
export function showAudioTile(audio: readonly TrackOption[]): boolean { return audio.length > 1; }
export function showSubtitleTile(subs: readonly TrackOption[]): boolean { return subs.length > 0; }

/* ---------- The <video> element's own lists (feature-checked: Chromium has `audioTracks` only behind a flag) ---------- */

interface AudioTrackLike { id: string; kind?: string; label: string; language: string; enabled: boolean }
interface ListLike<T> { length: number; [i: number]: T; addEventListener?(type: string, fn: () => void): void; removeEventListener?(type: string, fn: () => void): void }

function audioList(video: HTMLVideoElement): ListLike<AudioTrackLike> | null {
  const list = (video as unknown as { audioTracks?: ListLike<AudioTrackLike> }).audioTracks;
  return list && typeof list.length === "number" ? list : null;
}

function textList(video: HTMLVideoElement): ListLike<TextTrack> | null {
  const list = (video as unknown as { textTracks?: ListLike<TextTrack> }).textTracks;
  return list && typeof list.length === "number" ? list : null;
}

/** What is drawn over the picture. A TV may name a forced track otherwise ("forced", ""): it needs an Off as well. */
const isSubtitle = (t: TextTrack) => !/^(metadata|chapters|descriptions)$/.test(t.kind);

/** The text tracks a viewer can pick, with their index in the element's list as the id. */
function elementSubtitles(video: HTMLVideoElement, base = 0, only?: (t: TextTrack) => boolean): TrackOption[] {
  const list = textList(video);
  if (!list) return [];
  const out: TrackOption[] = [];
  for (let i = 0; i < list.length; i++) {
    const t = list[i] as TextTrack;
    if (!isSubtitle(t) || (only && !only(t))) continue;
    out.push({ id: base + i, label: t.label || "", lang: t.language || "", selected: t.mode === "showing" });
  }
  return out;
}

function showText(video: HTMLVideoElement, index: number | null, only?: (t: TextTrack) => boolean): void {
  const list = textList(video);
  if (!list) return;
  for (let i = 0; i < list.length; i++) {
    const t = list[i] as TextTrack;
    if (!isSubtitle(t) || (only && !only(t))) continue;
    t.mode = i === index ? "showing" : "disabled";
  }
}

function listen(list: ListLike<unknown> | null, fn: () => void): () => void {
  if (!list || !list.addEventListener) return () => undefined;
  const events = ["change", "addtrack", "removetrack"];
  events.forEach((e) => list.addEventListener?.(e, fn));
  return () => events.forEach((e) => list.removeEventListener?.(e, fn));
}

/**
 * The tracks of the page's own decoder (the TV's <video src>, mpegts.js on Media Source): `audioTracks` where the
 * browser has it (Safari, some TV firmware; Chromium only behind a flag), `textTracks` everywhere.
 */
export function elementTracks(video: HTMLVideoElement): TrackSource {
  return {
    audio() {
      const list = audioList(video);
      if (!list) return [];
      const out: TrackOption[] = [];
      for (let i = 0; i < list.length; i++) {
        const t = list[i] as AudioTrackLike;
        out.push({ id: i, label: /^\(null\)$/.test(t.label) ? "" : t.label || "", lang: saidLanguage(t.language), selected: !!t.enabled, ...(/^(commentary|descriptions|main-desc)$/.test(t.kind ?? "") ? { aside: true } : {}) });
      }
      return out;
    },
    subtitles: () => elementSubtitles(video),
    selectAudio(id) {
      const list = audioList(video);
      if (!list || id < 0 || id >= list.length) return;
      // Enable the chosen one first: some players drop the sound for a moment with none enabled.
      (list[id] as AudioTrackLike).enabled = true;
      for (let i = 0; i < list.length; i++) if (i !== id) (list[i] as AudioTrackLike).enabled = false;
    },
    selectSubtitle: (id) => showText(video, id),
    watch(fn) {
      const a = listen(audioList(video), fn);
      const t = listen(textList(video), fn);
      return () => { a(); t(); };
    },
  };
}

/* ---------- hls.js: its alternate renditions, plus the CEA-608 captions it puts on the element ---------- */

/** The CHARACTERISTICS of a rendition that tells what is on the screen. */
const DESCRIBES = /describes-video/;

/** What of hls.js is used here (kept structural so the library is still loaded only when needed). */
export interface HlsTrackApi {
  readonly audioTracks: ReadonlyArray<{ name: string; lang?: string; audioCodec?: string; characteristics?: string }>;
  audioTrack: number;
  readonly subtitleTracks: ReadonlyArray<{ name: string; lang?: string }>;
  subtitleTrack: number;
  subtitleDisplay: boolean;
  on(event: string, fn: () => void): void;
  off(event: string, fn: () => void): void;
}

/** Ids at and above this name a caption track of the element (CEA-608 inside the video), not an hls.js subtitle. */
export const CAPTION_ID_BASE = 1000;

export const HLS_TRACK_EVENTS = [
  "hlsManifestParsed", "hlsAudioTracksUpdated", "hlsAudioTrackSwitched", "hlsSubtitleTracksUpdated", "hlsSubtitleTrackSwitch",
];

/** In-stream captions hls.js draws as the element's text tracks; its own subtitle renditions are picked through it. */
const isCaption = (t: TextTrack) => t.kind === "captions";

export function hlsTracks(hls: () => HlsTrackApi | null, video: HTMLVideoElement): TrackSource {
  return {
    audio() {
      const h = hls();
      if (!h) return [];
      return h.audioTracks.map((t, i) => ({ id: i, label: t.name || "", lang: t.lang || "", selected: i === h.audioTrack,
        ...(t.audioCodec ? { codec: t.audioCodec } : {}), ...(DESCRIBES.test(t.characteristics ?? "") ? { aside: true } : {}) }));
    },
    subtitles() {
      const h = hls();
      const own = h ? h.subtitleTracks.map((t, i) => ({ id: i, label: t.name || "", lang: t.lang || "", selected: h.subtitleDisplay && i === h.subtitleTrack })) : [];
      return [...own, ...elementSubtitles(video, CAPTION_ID_BASE, isCaption)];
    },
    selectAudio(id) {
      const h = hls();
      if (h && id >= 0 && id < h.audioTracks.length) h.audioTrack = id;
    },
    selectSubtitle(id) {
      const h = hls();
      if (id !== null && id >= CAPTION_ID_BASE) {
        if (h) h.subtitleTrack = -1;
        showText(video, id - CAPTION_ID_BASE, isCaption);
        return;
      }
      showText(video, null, isCaption);
      if (!h) return;
      if (id === null) { h.subtitleTrack = -1; return; }
      h.subtitleDisplay = true;
      h.subtitleTrack = id;
    },
    watch(fn) {
      const h = hls();
      HLS_TRACK_EVENTS.forEach((e) => h?.on(e, fn));
      const t = listen(textList(video), fn);
      return () => { HLS_TRACK_EVENTS.forEach((e) => h?.off(e, fn)); t(); };
    },
  };
}

/**
 * The audio renditions an HLS master playlist offers (#EXT-X-MEDIA TYPE=AUDIO), for a TV whose own decoder plays the
 * stream but does not tell its tracks (Chromium keeps `audioTracks` behind a flag: Tizen, webOS). With more than one,
 * the player offers them and opens the stream on hls.js, which can switch (#772).
 */
export function audioRenditions(master: string): TrackOption[] {
  const out = renditionsOf(master, "AUDIO");
  if (out.length > 0 && !out.some((t) => t.selected)) (out[0] as TrackOption).selected = true;
  return out;
}

/** The subtitles it offers (TYPE=SUBTITLES), for the same TV: it may draw the default ones and tell no text track. */
export function subtitleRenditions(master: string): TrackOption[] { return renditionsOf(master, "SUBTITLES"); }

function renditionsOf(master: string, type: "AUDIO" | "SUBTITLES"): TrackOption[] {
  if (!/^\s*#EXTM3U/.test(master)) return [];
  const out: TrackOption[] = [];
  const seen = new Set<string>();
  for (const line of master.split(/\r?\n/)) {
    if (!line.startsWith("#EXT-X-MEDIA:") || line.indexOf(`TYPE=${type}`) < 0) continue;
    const attr = (k: string) => (line.match(new RegExp(`${k}="([^"]*)"`)) ?? [])[1] ?? "";
    const label = attr("NAME");
    const lang = attr("LANGUAGE");
    const key = `${label}|${lang}`;
    if (seen.has(key)) continue; // the same track in several groups (one per quality)
    seen.add(key);
    out.push({ id: out.length, label, lang, selected: /DEFAULT=YES/.test(line), ...(DESCRIBES.test(attr("CHARACTERISTICS")) ? { aside: true } : {}) });
  }
  return out;
}

/** An address that is surely not an HLS playlist (a file or a raw stream): no need to look inside it. */
export function surelyNotHls(url: string): boolean {
  return /\.(ts|mts|mp4|m4v|mkv|avi|mov|webm|mp3|aac|flv)(\?|#|$)/i.test(url);
}

/** The audio and subtitle renditions of a master playlist. */
export interface Renditions { audio: TrackOption[]; subs: TrackOption[] }
const NO_RENDITIONS: Renditions = { audio: [], subs: [] };

/**
 * The renditions of the stream at [url], read from its start only (64 KB at most, then the download stops):
 * a provider's address often has no ".m3u8" in it, or is a raw MPEG-TS stream that never ends (#822).
 */
export function fetchRenditions(url: string, headers?: Record<string, string>): Promise<Renditions> {
  const had = asked.get(url);
  if (had) return had;
  // A refusal is not an answer: the same address is asked again the next time.
  const answer = readRenditions(url, headers);
  if (asked.size >= 100) asked.clear();
  asked.set(url, answer);
  return answer.catch((e: unknown) => {
    if (asked.get(url) === answer) asked.delete(url);
    if (e === REFUSED) return NO_RENDITIONS;
    throw e;
  });
}
/**
 * The addresses looked at in this run. After every short freeze the stream was opened once more beside the picture, and
 * a provider that allows one connection cut the picture for it, which was the next freeze.
 */
const asked = new Map<string, Promise<Renditions>>();
const REFUSED = new Error("refused");

const renditionsIn = (master: string): Renditions => ({ audio: audioRenditions(master), subs: subtitleRenditions(master) });

async function readRenditions(url: string, headers?: Record<string, string>): Promise<Renditions> {
  if (surelyNotHls(url)) return NO_RENDITIONS;
  // An engine that hands an answer over only whole would read an endless stream into memory: only a sure playlist there.
  if (!(typeof Response !== "undefined" && "body" in Response.prototype) && !/\.m3u8(\?|$)/i.test(url)) return NO_RENDITIONS;
  const r = await fetch(url, { headers });
  if (!r.ok) throw REFUSED;
  const type = r.headers.get("content-type") ?? "";
  const reader = r.body && typeof r.body.getReader === "function" ? r.body.getReader() : null;
  if (!reader) return /mpegurl/i.test(type) || /\.m3u8(\?|$)/i.test(url) ? renditionsIn(await r.text()) : NO_RENDITIONS;
  const parts: Uint8Array[] = [];
  let size = 0;
  try {
    while (size < 65_536) {
      const { done, value } = await reader.read();
      if (done || !value) break;
      parts.push(value);
      size += value.length;
      if (size >= 7 && parts.length === 1 && value[0] !== 0x23 && value[0] !== 0xef && value[0] !== 0x20 && value[0] !== 0x0a && value[0] !== 0x0d) break; // not text: a raw stream
    }
  } finally { reader.cancel().catch(() => undefined); }
  const all = new Uint8Array(size);
  let at = 0;
  for (const p of parts) { all.set(p, at); at += p.length; }
  return renditionsIn(new TextDecoder("utf-8").decode(all));
}
