import { describe, expect, it } from "vitest";
import { Utf8Decoder } from "./textDecoder";

describe("UTF-8 for old TVs", () => {
  it("decodes Cyrillic, emoji and a character split between chunks", () => {
    const bytes = new TextEncoder().encode("Привет, мир 📺!");
    const d = new Utf8Decoder();
    const cut = 3; // inside «р» (2 bytes) → kept for the next chunk
    const out = d.decode(bytes.subarray(0, cut), { stream: true }) + d.decode(bytes.subarray(cut));
    expect(out).toBe("Привет, мир 📺!");
    expect(new Utf8Decoder().decode(bytes)).toBe(new TextDecoder().decode(bytes));
  });
  it("reads like the engine's decoder, cut anywhere, and marks broken bytes", () => {
    const text = "Канал №1 HD · ★ 📺 ok\n".repeat(900) + "日本語 العربية";
    const bytes = new TextEncoder().encode(text);
    for (const cut of [1, 7, 8191, 8192, 8193, 16000, bytes.length - 2]) {
      const d = new Utf8Decoder();
      expect(d.decode(bytes.subarray(0, cut), { stream: true }) + d.decode(bytes.subarray(cut))).toBe(text);
    }
    const d = new Utf8Decoder();
    let out = "";
    for (let i = 0; i < bytes.length; i += 333) out += d.decode(bytes.subarray(i, i + 333), { stream: true });
    expect(out + d.decode()).toBe(text);
    const broken = new Uint8Array([0x41, 0xff, 0x42, 0xd0]);
    expect(new Utf8Decoder().decode(broken)).toBe("A\ufffdB\ufffd");
  });
});
