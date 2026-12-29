import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { phoneCode, phoneLink, relayCode, relaySend, relayWaitRaw } from "./phoneRelay";
import { FIRST_WAY, forgetWays, leaveWay, parseWays, refreshWays, waysNow, WAYS_URL } from "./ways";

const store = new Map<string, string>();
(globalThis as unknown as { localStorage: Pick<Storage, "getItem" | "setItem" | "removeItem"> }).localStorage = {
  getItem: (k) => store.get(k) ?? null, setItem: (k, v) => { store.set(k, v); }, removeItem: (k) => { store.delete(k); },
};
const TWO = [FIRST_WAY, { id: "2", base: "codes.example/pair" }];
type Say = { status: number; body?: unknown } | "silent" | "refused";
/** A network: [say] answers each address (method path), or nothing at all, or refuses at once. */
function net(say: (url: string, body: Record<string, unknown>) => Say, list: unknown = TWO, listUrl = WAYS_URL) {
  const asked: Array<[string, number]> = [], t0 = Date.now();
  vi.stubGlobal("fetch", (url: string, init?: { body?: string }) => {
    if (url === WAYS_URL) return list === "silent" ? new Promise(() => undefined) : Promise.resolve({ ok: list !== 404, status: list === 404 ? 404 : 200, url: listUrl, json: async () => list });
    asked.push([url, Date.now() - t0]);
    const r = say(url, JSON.parse(init?.body ?? "{}") as Record<string, unknown>);
    if (r === "silent") return new Promise(() => undefined);
    return r === "refused" ? Promise.reject(new TypeError("Failed to fetch")) : Promise.resolve({ status: r.status, json: async () => r.body });
  });
  return asked;
}
const code = (c: string): Say => ({ status: 200, body: { code: c, secret: "s", until: 0 } });
const first = (u: string) => u.indexOf("nutrokstore") > 0;

beforeEach(() => { vi.useFakeTimers(); store.clear(); forgetWays(); });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("the list of code servers", () => {
  it("takes good entries only, and nothing from a broken list", () => {
    expect(parseWays([...TWO, null, { id: "2", base: "again.example/p" }, { id: "x y", base: "a.b" }, { id: "3", base: "https://a.b/c" }, { id: "4", base: "a.b/../c" }, { id: "5", base: "user@a.b" }, { id: "6", base: "a.b:8443/p", more: 1 }]))
      .toEqual([...TWO, { id: "6", base: "a.b:8443/p" }]);
    for (const bad of [null, {}, [], "x", [{ id: 1, base: "a.b" }]]) expect(parseWays(bad)).toBeNull();
  });
  it("is the same in the file for skmate.uz, in the app and in the page of the phone", () => {
    expect(JSON.parse(readFileSync("apps/tv/public/ways.json", "utf8"))).toEqual(waysNow(false));
    expect(readFileSync("apps/tv/public/add/index.html", "utf8")).toContain(`var WAYS = [{ id: "${FIRST_WAY.id}", base: "${FIRST_WAY.base}" }];`);
  });
  it("is kept on the TV, and one that came over plain HTTP is not, and serves only what is sealed", async () => {
    net(() => "silent");
    expect(await refreshWays()).toBe(true);
    expect(waysNow(false)).toEqual(TWO);
    forgetWays();
    expect(waysNow(false)).toEqual(TWO); // as after a restart
    store.clear();
    net(() => "silent", TWO, "http://skmate.uz/ways.json");
    await refreshWays();
    expect(waysNow(true)).toEqual(TWO);
    expect(waysNow(false)).toEqual([FIRST_WAY]);
    expect(store.size).toBe(0);
  });
  it("tells whether skmate.uz answers", async () => {
    net(() => "silent", 404);
    expect(await refreshWays()).toBe(true);
    net(() => "silent", { login: "page" }, "https://portal.example/");
    expect(await refreshWays()).toBe(false);
    net(() => "silent", "silent");
    const r = refreshWays();
    await vi.advanceTimersByTimeAsync(7_000);
    expect(await r).toBe(false);
  });
});

