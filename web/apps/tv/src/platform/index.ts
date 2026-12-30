import { desktop } from "../state/desktop";
import { startStood } from "../state/bootGuard";
import { capacitorApp } from "./android";

export type PlatformId = "webos" | "tizen" | "browser";

/** Which TV the page runs on; decides the key registration and the packaging, nothing else. */
export function detectPlatform(ua: string = navigator.userAgent): PlatformId {
  if (/web0s|webos/i.test(ua)) return "webos";
  if (/tizen/i.test(ua)) return "tizen";
  return "browser";
}

/**
 * How many pictures a TV can decode at once for a page. Samsung gives one hardware decoder (measured on a Tizen 5 set).
 * LG plays one media at a time (its own FAQ, "Can I use two video tags at the same time?"): the second channel put the
 * first one out for good, with no word to the page (webOS 25, #5003). Elsewhere the count is not known.
 */
export const decodersOf = (platform: PlatformId): number => (platform === "browser" ? Infinity : 1);

interface TizenApi { tvinputdevice?: { registerKey(name: string): void } }

/**
 * The keys Tizen delivers only once they are registered: everything the Android player answers to (its PlayerHud and
 * the shell around it): the media keys, CH+/−, the digits for direct tune, Info, the channel list and "previous
 * channel" keys, the four colour keys. An older Tizen without one of them skips it.
 */
const TIZEN_KEYS = [
  "MediaPlayPause", "MediaPlay", "MediaPause", "MediaStop", "MediaRewind", "MediaFastForward", "MediaTrackPrevious", "MediaTrackNext",
  "ChannelUp", "ChannelDown", "PreviousChannel", "ChannelList", "Info", "Menu", "Exit",
  "ColorF0Red", "ColorF1Green", "ColorF2Yellow", "ColorF3Blue",
  "0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
];

/** The remote's Exit on Samsung; LG keeps its own for the system. */
const TIZEN_EXIT = 10182;
let closeOpen: (() => boolean) | null = null;
/** What Exit does before leaving the app: true = something was closed and the app stays. */
export function onExitKey(fn: (() => boolean) | null): void { closeOpen = fn; }

/** Sent just before the app closes itself: whoever holds a stream lets it go. */
export const LEAVING = "skmate:leaving";

/** Tizen delivers some remote keys only after they are registered. */
export function registerRemoteKeys(platform: PlatformId): void {
  if (platform !== "tizen") return;
  const tizen = (window as unknown as { tizen?: TizenApi }).tizen;
  // Exit closes what is open over the picture first (#5031); a page with nothing to close leaves the app, as before.
  window.addEventListener("keydown", (e) => {
    if (e.keyCode !== TIZEN_EXIT) return;
    e.preventDefault();
    e.stopImmediatePropagation();
    if (!e.repeat && !closeOpen?.()) exitApp(platform);
  }, true);
  for (const key of TIZEN_KEYS) {
    try { tizen?.tvinputdevice?.registerKey(key); } catch { /* an older Tizen has fewer keys */ }
  }
}

/**
 * A remote key by what it means, as the Android player names them (Key.ChannelUp, Key.MediaPlayPause …). TV remotes
 * often send only a keyCode, so the codes decide; a computer keyboard's names are taken too.
 * Tizen: 427/428 CH±, 10252 Play/Pause, 415 Play, 19 Pause, 413 Stop, 412 RW, 417 FF, 10232/10233 track prev/next,
 * 10190 previous channel, 10073 channel list, 457 Info, 403–406 colours, 48–57 digits. webOS: CH± arrive as 33/34
 * (PageUp/PageDown), the media and colour keys with the same codes as Tizen.
 */
export type RemoteKey =
  | "up" | "down" | "left" | "right" | "ok"
  | "chUp" | "chDown" | "playPause" | "play" | "pause" | "stop" | "rewind" | "forward" | "next" | "prev"
  | "lastChannel" | "channelList" | "info" | "menu" | "red" | "green" | "yellow" | "blue"
  | { digit: number };

