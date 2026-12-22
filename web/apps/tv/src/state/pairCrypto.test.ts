import { describe, expect, it } from "vitest";
import { fromB64u, newKey, newTyped, openSealed, seal, toB64u, typedKey } from "./pairCrypto";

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
