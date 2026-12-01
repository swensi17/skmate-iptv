import { afterEach, describe, expect, it } from "vitest";
import { cachedCode, dropPhoneCode, sanePayload } from "./phoneRelay";

const store = new Map<string, string>();
(globalThis as unknown as { localStorage: Pick<Storage, "getItem" | "setItem" | "removeItem"> }).localStorage = {
  getItem: (k) => store.get(k) ?? null, setItem: (k, v) => { store.set(k, v); }, removeItem: (k) => { store.delete(k); },
};

describe("the kept phone code", () => {
  afterEach(() => store.clear());
  const keep = (until: number) => store.set("skmate.pair.phone", JSON.stringify({ code: "123456", secret: "s", until }));
  it("is shown again while it lives, not in its last moments", () => {
    const now = 1_000_000_000;
    keep(now / 1000 + 300);
    expect(cachedCode(now)?.code).toBe("123456");
    keep(now / 1000 + 20);
    expect(cachedCode(now)).toBeNull();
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
