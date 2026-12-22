import { afterEach, describe, expect, it, vi } from "vitest";
import { cachedCode, dropPhoneCode, relayWait, sanePayload } from "./phoneRelay";
import { newKey, seal, typedKey } from "./pairCrypto";

const store = new Map<string, string>();
(globalThis as unknown as { localStorage: Pick<Storage, "getItem" | "setItem" | "removeItem"> }).localStorage = {
  getItem: (k) => store.get(k) ?? null, setItem: (k, v) => { store.set(k, v); }, removeItem: (k) => { store.delete(k); },
};

describe("the kept phone code", () => {
  afterEach(() => store.clear());
  const keep = (until: number, key: string | null = "k") => store.set("skmate.pair.phone", JSON.stringify({ code: "123456", secret: "s", until, key: key ?? undefined, typed: key ? "ABCD2345" : undefined }));
  it("is shown again while it lives, not in its last moments", () => {
    const now = 1_000_000_000;
    keep(now / 1000 + 300);
    expect(cachedCode(now)?.code).toBe("123456");
    keep(now / 1000 + 20);
    expect(cachedCode(now)).toBeNull();
  });
  it("is not shown without its key when this engine can seal (it would go in the clear)", () => {
    keep(Date.now() / 1000 + 300, null);
    expect(cachedCode()).toBeNull();
  });
  it("is forgotten when used or replaced, and a broken one reads as none", () => {
    keep(Date.now() / 1000 + 300);
    dropPhoneCode();
    expect(cachedCode()).toBeNull();
    store.set("skmate.pair.phone", "{bad");
    expect(cachedCode()).toBeNull();
  });
});

describe("what the TV lets in from a phone", () => {
  it("takes real addresses, a port, a login in the address, a local server", () => {
    expect(sanePayload({ kind: "m3u", url: "http://192.168.1.10:8000/get.php?username=a&password=b" })).toBe(true);
    expect(sanePayload({ kind: "m3u", url: "http://u:p@h.com/a.m3u8|User-Agent=VLC" })).toBe(true);
    expect(sanePayload({ kind: "xtream", server: "https://srv.tv:8443", user: "u", password: "p w" })).toBe(true);
  });
  it("refuses what is not a playlist", () => {
    for (const url of ["javascript:alert(1)", "http://", "http://a b.com", "ftp://h.com/a", "http://h.com/<s>", `http://h.com/${"a".repeat(2100)}`])
      expect(sanePayload({ kind: "m3u", url })).toBe(false);
    expect(sanePayload({ kind: "xtream", server: "http://h.com", user: "u\u0007", password: "p" })).toBe(false);
    expect(sanePayload({ kind: "xtream", server: "http://h.com", user: "u", password: "p".repeat(200) })).toBe(false);
    expect(sanePayload({ kind: "xtream", server: "abc", user: "u", password: "p" })).toBe(false);
    expect(sanePayload({ kind: "backup" })).toBe(false);
  });
});

describe("a code with a key takes only what is sealed with it", () => {
  const code = { code: "123456", secret: "s", until: Date.now() / 1000 + 600 };
  const answer = (payload: Record<string, string>) => vi.stubGlobal("fetch", vi.fn(async () => ({ status: 200, json: async () => ({ payload }) })));
  afterEach(() => vi.unstubAllGlobals());
  const plain = { kind: "m3u", url: "http://h.com/a.m3u", name: "Дом" };

  it("opens a box made with its key and gives the playlist", async () => {
    const key = newKey();
    answer({ kind: "enc", ...(await seal(key, "123456", plain)) });
    expect(await relayWait({ ...code, key })).toMatchObject({ type: "m3u", server: "http://h.com/a.m3u", name: "Дом" });
  });
  it("opens a box made on a computer with the short key typed there, and not with another", async () => {
    const box = await seal((await typedKey("ABCD2345", "123456")) as string, "123456", plain);
    answer({ kind: "enc", ...box });
    expect(await relayWait({ ...code, key: newKey(), typed: "ABCD2345" })).toMatchObject({ server: "http://h.com/a.m3u" });
    expect(await relayWait({ ...code, key: newKey(), typed: "ABCD2346" })).toBe("gone");
  });
  it("ends the code for a plain payload, a box of another key or code, and a sealed payload that is not a playlist", async () => {
    const key = newKey();
    answer(plain);
    expect(await relayWait({ ...code, key })).toBe("gone");
    answer({ kind: "enc", ...(await seal(newKey(), "123456", plain)) });
    expect(await relayWait({ ...code, key })).toBe("gone");
    answer({ kind: "enc", ...(await seal(key, "999999", plain)) });
    expect(await relayWait({ ...code, key })).toBe("gone");
    answer({ kind: "enc", ...(await seal(key, "123456", { kind: "m3u", url: "javascript:alert(1)", name: "" })) });
    expect(await relayWait({ ...code, key })).toBe("gone");
  });
  it("a code without a key (an engine that cannot seal) takes the plain way, and no box", async () => {
    answer(plain);
    expect(await relayWait(code)).toMatchObject({ type: "m3u" });
    answer({ kind: "enc", n: "AAAAAAAAAAAAAAAA", b: "A".repeat(40) });
    expect(await relayWait(code)).toBe("gone");
  });
});
