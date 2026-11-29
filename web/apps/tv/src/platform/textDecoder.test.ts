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
});
