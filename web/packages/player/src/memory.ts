import { isZoomMode, type ZoomMode } from "./zoom";

/*
 * What the viewer chose for one item, as Android's PlaybackPrefsStore keeps it (playback_prefs): the zoom picked in
 * the player, and the audio / subtitle choice as a *language* (ids change between streams of one channel and
 * between episodes, "the German track" does not). The key is a channel, a film, or a whole series.
 */

export interface ItemPrefs {
  zoom?: ZoomMode;
  /** The language of the audio track picked last. */
  audio?: string;
  /**
   * The name of the audio track picked last ("Track 2 - [English]"): a live channel's tracks often name no language,
   * and Android 2.5.2 (LivePreviewEngine.rememberAudio) keeps a channel's sound track by its name.
   */
  audioName?: string;
  /** Its place and how many tracks there were: all there is to know a track by that has no language and no name. */
  audioAt?: number;
  audioOf?: number;
  /** The language of the subtitle track picked last, or SUBTITLES_OFF. */
  sub?: string;
  /** When it was last written: the oldest items go first once the store is full. */
  at: number;
}

interface StorageLike { getItem(k: string): string | null; setItem(k: string, v: string): void }

/** What a provider changes in the address of the same stream: a signature, a time it runs out at. */
const PASSING = /^(?:.*token.*|.*sign.*|sig|hash|md5|auth.*|exp.*|e|st|t|ts|time.*|session.*|sid|key|hdnts|hdnea|policy|jwt)$/i;
/** A long mix of letters and digits in the path is a token too. */
const LONG_MIX = /\/(?=[^/]*\d)(?=[^/]*[a-z])[a-z0-9_~=-]{20,}(?=\/)/gi;
/**
 * The key of a channel ("name|address") or a film without what changes in the address from one loading of the playlist
 * to the next: the choice made for it went with the old token (#935). The name keeps two streams apart.
 */
export function lastingKey(key: string): string {
  const at = key.search(/https?:\/\//i);
  if (at < 0) return key;
  const q = key.indexOf("?", at);
  let path = q < 0 ? key.slice(at) : key.slice(at, q);
  if (at > 0) path = path.replace(LONG_MIX, "/*");
  const kept = q < 0 ? [] : key.slice(q + 1).split("&").filter((x) => !PASSING.test(x.split("=")[0] ?? ""));
  return key.slice(0, at) + path + (kept.length > 0 ? `?${kept.join("&")}` : "");
}

const KEY = "skmate.itemPrefs.v1";
/** Enough for every channel and film a household really returns to; older choices are dropped first. */
const MAX_ITEMS = 500;

export class ItemPrefsStore {
  constructor(private readonly storage: () => StorageLike | null) {}

  private read(): Record<string, ItemPrefs> {
    try {
      const raw = this.storage()?.getItem(KEY);
      const v = raw ? (JSON.parse(raw) as unknown) : null;
      return v && typeof v === "object" ? (v as Record<string, ItemPrefs>) : {};
    } catch { return {}; }
  }

  private write(all: Record<string, ItemPrefs>): void {
    const keys = Object.keys(all);
    if (keys.length > MAX_ITEMS) {
      keys.sort((a, b) => (all[a]?.at ?? 0) - (all[b]?.at ?? 0)).slice(0, keys.length - MAX_ITEMS).forEach((k) => { delete all[k]; });
    }
    try { this.storage()?.setItem(KEY, JSON.stringify(all)); } catch { /* full or unavailable: the choice holds for this session only */ }
  }

  private patch(key: string, p: Partial<ItemPrefs>): void {
    if (!key) return;
    const all = this.read();
    const k = lastingKey(key);
    all[k] = { ...(all[k] ?? all[key]), ...p, at: Date.now() };
    if (k !== key) delete all[key];
    this.write(all);
  }

  get(key: string): ItemPrefs | null {
    if (!key) return null;
    const all = this.read();
    const p = all[lastingKey(key)] ?? all[key]; // the second: written before 2.9.28
    if (!p) return null;
    return { ...p, ...(p.zoom !== undefined && !isZoomMode(p.zoom) ? { zoom: undefined } : {}) };
  }

  rememberZoom(key: string, zoom: ZoomMode): void { this.patch(key, { zoom }); }
  /** The track picked by hand, by all there is to know it by; one choice takes the place of the other whole. [at]: its place among [of]. */
  rememberAudio(key: string, lang: string, name = "", at?: number, of?: number): void {
    if (!lang.trim() && !name.trim() && at === undefined) return;
    this.patch(key, { audio: lang.trim() ? lang : undefined, audioName: name.trim() ? name : undefined, audioAt: at, audioOf: of });
  }
  rememberSubtitle(key: string, langOrOff: string): void { if (langOrOff.trim()) this.patch(key, { sub: langOrOff }); }

  /** Settings › reset saved zoom: every item back to the default zoom; audio and subtitle choices are kept. */
  clearZoom(): void {
    const all = this.read();
    for (const k of Object.keys(all)) {
      const p = all[k] as ItemPrefs;
      if (p.zoom === undefined) continue;
      delete p.zoom;
      if (p.audio === undefined && p.audioName === undefined && p.audioAt === undefined && p.sub === undefined) delete all[k];
    }
    this.write(all);
  }

  /** How many items remember a zoom (the reset row's count). */
  zoomCount(): number {
    return Object.values(this.read()).filter((p) => p && p.zoom !== undefined).length;
  }
}

export const itemPrefs = new ItemPrefsStore(() => (typeof localStorage !== "undefined" ? localStorage : null));
