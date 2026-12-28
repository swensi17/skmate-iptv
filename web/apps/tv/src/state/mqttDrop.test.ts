import { readFileSync } from "node:fs";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { dropAnswer, dropTopic, mqtt, mqttReader, openDrop } from "./mqttDrop";
import { newKey, seal } from "./pairCrypto";
import { brokersNow, forgetWays, parseBrokers, parseWays, refreshWays } from "./ways";

/* A broker of its own: both halves, the TV's and the phone page's script, speak MQTT to it. */
const text = (b: Uint8Array) => Buffer.from(b).toString("latin1");
interface Net { up: string[]; seen: Array<{ at: string; topic: string; text: string }>; lines: Line[]; cut: number }
let net: Net;
class Line {
  onopen: (() => void) | null = null; onmessage: ((e: { data: ArrayBuffer }) => void) | null = null; onclose: (() => void) | null = null; onerror: (() => void) | null = null;
  binaryType = ""; at: string; topics: string[] = []; open = false;
  private read = mqttReader((head, body) => this.packet(head, body));
  constructor(url: string, readonly protocol: string) {
    this.at = url.replace("wss://", "");
    net.lines.push(this);
    setTimeout(() => { if (net.up.indexOf(this.at) < 0) { this.onclose?.(); return; } this.open = true; this.onopen?.(); }, 5);
  }
  send(b: Uint8Array) { if (!this.open) throw new Error("not open"); expect(this.read(new Uint8Array(b))).toBe(true); }
  close() { this.open = false; }
  /** In pieces of [net.cut] bytes: frames need not end where packets do. */
  say(b: Uint8Array) { for (let i = 0; i < b.length; i += net.cut) { const part = b.slice(i, i + net.cut); setTimeout(() => { if (this.open) this.onmessage?.({ data: part.buffer as ArrayBuffer }); }, 1); } }
  private packet(head: number, body: Uint8Array) {
    const size = ((body[2 - 2] as number) << 8) | (body[1] as number);
    if (head >> 4 === 1) this.say(new Uint8Array([0x20, 2, 0, 0]));
    else if (head >> 4 === 8) { const n = ((body[2] as number) << 8) | (body[3] as number); this.topics.push(text(body.subarray(4, 4 + n))); this.say(new Uint8Array([0x90, 3, body[0] as number, body[1] as number, 0])); }
    else if (head >> 4 === 3) {
      const topic = text(body.subarray(2, 2 + size)), t = text(body.subarray(2 + size));
      expect(head & 1).toBe(0); // never kept by the broker
      net.seen.push({ at: this.at, topic, text: t });
      deliver(this.at, topic, t);
    }
  }
}
function deliver(at: string, topic: string, t: string) { net.lines.filter((l) => l.open && l.at === at && l.topics.indexOf(topic) >= 0).forEach((l) => l.say(mqtt.publish(topic, t))); }
const ONE = "one.example:8884/mqtt", TWO = "two.example:443/mqtt";
const LIST = [{ id: "1", base: "nutrokstore.xyz/skmate/tv/pair" }, { id: "m1", mqtt: ONE }, { id: "m2", mqtt: TWO }];
const wait = (ms: number) => new Promise((ok) => { setTimeout(ok, ms); });

/** The phone's page with the link of the QR; [code]: what the code's server answers. */
const script = /<script>([\s\S]*)<\/script>/.exec(readFileSync("apps/tv/public/add/index.html", "utf8"))![1]!;
function phone(search: string, key: string, code: number | "refused", list: unknown = LIST) {
  type El = Record<string, unknown> & { value: string; hidden: boolean; textContent: string; disabled?: boolean; onclick?: () => void };
  const els = new Map<string, El>();
  const el = (id: string): El => {
    if (!els.has(id)) els.set(id, { value: "", hidden: id === "code" || id === "tkf", textContent: "", classList: { add: () => undefined, remove: () => undefined, toggle: () => undefined }, addEventListener: () => undefined, setAttribute: () => undefined, focus: () => undefined, click: () => undefined, parentNode: { classList: { toggle: () => undefined } } } as unknown as El);
    return els.get(id)!;
  };
  const sent: string[] = [];
  const fetch = (url: string) => {
    if (url === "../ways.json") return Promise.resolve({ json: async () => list });
    sent.push(url);
    return code === "refused" ? Promise.reject(new TypeError("net")) : Promise.resolve({ status: code });
  };
  let done = false;
  const document = { getElementById: el, querySelector: () => el("main"), querySelectorAll: () => [], documentElement: {}, body: { classList: { add: () => { done = true; }, remove: () => undefined } } };
  new Function("window", "document", "navigator", "location", "fetch", "matchMedia", "WebSocket", script)({ crypto: globalThis.crypto, TextEncoder, WebSocket: Line }, document, { language: "ru", onLine: true }, { search, hash: `#k=${key}` }, fetch, () => ({ matches: true }), Line);
  el("server").value = "http://srv.tv:8080"; el("user").value = "u"; el("pass").value = "secret-word";
  return { el, sent, get done() { return done; }, async send(ms: number) { el("go").onclick!(); for (let i = 0; i < ms / 20 && !done && el("st").textContent === ""; i++) await wait(20); } };
}
function tv(key: string, brokers = [ONE, TWO]) {
  const came: Array<{ server: string; pass: string }> = [];
  let ready = 0;
  const stop = openDrop(key, { ready: () => { ready++; }, came: (p) => came.push(p) }, async () => brokers);
  return { came, stop, get ready() { return ready; } };
}

beforeEach(() => { net = { up: [ONE, TWO], seen: [], lines: [], cut: 1000 }; vi.stubGlobal("WebSocket", Line); });
afterEach(() => { vi.unstubAllGlobals(); });

