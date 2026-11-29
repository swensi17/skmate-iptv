/*
 * TextDecoder for a browser that has none (Tizen 2.4, 2016): UTF-8 only, with `{ stream: true }` (a character split
 * between two chunks of a guide is kept for the next one). Installed only where it is missing.
 */
class Utf8Decoder {
  private rest: number[] = [];
  readonly encoding = "utf-8";
  decode(input?: ArrayBufferView | ArrayBuffer, opts?: { stream?: boolean }): string {
    const src = input ? (input instanceof ArrayBuffer ? new Uint8Array(input) : new Uint8Array(input.buffer, input.byteOffset, input.byteLength)) : new Uint8Array(0);
    const bytes = this.rest.length ? this.rest.concat(Array.prototype.slice.call(src) as number[]) : src;
    this.rest = [];
    let out = "";
    const n = bytes.length;
    let i = 0;
    const codes: number[] = [];
    const flush = () => { out += String.fromCharCode.apply(null, codes); codes.length = 0; };
    while (i < n) {
      const b = bytes[i] as number;
      const need = b < 0x80 ? 0 : b >= 0xf0 ? 3 : b >= 0xe0 ? 2 : b >= 0xc0 ? 1 : -1;
      if (need < 0) { codes.push(0xfffd); i++; continue; }
      if (i + need >= n && need > 0) {
        if (opts && opts.stream) { for (let k = i; k < n; k++) this.rest.push(bytes[k] as number); break; }
        codes.push(0xfffd); break;
      }
      let cp = need === 0 ? b : b & (0x3f >> need);
      for (let k = 1; k <= need; k++) cp = (cp << 6) | ((bytes[i + k] as number) & 0x3f);
      i += need + 1;
      if (cp > 0xffff) { cp -= 0x10000; codes.push(0xd800 + (cp >> 10), 0xdc00 + (cp & 0x3ff)); } else codes.push(cp);
      if (codes.length > 8000) flush();
    }
    flush();
    return out;
  }
}

export function installTextDecoder(w: { TextDecoder?: unknown } = window as unknown as { TextDecoder?: unknown }): void {
  if (typeof w.TextDecoder === "function") return;
  w.TextDecoder = Utf8Decoder;
}
export { Utf8Decoder };
