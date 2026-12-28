import { readFileSync } from "node:fs";
import { afterEach, describe, expect, it, vi } from "vitest";

/* The phone's page (public/add/index.html): its own script on a page of stand-ins, and where it sends. */
const script = /<script>([\s\S]*)<\/script>/.exec(readFileSync("apps/tv/public/add/index.html", "utf8"))![1]!;
/** Sealing runs beside the page in real time; the page's own waits run on the test's clock. */
const realPause = ((later) => () => new Promise<void>((ok) => { later(ok, 4); }))(setTimeout);
type El = Record<string, unknown> & { value: string; hidden: boolean; textContent: string; onclick?: () => void };
const LIST = [{ id: "1", base: "nutrokstore.xyz/skmate/tv/pair" }, { id: "2", base: "codes.example/pair" }];

function page(search: string, hash: string, answer: (url: string) => number | "silent" | "refused", list: unknown = LIST) {
  const els = new Map<string, El>();
  const el = (id: string): El => {
    if (!els.has(id)) els.set(id, { value: "", hidden: id === "code" || id === "tkf", textContent: "", classList: { add: () => undefined, remove: () => undefined, toggle: () => undefined }, addEventListener: () => undefined, setAttribute: () => undefined, focus: () => undefined, click: () => undefined, parentNode: { classList: { toggle: () => undefined } } } as unknown as El);
    return els.get(id)!;
  };
  const sent: string[] = [], bodies: Array<{ code: string; payload: { kind: string } }> = [];
  const fetch = (url: string, init?: { body: string }) => {
    if (url === "../ways.json") return list === null ? Promise.reject(new Error("no file")) : Promise.resolve({ json: async () => list });
    sent.push(url); bodies.push(JSON.parse(init!.body) as never);
    const r = answer(url);
    return r === "silent" ? new Promise(() => undefined) : r === "refused" ? Promise.reject(new TypeError("net")) : Promise.resolve({ status: r });
  };
  let done = false;
  const document = { getElementById: el, querySelector: () => ({ addEventListener: () => undefined }), querySelectorAll: () => [], documentElement: {}, body: { classList: { add: () => { done = true; }, remove: () => undefined } } };
  const window = { crypto: globalThis.crypto, TextEncoder };
  new Function("window", "document", "navigator", "location", "fetch", "matchMedia", script)(window, document, { language: "ru", onLine: true }, { search, hash }, fetch, () => ({ matches: true }));
  el("server").value = "http://srv.tv:8080"; el("user").value = "u"; el("pass").value = "p";
  return { el, sent, bodies, get done() { return done; }, send: async (ms = 30_000) => { el("go").onclick!(); for (let i = 0; i < ms / 100; i++) { await vi.advanceTimersByTimeAsync(100); await realPause(); if (done || (el("st").textContent !== "" && el("go").textContent !== "Отправка…")) break; } } };
}
const KEY = `#k=${"A".repeat(43)}`, ONE = "https://nutrokstore.xyz/skmate/tv/pair/send", TWO = "https://codes.example/pair/send";

describe("the phone's page sends to the server of the code", () => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  afterEach(() => vi.clearAllTimers());

  it("that the QR names, and only there, sealed", async () => {
    const p = page("?c=123456&s=2", KEY, () => 200);
    await p.send();
    expect(p.sent).toEqual([TWO]);
    expect(p.bodies[0]).toMatchObject({ code: "123456", payload: { kind: "enc" } });
    expect(p.done).toBe(true);
  });
  it("the first one for a link without a number (an older app on the TV), also when it says no", async () => {
    const p = page("?c=123456", KEY, () => 404);
    await p.send();
    expect(p.sent).toEqual([ONE]);
    expect(p.done).toBe(false);
  });
  it("nowhere for a number it does not know, or an address in its place", async () => {
    for (const s of ["9", "evil.example/pair", "https://evil.example", "2%20"]) {
      const p = page(`?c=123456&s=${s}`, KEY, () => 200);
      await p.send();
      expect(p.sent, s).toEqual([]);
      expect(p.el("st").textContent).toContain("QR");
    }
  });
  it("each in turn for typed digits: 404 on one is not an answer yet", async () => {
    const type = (answer: Parameters<typeof page>[2]) => { const p = page("", "", answer); p.el("code").value = "123456"; p.el("tk").value = "ABCD 2345"; return p; };
    const a = type((u) => (u === ONE ? 404 : 200));
    await a.send();
    expect([a.sent, a.done]).toEqual([[ONE, TWO], true]);
    const b = type((u) => (u === ONE ? "silent" : 200));
    await b.send();
    expect([b.sent, b.done]).toEqual([[ONE, TWO], true]);
    const c = type(() => 404);
    await c.send();
    expect([c.sent, c.done]).toEqual([[ONE, TWO], false]);
    expect(c.el("st").textContent).toContain("код");
  });
  it("the built-in one when the list does not come or is broken", async () => {
    for (const list of [null, {}, [{ id: "1", base: "https://evil.example/x" }]]) {
      const p = page("?c=123456&s=1", KEY, () => 200, list);
      await p.send();
      expect(p.sent).toEqual([ONE]);
    }
  });
});