describe("a code from several servers (#5426, #5435)", () => {
  it("comes from the second in two seconds when the first is silent, and is waited for there", async () => {
    const asked = net((u, b) => (first(u) ? "silent" : u.endsWith("/new") ? code("222222") : { status: 200, body: { payload: { kind: "x", code: String(b.code) } } }));
    const got = phoneCode(true);
    await vi.advanceTimersByTimeAsync(1_600);
    const c = await got;
    expect(c).toMatchObject({ code: "222222", way: "2", base: "codes.example/pair" });
    expect(phoneLink(c)).toBe(`https://skmate.uz/add/?c=222222&s=2&f=1#k=${c.key}`);
    expect(await relayWaitRaw(c)).toMatchObject({ code: "222222" });
    expect(asked[asked.length - 1]![0]).toBe("https://codes.example/pair/wait");
  });
  it("does not ask the second beside a first that is about to answer, when the list comes meanwhile", async () => {
    const asked = net(() => "silent");
    vi.stubGlobal("fetch", ((plain) => (u: string, i?: { body?: string }) => (first(u) ? (asked.push([u, 0]), new Promise((ok) => { setTimeout(() => ok({ status: 200, json: async () => ({ code: "111111", secret: "s", until: 0 }) }), 900); })) : plain(u, i as never)))(fetch as unknown as (u: string, i?: never) => Promise<unknown>));
    const got = relayCode();
    await vi.advanceTimersByTimeAsync(5_000);
    expect((await got).way).toBe("1");
    expect(asked.map(([u]) => u)).toEqual(["https://nutrokstore.xyz/skmate/tv/pair/new"]);
  });
  it("goes to the one that answered first the next time", async () => {
    net((u) => (first(u) ? "silent" : code("222222")));
    const got = relayCode();
    await vi.advanceTimersByTimeAsync(1_600);
    await got;
    const asked = net((u) => (first(u) ? "silent" : code("333333")));
    expect((await relayCode()).code).toBe("333333");
    expect(asked).toEqual([["https://codes.example/pair/new", 0]]);
  });
  it("asks the next at once when one refuses, and leaves the second alone when the first answers", async () => {
    store.set("skmate.pair.ways", JSON.stringify(TWO));
    net((u) => (first(u) ? "refused" : code("222222")));
    const t0 = Date.now();
    expect((await relayCode()).way).toBe("2");
    expect(Date.now() - t0).toBe(0);
    store.delete("skmate.pair.way");
    const asked = net((u) => code(first(u) ? "111111" : "222222"));
    expect((await relayCode()).code).toBe("111111");
    await vi.advanceTimersByTimeAsync(5_000);
    expect(asked).toHaveLength(1);
  });
  it("fails when all are silent, in no more than half a minute", async () => {
    const asked = net(() => "silent");
    let said = "";
    void phoneCode(true).catch(() => { said = "failed"; });
    await vi.advanceTimersByTimeAsync(26_000);
    expect(said).toBe("failed");
    expect(asked.filter(([u]) => first(u)).length).toBe(4);
    expect(asked.filter(([u]) => !first(u)).length).toBe(4);
  });
  it("leaves a server that gave a code and fell silent, if there is another", async () => {
    expect(leaveWay("1", false)).toBe(false);
    store.set("skmate.pair.ways", JSON.stringify(TWO));
    expect(leaveWay(undefined, false)).toBe(true);
    expect(waysNow(false)[0]!.id).toBe("2");
  });
  it("reads a code kept by an older build as the first server's", async () => {
    const asked = net(() => ({ status: 200, body: {} }));
    const old = { code: "123456", secret: "s", until: Date.now() / 1000 + 300, key: "k" };
    await relayWaitRaw(old);
    expect(asked[0]![0]).toBe("https://nutrokstore.xyz/skmate/tv/pair/wait");
    expect(phoneLink(old)).toBe("https://skmate.uz/add/?c=123456&s=1&f=1#k=k");
  });
});

describe("a send to typed digits (the sync of two TVs)", () => {
  const send = async (one: Say, two: Say) => {
    net((u) => (first(u) ? one : two));
    const r = relaySend("222222", { kind: "pull", code: "111111" });
    await vi.advanceTimersByTimeAsync(40_000);
    return r;
  };
  const ok: Say = { status: 200, body: { ok: true } }, none: Say = { status: 404 };
  it("finds the server that knows them, past one that does not or is silent", async () => {
    expect(await send(none, ok)).toBe("ok");
    expect(await send("silent", ok)).toBe("ok");
    expect(await send(ok, none)).toBe("ok");
  });
  it("says the code is wrong only when every server says so", async () => {
    expect(await send(none, none)).toBe("unknown");
    expect(await send("silent", none)).toBe("bad");
    expect(await send(none, { status: 429 })).toBe("busy");
  });
  it("never goes over plain HTTP", async () => {
    const asked = net(() => "silent");
    void relaySend("222222", { kind: "pull", code: "1" });
    await vi.advanceTimersByTimeAsync(40_000);
    expect(asked.length).toBe(2);
    expect(asked.every(([u]) => u.startsWith("https:"))).toBe(true);
  });
});
