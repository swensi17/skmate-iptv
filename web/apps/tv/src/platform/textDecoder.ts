/*
 * TextDecoder for a browser that has none (Tizen 2.4, 2016): UTF-8 only, with `{ stream: true }` (a character split
 * between two chunks of a guide is kept for the next one). Installed only where it is missing.
 */
/** Bytes per piece handed to the engine at once (String.fromCharCode.apply has a limit of arguments). */
const BLOCK = 8192;

/** How many bytes the character starting with [b] has; 0 for a continuation byte or a byte no character starts with. */
const lengthOf = (b: number): number => (b < 0x80 ? 1 : b >= 0xf8 ? 0 : b >= 0xf0 ? 4 : b >= 0xe0 ? 3 : b >= 0xc0 ? 2 : 0);

const latin1 = (bytes: Uint8Array): string => {
  try { return String.fromCharCode.apply(null, bytes as unknown as number[]); }
  catch { return String.fromCharCode.apply(null, Array.prototype.slice.call(bytes) as number[]); } // an engine that takes no typed array there
};

/**
 * Character by character, the way every decoder must: what is not UTF-8 becomes U+FFFD. Only for a piece the fast
 * way refused (a broken byte).
 */
function slow(bytes: Uint8Array): string {
  let out = "";
  const codes: number[] = [];
  const flush = () => { out += String.fromCharCode.apply(null, codes); codes.length = 0; };
  for (let i = 0; i < bytes.length;) {
    const b = bytes[i] as number;
    const need = b < 0x80 ? 0 : b >= 0xf0 ? 3 : b >= 0xe0 ? 2 : b >= 0xc0 ? 1 : -1;
    if (need < 0 || i + need >= bytes.length && need > 0) { codes.push(0xfffd); i++; continue; }
    let cp = need === 0 ? b : b & (0x3f >> need);
    for (let k = 1; k <= need; k++) cp = (cp << 6) | ((bytes[i + k] as number) & 0x3f);
    i += need + 1;
    if (cp > 0xffff) { cp -= 0x10000; codes.push(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff)); } else codes.push(cp);
    if (codes.length > 8000) flush();
  }
  flush();
  return out;
}

class Utf8Decoder {
  private rest: Uint8Array = new Uint8Array(0);
  readonly encoding = "utf-8";
  /**
   * The engine does the work: the bytes as Latin-1 (`fromCharCode`), then `escape` + `decodeURIComponent` read them
   * as UTF-8, both native. A byte at a time in script took most of a playlist's start on an old TV. A piece the engine
   * refuses (not UTF-8) is read the slow way. With `{ stream: true }` a character cut at the end waits for the next chunk.
   */
  decode(input?: ArrayBufferView | ArrayBuffer, opts?: { stream?: boolean }): string {
    let bytes = input ? (input instanceof ArrayBuffer ? new Uint8Array(input) : new Uint8Array(input.buffer, input.byteOffset, input.byteLength)) : new Uint8Array(0);
    if (this.rest.length) {
      const joined = new Uint8Array(this.rest.length + bytes.length);
      joined.set(this.rest, 0); joined.set(bytes, this.rest.length);
      bytes = joined;
      this.rest = new Uint8Array(0);
    }
    let end = bytes.length;
    if (opts && opts.stream) {
      // A character begun in the last three bytes and not finished: kept for the next chunk.
      for (let j = end - 1; j >= 0 && j >= end - 3; j--) {
        const len = lengthOf(bytes[j] as number);
        if (len === 0) continue;
        if (len > end - j) { this.rest = new Uint8Array(bytes.subarray(j)); end = j; } // a copy: no slice() on typed arrays before Chromium 45
        break;
      }
    }
    let out = "";
    for (let from = 0; from < end;) {
      let to = Math.min(end, from + BLOCK);
      // Never between the bytes of one character.
      while (to < end && to > from && ((bytes[to] as number) & 0xc0) === 0x80) to--;
      if (to === from) to = Math.min(end, from + BLOCK);
      const piece = bytes.subarray(from, to);
      let text: string;
      try { text = decodeURIComponent(escape(latin1(piece))); } catch { text = slow(piece); }
      out += text;
      from = to;
    }
    return out;
  }
}

export function installTextDecoder(w: { TextDecoder?: unknown } = window as unknown as { TextDecoder?: unknown }): void {
  if (typeof w.TextDecoder === "function") return;
  w.TextDecoder = Utf8Decoder;
}
export { Utf8Decoder };
