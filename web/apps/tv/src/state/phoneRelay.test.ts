import { afterEach, describe, expect, it, vi } from "vitest";
import { cachedCode, dropPhoneCode, patiently, phoneCode, untilCode, relayCode, relayWait, filePayload, sanePayload } from "./phoneRelay";
import { packText } from "@skmate/epg";
import { newKey, seal, toB64u, typedKey } from "./pairCrypto";
import { forgetWays, WAYS_URL } from "./ways";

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

describe("a playlist that is a file on the phone", () => {
  const M3U = "#EXTM3U\n#EXTINF:-1,Первый\nhttp://a.b/1\n";
  it("comes as text or packed, with its name", async () => {
    expect(await filePayload({ kind: "file", file: "мой.m3u8", name: "", text: M3U })).toMatchObject({ type: "m3u", server: "", name: "", playlistFileName: "мой.m3u8", playlistContent: M3U });
    const long = M3U + "#EXTINF:-1,Канал\nhttp://a.b/2\n".repeat(5000);
    expect((await filePayload({ kind: "file", file: "a.m3u", name: "Дом", gz: toB64u(await packText(long)) }))?.playlistContent).toBe(long);
  });
  it("is refused when it is no playlist", async () => {
    for (const p of [{ kind: "file", text: "<html>" }, { kind: "file", gz: "AAAA" }, { kind: "file" }, { kind: "m3u", text: M3U }] as Array<Record<string, string>>) expect(await filePayload(p)).toBeNull();
  });
  it("reaches the TV sealed in the box of a backup, and opens with this code's key alone", async () => {
    const key = newKey(), box = { sealed: 1, ...(await seal(key, "123456", { kind: "file", file: "a.m3u", name: "", text: M3U })) };
    const answer = vi.spyOn(globalThis, "fetch").mockImplementation(async () => ({ status: 200, json: async () => ({ payload: { kind: "backup", text: JSON.stringify(box) } }) }) as unknown as Response);
    const c = { code: "123456", secret: "s", until: Date.now() / 1000 + 300, key };
    expect(await relayWait(c)).toMatchObject({ playlistContent: M3U });
    expect(await relayWait({ ...c, key: newKey() })).toBe("gone");
    answer.mockRestore();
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

describe("a network that swallows the request (#4419)", () => {
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); store.clear(); forgetWays(); });
  const fresh = { status: 200, json: async () => ({ code: "654321", secret: "s", until: 0 }) };
  /** fetch that never answers the addresses [dead] says. */
  const net = (dead: (u: string) => boolean) => {
    const asked: string[] = [];
    vi.stubGlobal("fetch", (u: string) => { if (u !== WAYS_URL) asked.push(u); return u === WAYS_URL || dead(u) ? new Promise(() => undefined) : Promise.resolve(fresh); });
    return asked;
  };

  it("ends in a failure instead of waiting for ever, also without AbortController", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("AbortController", undefined);
    const asked = net(() => true);
    const got = phoneCode(true).then(() => "code", () => "failed");
    await vi.advanceTimersByTimeAsync(40_000);
    expect(await got).toBe("failed");
    expect(asked.length).toBe(4);
  });
  it("takes the code over plain HTTP, sealed and without the short key", async () => {
    vi.useFakeTimers();
    const asked = net((u) => u.startsWith("https:"));
    const got = phoneCode(true);
    await vi.advanceTimersByTimeAsync(8000);
    const c = await got;
    expect(c).toMatchObject({ code: "654321", plain: true });
    expect(c.key).toHaveLength(43);
    expect(c.typed).toBeUndefined();
    expect(asked).toEqual(["https://nutrokstore.xyz/skmate/tv/pair/new", "http://nutrokstore.xyz/skmate/tv/pair/new"]);
    expect(cachedCode()?.code).toBe("654321"); // kept like any other
  });
  it("asks over plain HTTP beside a silent HTTPS, not after it: the code is there in under four seconds (#5213)", async () => {
    vi.useFakeTimers();
    net((u) => u.startsWith("https:"));
    let got = false;
    void phoneCode(true).then(() => { got = true; });
    await vi.advanceTimersByTimeAsync(3_500);
    expect(got).toBe(true);
  });
  it("gives up on a closed address in about twenty seconds, not half a minute", async () => {
    vi.useFakeTimers();
    net(() => true);
    let said = "";
    void phoneCode(true).catch(() => { said = "failed"; });
    await vi.advanceTimersByTimeAsync(21_000);
    expect(said).toBe("failed");
  });
  it("keeps the sync of two TVs, whose data is not sealed, on HTTPS", async () => {
    vi.useFakeTimers();
    const asked = net(() => true);
    const got = relayCode().catch(() => null);
    await vi.advanceTimersByTimeAsync(40_000);
    await got;
    expect(asked.every((u) => u.startsWith("https:"))).toBe(true);
  });
  it("goes on asking for a code by itself after a failure, sooner than the viewer would press Retry (#5407)", async () => {
    vi.useFakeTimers();
    const at: number[] = [], t0 = Date.now(), missed = vi.fn();
    const got = untilCode(async () => { at.push((Date.now() - t0) / 1000); if (at.length < 5) throw new Error("net"); return "code"; }, () => true, missed);
    await vi.advanceTimersByTimeAsync(30_000);
    expect(await got).toBe("code");
    expect(at).toEqual([0, 2, 6, 14, 22]);
    expect(missed).toHaveBeenCalledTimes(4);
  });
  it("stops asking once the window is closed", async () => {
    vi.useFakeTimers();
    let live = true, n = 0;
    const got = untilCode(async () => { n++; throw new Error("net"); }, () => live, () => undefined);
    await vi.advanceTimersByTimeAsync(1_000);
    live = false;
    await vi.advanceTimersByTimeAsync(60_000);
    expect(await got).toBeNull();
    expect(n).toBe(1);
  });
  it("asks again after a short drop, and gives up after four in a row", async () => {
    vi.useFakeTimers();
    let n = 0;
    const ok = patiently(async () => { if (++n < 3) throw new Error("net"); return n; }, () => true);
    await vi.advanceTimersByTimeAsync(20_000);
    expect(await ok).toBe(3);
    const bad = patiently(async () => { throw new Error("net"); }, () => true).catch(() => "over");
    await vi.advanceTimersByTimeAsync(20_000);
    expect(await bad).toBe("over");
  });
});