describe("a playlist through the open brokers", () => {
  it("comes when the code's server is closed to the phone, sealed, and the TV's own word ends it", async () => {
    const key = newKey(), t = tv(key), p = phone("?c=123456&s=1", key, "refused");
    net.cut = 3;
    await p.send(8_000);
    expect(p.done).toBe(true);
    expect(t.came).toMatchObject([{ server: "http://srv.tv:8080", pass: "secret-word" }]);
    expect(net.seen.filter((x) => x.topic === dropTopic(key)).length).toBeGreaterThan(0);
    for (const x of net.seen) { expect(x.topic.replace(/\/r$/, "")).toBe(dropTopic(key)); expect(x.text + x.topic).not.toMatch(/secret-word|srv\.tv/); expect(x.text + x.topic).not.toContain(key); }
    await wait(50);
    expect(net.lines.every((l) => !l.open)).toBe(true);
  }, 15_000);
  it("comes with a QR that has no code at all", async () => {
    const key = newKey(), t = tv(key), p = phone("?s=0", key, 200);
    expect(p.el("code").hidden).toBe(true);
    await p.send(3_000);
    expect([p.done, t.came.length, p.sent]).toEqual([true, 1, []]);
  });
  it("comes through the second broker when the first is closed", async () => {
    net.up = [TWO];
    const key = newKey(), t = tv(key), p = phone("?s=0", key, 200);
    await p.send(6_000);
    t.stop();
    expect([p.done, t.came.length]).toEqual([true, 1]);
  }, 10_000);
  it("is not sent there when the code's server answers", async () => {
    const key = newKey();
    for (const code of [200, 404]) await phone("?c=123456&s=1", key, code).send(300);
    expect(net.seen).toEqual([]);
  });
  it("is not called sent when no TV took it", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "setInterval", "clearInterval"] });
    const p = phone("?s=0", newKey(), 200);
    p.el("go").onclick!();
    // The keys are derived off the main thread: the page's clock may run only while real time passes for them too.
    for (const end = performance.now() + 8_000; performance.now() < end && p.el("st").textContent === "";) { await vi.advanceTimersByTimeAsync(50); await new Promise((ok) => setImmediate(ok)); }
    vi.useRealTimers();
    expect(p.done).toBe(false);
    expect(p.el("st").textContent).toContain("Телефон не смог связаться");
  }, 15_000);
  it("other people's noise in the mailbox changes nothing", async () => {
    const key = newKey(), t = tv(key), topic = dropTopic(key);
    await wait(60);
    expect(t.ready).toBe(2);
    const foreign = await seal(newKey(), topic, { kind: "m3u", url: "http://evil.example/x" }), wrong = await seal(key, "another", { kind: "m3u", url: "http://evil.example/x" }), bad = await seal(key, topic, { kind: "m3u", url: "javascript:1" });
    for (const s of ["", "{", '{"v":1}', JSON.stringify({ v: 1, ...foreign }), JSON.stringify({ v: 1, ...wrong }), JSON.stringify({ v: 1, ...bad })]) deliver(ONE, topic, s);
    await wait(60);
    expect(t.came).toEqual([]);
    const own = await seal(key, topic, { kind: "m3u", url: "http://good.example/x" });
    deliver(ONE, topic, JSON.stringify({ v: 1, ...own })); deliver(TWO, topic, JSON.stringify({ v: 1, ...own }));
    await wait(60);
    expect(t.came).toHaveLength(1);
    expect(net.seen.slice(-1)[0]).toMatchObject({ topic: `${topic}/r`, text: dropAnswer(key) });
  });
  it("ends with the window", async () => {
    const t = tv(newKey());
    await wait(40);
    t.stop();
    expect(net.lines.every((l) => !l.open)).toBe(true);
  });
  it("without a broker in the list nothing of this runs, on either side", async () => {
    const key = newKey(), t = tv(key, []), p = phone("?c=123456&s=1", key, "refused", LIST.slice(0, 1));
    await p.send(3_000);
    expect([p.done, t.ready, net.lines.length]).toEqual([false, 0, 0]);
    expect(p.el("st").textContent).toContain("Телефон не смог связаться");
  });
});

describe("the brokers in the site's list", () => {
  it("are none now, and no foreign one is built in anywhere", () => {
    expect(readFileSync("apps/tv/public/ways.json", "utf8").replace(/\s/g, "")).toBe('[{"id":"1","base":"nutrokstore.xyz/skmate/tv/pair"}]');
    for (const f of ["public/add/index.html", "src/state/mqttDrop.ts", "src/state/ways.ts"]) expect(readFileSync(`apps/tv/${f}`, "utf8"), f).not.toMatch(/ntfy\.sh\/|hivemq\.com|emqx\.io/i);
  });
  it("are read beside the servers and kept from a list that came over HTTPS", async () => {
    expect(parseBrokers([...LIST, null, { id: "x", mqtt: "wss://a.example" }, { id: "y", mqtt: 5 }])).toEqual([ONE, TWO]);
    expect(parseWays(LIST)).toEqual([LIST[0]]);
    const store = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: () => undefined });
    const from = async (url: string, list: unknown) => { forgetWays(); vi.stubGlobal("fetch", async () => ({ ok: true, url, json: async () => list })); await refreshWays(); return brokersNow(); };
    expect(await from("http://skmate.uz/ways.json", LIST)).toEqual([]);
    expect(await from("https://skmate.uz/ways.json", LIST)).toEqual([ONE, TWO]);
    expect(await from("https://skmate.uz/ways.json", LIST.slice(0, 1))).toEqual([]);
  });
});
