/** The remote: key codes to names, short and held presses, and the pace of a held key. */
export type KeyName =
  | "up" | "down" | "left" | "right" | "ok" | "back"
  | "chUp" | "chDown" | "playPause" | "play" | "pause" | "stop" | "rewind" | "forward" | "next" | "prev"
  | "last" | "list" | "info" | "menu" | "guide" | "red" | "green" | "yellow" | "blue"
  | "0" | "1" | "2" | "3" | "4" | "5" | "6" | "7" | "8" | "9";

const CODES: Record<number, KeyName> = {
  38: "up", 40: "down", 37: "left", 39: "right", 13: "ok", 27: "back", 8: "back", 461: "back", 10009: "back",
  427: "chUp", 428: "chDown", 33: "chUp", 34: "chDown",
  10252: "playPause", 415: "play", 19: "pause", 413: "stop", 412: "rewind", 417: "forward", 10232: "prev", 10233: "next",
  10190: "last", 10073: "list", 457: "info", 93: "menu", 458: "guide", 403: "red", 404: "green", 405: "yellow", 406: "blue",
};
const NAMES: Record<string, KeyName> = {
  ArrowUp: "up", ArrowDown: "down", ArrowLeft: "left", ArrowRight: "right", Enter: "ok", Escape: "back", Backspace: "back", GoBack: "back", BrowserBack: "back", XF86Back: "back",
  MediaPlayPause: "playPause", MediaPlay: "play", MediaPause: "pause", MediaStop: "stop", MediaRewind: "rewind", MediaFastForward: "forward",
  MediaTrackNext: "next", MediaTrackPrevious: "prev", ChannelUp: "chUp", ChannelDown: "chDown", PageUp: "chUp", PageDown: "chDown", ContextMenu: "menu", Menu: "menu",
  // A computer keyboard, where there are no coloured keys.
  F1: "red", F2: "green", F3: "yellow", F4: "blue",
};

export function keyName(e: { key?: string; keyCode: number; shiftKey?: boolean }): KeyName | null {
  const byName = e.key ? NAMES[e.key] : undefined;
  if (byName) return byName;
  if (e.key && e.key.length === 1 && e.key >= "0" && e.key <= "9") return e.key as KeyName;
  const c = e.keyCode;
  if (c >= 48 && c <= 57 && !e.shiftKey) return String(c - 48) as KeyName;
  if (c >= 96 && c <= 105) return String(c - 96) as KeyName;
  if (c === 82 && !(e.key && e.key.length === 1)) return "menu"; // Android's Menu, not the letter R
  return CODES[c] || null;
}

/** OK held this long is the second meaning of OK (the channel's menu). */
export const HOLD_MS = 600;
/** Back held this long opens the settings. */
export const LONG_BACK_MS = 1000;

export interface KeySink {
  /** [held]: a repeat of a key that stays down. */
  press(key: KeyName, held: boolean): void;
  hold(key: "ok" | "back"): void;
}

/**
 * Turns raw presses into [sink] calls. OK acts on release, or as "hold" once it has been down for [HOLD_MS]. A repeat
 * is dropped until the frame of the one before has begun, so a held arrow never queues up on a slow TV.
 */
export function makeKeys(sink: KeySink, frame: (cb: () => void) => void, later: (cb: () => void, ms: number) => unknown = (cb, ms) => setTimeout(cb, ms), cancel: (id: unknown) => void = (id) => clearTimeout(id as number)) {
  let open = true;
  let okTimer: unknown = null;
  let okDown = false;
  let backTimer: unknown = null;
  const dropOk = (): void => { if (okTimer !== null) cancel(okTimer); okTimer = null; };
  const dropBack = (): void => { if (backTimer !== null) cancel(backTimer); backTimer = null; };
  return {
    down(key: KeyName, repeat: boolean): void {
      if (key === "ok") {
        if (repeat || okDown) return;
        okDown = true;
        dropOk();
        okTimer = later(() => { okTimer = null; sink.hold("ok"); }, HOLD_MS);
        return;
      }
      if (key === "back") {
        if (repeat) return;
        dropBack();
        backTimer = later(() => { backTimer = null; sink.hold("back"); }, LONG_BACK_MS);
        sink.press("back", false);
        return;
      }
      if (repeat) {
        if (!open) return;
        open = false;
        frame(() => { open = true; });
      }
      sink.press(key, repeat);
    },
    up(key: KeyName): void {
      if (key === "back") dropBack();
      if (key !== "ok") return;
      const short = okDown && okTimer !== null;
      okDown = false;
      dropOk();
      if (short) sink.press("ok", false);
    },
    /** The keys went elsewhere (a window of the app over the design): nothing half pressed stays. */
    reset(): void { dropOk(); dropBack(); okDown = false; open = true; },
  };
}
export type Keys = ReturnType<typeof makeKeys>;
