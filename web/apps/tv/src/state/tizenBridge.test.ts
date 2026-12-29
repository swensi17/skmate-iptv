import http from "node:http";
import { createRequire } from "node:module";
import os from "node:os";
import { createCipheriv, hkdfSync } from "node:crypto";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { canLan, forgetLan, lanPackage, type LanEvents, type LanPage, openLan } from "./lanPair";
import { tizenBridge } from "./tizenBridge";

// The app's side on Samsung against the very service file of the package (platform/tizen/qr.mjs), over real ports.
const { qrService } = await vi.importActual<{ qrService(): string }>("../../platform/tizen/qr.mjs");
const code = qrService().replace("return x === 10 ||", "return x === 127 || x === 10 ||"); // 127.0.0.1 as a home address, only here
const sleep = (ms: number) => new Promise((ok) => setTimeout(ok, ms));

type Data = { key: string; value: string[] };
interface Asked { id: string; data: Data[] }
const launches: Asked[] = [];
let service: { onRequest(): void; onStop(): void } | null = null;
let request: unknown = null;
/** What the TV does with a launch: null when it starts the service, or the name of its error. */
let refuses: string | null = null, throws = false, silent = false;
/** Launches that go nowhere before one is heard. */
let deaf = 0;

function boot() {
  const module = { exports: {} as { onRequest(): void; onStop(): void } };
  const real = createRequire(import.meta.url);
  const tizen = { application: { getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" }, exit: () => undefined, getRequestedAppControl: () => request }) } };
  const fake = { ...os, networkInterfaces: () => ({ wlan0: [{ family: "IPv4", internal: false, address: "127.0.0.1" }] }) };
  // eslint-disable-next-line no-new-func
  new Function("module", "exports", "require", "tizen", code)(module, module.exports, (n: string) => (n === "os" ? fake : real(n) as unknown), tizen);
  return module.exports;
}
const TV = {
  application: {
    getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" } }),
    launchAppControl(c: { data: Data[] }, id: string, ok: () => void, no: (e: { name: string }) => void) {
      launches.push({ id, data: c.data });
      if (refuses && throws) throw Object.assign(new Error("no"), { name: refuses });
      if (refuses) { const name = refuses; setTimeout(() => no({ name }), 5); return; }
      setTimeout(ok, 5);
      if (silent || deaf-- > 0) return;
      request = { callerAppId: "SkMateIPTV.SkMate", appControl: { data: c.data } };
      service ??= boot();
      service.onRequest();
    },
  },
  ApplicationControl: class { constructor(_o: string, _u: null, _m: null, _c: null, public data: Data[]) {} },
  ApplicationControlData: class { constructor(public key: string, public value: string[]) {} },
};
/** The TV's XMLHttpRequest, as much of it as is used. */
class Xhr {
  timeout = 0; status = 0; responseText = ""; onload?: () => void; onerror?: () => void; ontimeout?: () => void;
  private url = ""; private gone = false; private r?: http.ClientRequest; private headers: Record<string, string> = {};
  open(_m: string, url: string) { this.url = url; }
  setRequestHeader(k: string, v: string) { this.headers[k] = v; }
  send(body: string) {
    this.r = http.request(this.url, { method: "POST", agent: false, headers: { ...this.headers, Origin: "null", "Content-Length": Buffer.byteLength(body) } }, (res) => {
      res.on("data", (c: Buffer) => { this.responseText += c.toString(); });
      res.on("end", () => { this.status = res.statusCode ?? 0; if (!this.gone) { if (res.headers["access-control-allow-origin"] === "null") this.onload?.(); else this.onerror?.(); } });
    });
    this.r.on("error", () => { if (!this.gone) this.onerror?.(); });
    this.r.end(body);
  }
  abort() { this.gone = true; this.r?.destroy(); }
}
function listen() {
  const said: unknown[][] = [];
  const on: LanEvents = { opened: (p) => said.push(["opened", p]), slow: () => said.push(["slow"]), seen: () => said.push(["seen"]), failed: (w) => said.push(["failed", w]), came: (p) => said.push(["came", p]), closed: (w) => said.push(["closed", w]) };
  const stop = openLan(on);
  const until = async (what: string, ms = 8_000) => { for (let t = 0; t < ms; t += 20) { const x = said.find((s) => s[0] === what); if (x) return x[1]; await sleep(20); } throw new Error(`no ${what}: ${JSON.stringify(said)}`); };
  return { said, stop, until };
}
const get = (url: string) => new Promise<number>((ok) => { http.get(url, { agent: false }, (r) => { r.resume(); ok(r.statusCode ?? 0); }).on("error", () => ok(0)); });
const agent = (tizen: string) => vi.stubGlobal("navigator", { userAgent: `Mozilla/5.0 (SMART-TV; LINUX; Tizen ${tizen}) AppleWebKit/537.36` });

beforeEach(() => { forgetLan(); launches.length = 0; service = null; refuses = null; throws = silent = false; deaf = 0; vi.stubGlobal("tizen", TV); vi.stubGlobal("XMLHttpRequest", Xhr); agent("6.0"); });
afterEach(() => { service?.onStop(); vi.useRealTimers(); vi.unstubAllGlobals(); });

describe("the page on a Samsung TV", () => {
  it("the whole way: launched, opened, sealed by the phone, shown by the app, closed", async () => {
    expect(canLan()).toBe(true);
    const a = listen();
    const page = await a.until("opened") as LanPage;
    expect(launches).toHaveLength(1);
    expect(launches[0]!.id).toBe("SkMateIPTV.Service");
    expect(JSON.stringify(launches[0]!.data)).not.toContain(page.url.split("#")[1]!); // the QR's key stays in the app
    const at = page.url.split("#")[0]!, key = page.url.split("#")[1]!;
    expect(await get(at)).toBe(200);
    await a.until("seen");
    const iv = Buffer.alloc(12, 3), c = createCipheriv("aes-256-gcm", Buffer.from(hkdfSync("sha256", Buffer.from(key, "base64url"), "", "skmate-lan-v1", 32)), iv);
    const data = Buffer.concat([c.update(JSON.stringify({ kind: "m3u", url: "http://a.b/c.m3u", name: "n" })), c.final(), c.getAuthTag()]);
    const { lanMark } = await import("./lanCrypto");
    const status = await fetch(`${at}send`, { method: "POST", headers: { "X-Skmate-Key": lanMark(key) }, body: JSON.stringify({ v: 1, iv: iv.toString("base64url"), data: data.toString("base64url") }) }).then((r) => r.status);
    expect(status).toBe(200);
    expect(await a.until("came")).toMatchObject({ type: "m3u", server: "http://a.b/c.m3u" });
    await vi.waitFor(async () => { expect(await get(`${at}ping`)).toBe(0); }, { timeout: 5_000, interval: 100 }); // it closes a moment after its answer
    expect(a.said.map((s) => s[0])).toEqual(["opened", "seen", "came"]);
  }, 15_000);
  it("closing the window closes the page; the next window gets another port and other marks", async () => {
    const a = listen(), one = await a.until("opened") as LanPage;
    a.stop();
    await sleep(200);
    expect(await get(`http://${one.address}/ping`)).toBe(0);
    const b = listen(), two = await b.until("opened") as LanPage;
    expect(two.url.split("#")[1]).not.toBe(one.url.split("#")[1]);
    const [x, y] = launches.map((l) => JSON.parse(l.data[0]!.value[0]!) as { app: string; service: string });
    expect(new Set([x!.app, y!.app, x!.service, y!.service]).size).toBe(4);
    b.stop();
  });
  it("the ordinary package: no such service, or no right to launch it, is known at once and named", async () => {
    for (const [name, now] of [["NotFoundError", false], ["SecurityError", true]] as const) {
      forgetLan(); refuses = name; throws = now;
      const a = listen();
      expect(await a.until("failed", 500)).toBe("absent");
      expect(canLan()).toBe(false);
      expect(lanPackage()).toBeNull(); // only testers have the package with the service so far
      expect(a.said).toHaveLength(1);
    }
  });
  it("a service that failed to start this time is tried again by the next window", async () => {
    refuses = "UnknownError";
    expect(await listen().until("failed", 500)).toBe("later");
    expect(canLan()).toBe(true);
    expect(lanPackage()).toBeNull();
    refuses = null;
    const b = listen();
    await b.until("opened");
    b.stop();
  });
  it("a silent one: the other QR meanwhile, and the launch is repeated with another port", async () => {
    deaf = 1;
    const a = listen();
    const page = await a.until("opened", 9_000) as LanPage;
    expect(a.said.map((s) => s[0])).toEqual(["slow", "opened"]);
    const ports = launches.map((l) => (JSON.parse(l.data[0]!.value[0]!) as { port: number }).port);
    expect(ports).toHaveLength(2);
    expect(await get(`http://${page.address}/ping`)).toBe(200);
    a.stop();
  }, 15_000);
  it("someone else on the port cannot pass for the service", async () => {
    silent = true;
    const a = listen();
    const { port } = JSON.parse(launches[0]!.data[0]!.value[0]!) as { port: number };
    let heard = "";
    const false_ = http.createServer((q, s) => { q.on("data", (c: Buffer) => { heard += c.toString(); }); q.on("end", () => {
      const { mark } = JSON.parse(heard.slice(heard.lastIndexOf("{"))) as { mark: string };
      s.writeHead(200, { "Access-Control-Allow-Origin": "null" });
      s.end(JSON.stringify({ v: 1, mark, state: { state: "open", address: "6.6.6.6", port: 80 } })); // all it has learnt is the app's own mark
    }); });
    await new Promise<void>((ok) => { false_.listen(port, "127.0.0.1", ok); });
    await sleep(1_500);
    expect(heard).not.toBe("");
    expect(a.said).toEqual([]);
    a.stop();
    await new Promise((ok) => false_.close(ok));
  });
  it("a service that died is said to be gone, for the window to open anew", async () => {
    const a = listen();
    await a.until("opened");
    service!.onStop();
    expect(await a.until("closed", 10_000)).toBe("lost");
  }, 15_000);
  it("Tizen 2.4 has no services: nothing is tried and nothing advised", () => {
    agent("2.4.0");
    expect(tizenBridge()).toBeNull();
    expect(canLan()).toBe(false);
    expect(lanPackage()).toBeNull();
  });
});