const CODES: Record<number, RemoteKey> = {
  38: "up", 40: "down", 37: "left", 39: "right", 13: "ok",
  427: "chUp", 428: "chDown", 33: "chUp", 34: "chDown",
  10252: "playPause", 415: "play", 19: "pause", 413: "stop", 412: "rewind", 417: "forward",
  10232: "prev", 10233: "next", 10190: "lastChannel", 10073: "channelList", 457: "info", 82: "menu", 93: "menu",
  403: "red", 404: "green", 405: "yellow", 406: "blue",
};
const NAMES: Record<string, RemoteKey> = {
  ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok",
  MediaPlayPause: "playPause", MediaPlay: "play", MediaPause: "pause", MediaStop: "stop",
  MediaRewind: "rewind", MediaFastForward: "forward", MediaTrackNext: "next", MediaTrackPrevious: "prev",
  ChannelUp: "chUp", ChannelDown: "chDown", PageUp: "chUp", PageDown: "chDown", ContextMenu: "menu", Menu: "menu",
};

export function remoteKey(e: KeyboardEvent): RemoteKey | null {
  const byName = e.key ? NAMES[e.key] : undefined;
  if (byName) return byName;
  if (e.key && e.key.length === 1 && e.key >= "0" && e.key <= "9") return { digit: Number(e.key) };
  const code = e.keyCode;
  if (code >= 48 && code <= 57 && !e.shiftKey) return { digit: code - 48 };
  if (code >= 96 && code <= 105) return { digit: code - 96 }; // the number pad of a keyboard
  return CODES[code] ?? null;
}

interface TizenApp { application?: { getCurrentApplication(): { exit(): void } } }
interface WebOsApi { platformBack?(): void }
interface PalmSystemApi { platformBack?(): void }

let leaveAsked = -Infinity;
/** When the app last asked to be left (Media Station X: platform/webBack.ts does not stand in the way of the next Back). */
export const leaveAskedAt = (): number => leaveAsked;

/**
 * Leaves the app the TV's way, as the stores require for Back on the entry screen (LG App Self Checklist, Samsung QA):
 * Tizen closes the application; webOS (appinfo `disableBackHistoryAPI: true`, so the app owns Back) calls
 * `webOS.platformBack()` — webOSTV.js, or the system's own `PalmSystem` when that library is not loaded — which on
 * webOS 6+ shows the system's exit question and on older webOS returns to the launcher; `window.close()` as the last
 * resort. In the Android shell Capacitor's App.exitApp closes the app. In a desktop browser there is nothing to leave to: false, and the page stays.
 */
export function exitApp(platform: PlatformId = detectPlatform()): boolean {
  leaveAsked = Date.now();
  startStood(); // leaving by choice is not a start that was cut off
  const app = desktop();
  if (app?.leave) { app.leave(); return true; }
  // The Android shell (Capacitor): its App plugin closes the app. `platform` is "browser" there (no TV user agent).
  if (platform === "browser") {
    const shell = capacitorApp();
    if (shell) { try { shell.exitApp(); return true; } catch { /* fall through */ } }
  }
  const w = window as unknown as { tizen?: TizenApp; webOS?: WebOsApi; PalmSystem?: PalmSystemApi; parent?: Window; top?: Window };
  // The page may sit in a frame of another app (Media Station X opens a site in one): the Tizen API is then on the frame above.
  const tizenOf = (): TizenApp | undefined => {
    for (const win of [w, w.parent, w.top]) {
      try { const t = (win as unknown as { tizen?: TizenApp } | undefined)?.tizen; if (t?.application) return t; } catch { /* a frame of another origin */ }
    }
    return undefined;
  };
  try {
    const t = tizenOf();
    if (t) { try { window.dispatchEvent(new Event(LEAVING)); } catch { /* the exit itself closes it */ } t.application?.getCurrentApplication().exit(); return true; }
    if (platform === "webos") {
      if (w.webOS?.platformBack) { w.webOS.platformBack(); return true; }
      if (w.PalmSystem?.platformBack) { w.PalmSystem.platformBack(); return true; }
      window.close();
      return true;
    }
  } catch { /* fall through: try closing the window */ }
  // No TV API here (a site opened inside Media Station X, or a plain browser): go back to whatever opened the page, so the
  // Back key does not end up dead. A page with nothing behind it closes itself where the host allows it.
  try { if (window.history.length > 1) { window.history.back(); return true; } } catch { /* no history */ }
  try { window.close(); } catch { /* nothing else to try */ }
  return platform !== "browser";
}

/** Whether the app can close itself here (a TV or the Android shell): only then Settings shows an Exit line. */
export function canExit(platform: PlatformId = detectPlatform()): boolean {
  return platform !== "browser" || !!capacitorApp();
}
