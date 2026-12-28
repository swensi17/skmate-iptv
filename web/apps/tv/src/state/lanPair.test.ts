import { readFileSync } from "node:fs";
import { createCipheriv, createHash, hkdfSync } from "node:crypto";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { lanMark, lanOpen, sha256 } from "./lanCrypto";
import { canLan, forgetLan, lanPackage, type LanEvents, openLan } from "./lanPair";

interface Example { key: string; mark: string; json: string; body: { iv: string; data: string } }
const EX = (JSON.parse(readFileSync("apps/tv/platform/lan/examples.json", "utf8")) as { examples: Example[] }).examples;

/** The TV's bus: what was asked of the service, and answers by hand. */
class Bridge {
  static all: Bridge[] = [];
  onservicecallback: ((a: string) => void) | null = null;
  method = ""; params: Record<string, string> = {}; cancelled = false;
  call(uri: string, params: string) { this.method = uri.replace("luna://uz.skmate.iptv.service/", ""); this.params = JSON.parse(params) as Record<string, string>; Bridge.all.push(this); }
  cancel() { this.cancelled = true; }
  say(o: unknown) { this.onservicecallback?.(JSON.stringify(o)); }
}
const asked = () => Bridge.all.map((b) => b.method);
function listen() {
  const said: unknown[][] = [];
  const on: LanEvents = { opened: (p) => said.push(["opened", p]), failed: (w) => said.push(["failed", w]), came: (p) => said.push(["came", p]), closed: (w) => said.push(["closed", w]), slow: () => said.push(["slow"]), seen: () => said.push(["seen"]) };
  const stop = openLan(on, Bridge as never);
  return { said, stop, bus: Bridge.all[0] as Bridge };
}
/** What the phone's page does. */
function box(key: string, payload: unknown) {
  const iv = Buffer.alloc(12, 7), c = createCipheriv("aes-256-gcm", Buffer.from(hkdfSync("sha256", Buffer.from(key, "base64url"), "", "skmate-lan-v1", 32)), iv);
  const data = Buffer.concat([c.update(JSON.stringify(payload), "utf8"), c.final(), c.getAuthTag()]);
  return { iv: iv.toString("base64url"), data: data.toString("base64url") };
}
const OPEN = { returnValue: true, state: "open", v: 1, address: "192.168.1.5", port: 8089 };

beforeEach(() => { vi.useFakeTimers(); Bridge.all = []; forgetLan(); vi.stubGlobal("PalmServiceBridge", Bridge); });
afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("the home network's boxes", () => {
  it("open as in the examples shared with Android, and only with their key", () => {
    for (const x of EX) {
      expect(lanMark(x.key)).toBe(x.mark);
      expect(lanOpen(x.key, x.body.iv, x.body.data)).toEqual(JSON.parse(x.json));
    }
    expect(lanOpen(EX[1]!.key, EX[0]!.body.iv, EX[0]!.body.data)).toBeNull();
    expect(lanOpen(EX[0]!.key, EX[0]!.body.iv, `A${EX[0]!.body.data.slice(1)}`)).toBeNull();
    for (const n of [0, 55, 56, 64, 1000]) expect(Buffer.from(sha256(new Uint8Array(n).fill(65))).toString("hex")).toBe(createHash("sha256").update("A".repeat(n)).digest("hex"));
  });
});

