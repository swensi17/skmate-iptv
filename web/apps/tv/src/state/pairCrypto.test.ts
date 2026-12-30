import { describe, expect, it, vi } from "vitest";
import { canOpen, canSeal, canType, fromB64u, newKey, newTyped, openSealed, seal, toB64u, typedKey } from "./pairCrypto";

describe("the phone's playlist sealed end to end", () => {
  const payload = { kind: "xtream", server: "http://srv.example:8080", user: "me", password: "p@ss w0rd", name: "Дом" };
  it("opens with the same key and code, and gives back every field", async () => {
    const key = newKey();
    const box = await seal(key, "123456", payload);
    expect(await openSealed(key, "123456", box.n, box.b)).toEqual(payload);
    expect(key).toHaveLength(43);
    expect(box.n).toHaveLength(16);
  });
  it("makes the same key from a typed one everywhere (Android checks this very value)", async () => {
    expect(await typedKey("ABCD2345", "123456")).toBe("WV_76QQZqP96HaqbUovNJCPtdqoy8uNRbfutwtg3RYU");
    expect(newTyped()).toMatch(/^[A-HJ-NP-Z2-9]{8}$/);
  });
  it("has a key and opens on a TV with neither crypto.subtle nor TextEncoder (Samsung, #5780)", async () => {
    const key = newKey(), box = await seal(key, "123456", payload), engine = crypto;
    vi.stubGlobal("crypto", { getRandomValues: (a: Uint8Array) => engine.getRandomValues(a) });
    vi.stubGlobal("TextEncoder", undefined);
    try {
      expect([canOpen(), canSeal()]).toEqual([true, false]);
      expect(newKey()).toHaveLength(43);
      expect(await openSealed(key, "123456", box.n, box.b)).toEqual(payload);
      expect(await openSealed(key, "123457", box.n, box.b)).toBeNull();
    } finally { vi.unstubAllGlobals(); }
  });
  it("opens on a TV whose engine refuses to (LG 2016, #5300), at any length, and still for nobody else", async () => {
    const key = newKey();
    const boxes = [];
    for (let n = 0; n < 40; n++) { const what = { kind: "m3u", url: `http://srv.example/${"я".repeat(n)}`, name: "x".repeat(n % 17) }; boxes.push({ what, box: await seal(key, "123456", what) }); }
    const no = vi.spyOn(crypto.subtle, "decrypt").mockRejectedValue(new Error("NotSupportedError"));
    const none = vi.spyOn(crypto.subtle, "importKey").mockRejectedValue(new Error("NotSupportedError"));
    try {
      for (const { what, box } of boxes) expect(await openSealed(key, "123456", box.n, box.b)).toEqual(what);
      const { box } = boxes[7]!;
      expect(await openSealed(newKey(), "123456", box.n, box.b)).toBeNull();
      expect(await openSealed(key, "123457", box.n, box.b)).toBeNull();
      expect(await openSealed(key, "123456", box.n, `${box.b.slice(0, -6)}${box.b.slice(-6, -5) === "A" ? "B" : "A"}${box.b.slice(-5)}`)).toBeNull();
      expect(await canType()).toBe(false); // no short key on the screen then: it would open nothing
    } finally { no.mockRestore(); none.mockRestore(); }
    expect(await canType()).toBe(true);
  });
  it("gives the first TextDecoder a view, never a bare buffer", async () => {
    const key = newKey(), box = await seal(key, "123456", payload), Real = TextDecoder;
    vi.stubGlobal("TextDecoder", class { decode(b: unknown) { if (!ArrayBuffer.isView(b)) throw new TypeError("not a view"); return new Real().decode(b as Uint8Array); } });
    try { expect(await openSealed(key, "123456", box.n, box.b)).toEqual(payload); } finally { vi.unstubAllGlobals(); }
  });
  it("never shows the playlist in what it sends", async () => {
    const key = newKey();
    const box = await seal(key, "123456", payload);
    for (const word of ["srv.example", "p@ss", "Дом", "xtream"]) expect(box.b).not.toContain(word);
    expect(atob(box.b.replace(/-/g, "+").replace(/_/g, "/")).includes("srv.example")).toBe(false);
  });
  it("opens for nobody else: another key, another code, or one changed byte", async () => {
    const key = newKey();
    const box = await seal(key, "123456", payload);
    expect(await openSealed(newKey(), "123456", box.n, box.b)).toBeNull();
    expect(await openSealed(key, "123457", box.n, box.b)).toBeNull();
    const bytes = fromB64u(box.b) as Uint8Array;
    bytes[3] = (bytes[3] as number) ^ 1;
    expect(await openSealed(key, "123456", box.n, toB64u(bytes))).toBeNull();
    expect(await openSealed(key, "123456", "short", box.b)).toBeNull();
    expect(await openSealed("not a key", "123456", box.n, box.b)).toBeNull();
  });
  it("a new nonce each time, so the same playlist never looks the same twice", async () => {
    const key = newKey();
    const a = await seal(key, "123456", payload);
    const b = await seal(key, "123456", payload);
    expect(a.n).not.toBe(b.n);
    expect(a.b).not.toBe(b.b);
  });
});
