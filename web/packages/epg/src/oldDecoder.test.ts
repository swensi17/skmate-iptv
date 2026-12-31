import { gzipSync, strToU8 } from "fflate";
import { afterEach, describe, expect, it, vi } from "vitest";
import { readGuide } from "./stream";

/** Chromium 47 (webOS 3, Tizen 3): decode() is fine, decode(undefined) is a TypeError; no DecompressionStream there. */
class Strict {
  private d: TextDecoder;
  constructor(name?: string) { this.d = new Real(name); }
  decode(...a: [Uint8Array?, TextDecodeOptions?]): string {
    if (a.length > 0 && a[0] === undefined) throw new TypeError("The provided value is not of type '(ArrayBuffer or ArrayBufferView)'");
    return this.d.decode(...a);
  }
}
const Real = TextDecoder;
afterEach(() => vi.unstubAllGlobals());

describe("an engine whose decoder takes no undefined", () => {
  it("reads a file to its end, packed or not, streamed or whole", async () => {
    vi.stubGlobal("TextDecoder", Strict);
    vi.stubGlobal("DecompressionStream", undefined);
    const text = `#EXTM3U\n${"#EXTINF:-1,Канал\nhttp://a.example/1\n".repeat(900)}`, plain = strToU8(text), packed = gzipSync(plain);
    for (const b of [plain, packed]) for (const body of [true, false]) {
      let got = "";
      await readGuide((body ? new Response(b) : { body: null, arrayBuffer: async () => b.slice().buffer }) as Response, (t) => { got += t; });
      expect(got === text).toBe(true);
    }
  });
});