describe("the page on an LG TV", () => {
  it("shows the address with the key after the #, and gives the service the key's mark alone", () => {
    const { said, bus, stop } = listen();
    expect(bus.method).toBe("open");
    bus.say(OPEN);
    const page = said[0]![1] as { url: string; pin: string; address: string };
    const key = page.url.split("#")[1]!;
    expect(page.url).toBe(`http://192.168.1.5:8089/#${key}`);
    expect(key).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(page.pin).toMatch(/^\d{6}$/);
    expect(JSON.stringify(bus.params)).not.toContain(key);
    expect(bus.params.token).toBe(lanMark(key));
    stop();
  });
  it("hands over the playlist, sealed with the QR's key or the PIN's", () => {
    const a = listen();
    a.bus.say(OPEN);
    const key = (a.said[0]![1] as { url: string }).url.split("#")[1]!;
    a.bus.say({ state: "seen" });
    a.bus.say({ state: "box", by: "qr", ...box(key, { kind: "m3u", url: "http://a.b/c.m3u", name: "n" }) });
    expect(a.said.splice(1, 1)).toEqual([["seen"]]);
    expect(a.said[1]).toMatchObject(["came", { type: "m3u", server: "http://a.b/c.m3u" }]);
    expect(a.bus.cancelled).toBe(true);
    a.bus.say({ state: "closed", why: "used" });
    expect(a.said).toHaveLength(2);
    Bridge.all = [];
    const b = listen();
    b.bus.say(OPEN);
    b.bus.say({ state: "box", by: "pin", ...box(b.bus.params.pinKey!, { kind: "xtream", server: "http://a.b", user: "u", password: "p" }) });
    expect(b.said[1]).toMatchObject(["came", { type: "xtream", user: "u", pass: "p" }]);
  });
  it("adds nothing that is sealed with another key or is no playlist", () => {
    for (const [payload, own] of [[{ kind: "m3u", url: "http://a.b/c" }, false], [{ kind: "m3u", url: "javascript:alert(1)" }, true], [{ kind: "backup" }, true]] as const) {
      Bridge.all = [];
      const a = listen();
      a.bus.say(OPEN);
      a.bus.say({ state: "box", by: "qr", ...box(own ? (a.said[0]![1] as { url: string }).url.split("#")[1]! : EX[0]!.key, payload) });
      expect(a.said[1]).toEqual(["came", null]);
    }
  });
  it("an older package without the service: the internet's way at once, and the service is not asked again", () => {
    expect(canLan()).toBe(true);
    const { said, bus } = listen();
    bus.say({ returnValue: false, errorCode: -1, errorText: "Service does not exist: uz.skmate.iptv.service." });
    expect(said).toEqual([["failed", "absent"]]);
    expect(canLan()).toBe(false);
  });
  it("names the package to install only once the TV has said that this one has no service", () => {
    expect(lanPackage()).toBeNull();
    listen().bus.say({ returnValue: false, errorCode: -1, errorText: "Service does not exist: uz.skmate.iptv.service." });
    expect(lanPackage()).toBe("SkMate-IPTV-webos");
  });
  it("a silent service is only slow: the other QR is asked for, and an answer that comes later still opens the page", () => {
    const { said, bus, stop } = listen();
    vi.advanceTimersByTime(3_900);
    expect(said).toEqual([]);
    vi.advanceTimersByTime(8_000);
    expect(said).toEqual([["slow"]]);
    bus.say(OPEN);
    expect(said[1]![0]).toBe("opened");
    vi.advanceTimersByTime(30_000);
    expect(said).toHaveLength(2);
    stop();
  });
  it("one that never answers is let go after a while and tried again by the next window", () => {
    const { said, bus } = listen();
    vi.advanceTimersByTime(20_100);
    expect(said).toEqual([["slow"], ["failed", "later"]]);
    expect(bus.cancelled).toBe(true);
    expect(canLan()).toBe(true);
    expect(lanPackage()).toBeNull();
    Bridge.all = [];
    const next = listen();
    next.bus.say(OPEN);
    expect(next.said[0]![0]).toBe("opened");
    next.stop();
  });
  it("a quick service is never called slow", () => {
    const { said, bus, stop } = listen();
    bus.say(OPEN);
    vi.advanceTimersByTime(10_000);
    expect(said.map((x) => x[0])).toEqual(["opened"]);
    stop();
  });
  it("any other refusal is of this time alone", () => {
    for (const errorText of ["Message status unknown.", "no_page", undefined]) {
      Bridge.all = [];
      const { said, bus } = listen();
      bus.say({ returnValue: false, errorCode: -1, errorText });
      expect(said).toEqual([["failed", "later"]]);
      expect(canLan()).toBe(true);
    }
  });
  it("no home address: the internet's way now, the home one may be tried again", () => {
    const { said, bus } = listen();
    bus.say({ returnValue: false, errorCode: 1, errorText: "no_address" });
    expect(said).toEqual([["failed", "network"]]);
    expect(canLan()).toBe(true);
  });
  it("keeps the page open while it is on the screen and closes it with the window", () => {
    const { said, bus, stop } = listen();
    bus.say(OPEN);
    vi.advanceTimersByTime(31_000);
    expect(asked()).toEqual(["open", "alive", "alive"]);
    stop();
    expect(asked().slice(-1)).toEqual(["close"]);
    expect(bus.cancelled).toBe(true);
    vi.advanceTimersByTime(60_000);
    expect(asked()).toHaveLength(4);
    expect(said).toHaveLength(1);
  });
  it("is not there in a browser", () => {
    vi.unstubAllGlobals();
    expect(canLan()).toBe(false);
  });
});
