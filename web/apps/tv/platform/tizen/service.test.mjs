// The Samsung package with the service: its config.xml, and the very file the TV runs, started here with a stand-in for
// the TV's `tizen` and asked over real ports, by the app and by those who should hear nothing.
import http from "node:http";
import { createRequire } from "node:module";
import { readFileSync } from "node:fs";
import os from "node:os";
import vm from "node:vm";
import { parse } from "acorn";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { qrConfig, qrService, SERVICE_FILE } from "./qr.mjs";

const read = (p) => readFileSync(new URL(p, import.meta.url), "utf8");
const EX = JSON.parse(read("../lan/examples.json")).examples;
const APP = "a".repeat(43), SERVICE = "s".repeat(43);
const OPEN = { ask: "open", mark: APP, token: EX[0].mark, pin: "123456", pinToken: EX[1].mark, pinKey: EX[1].key };
const code = qrService();
const sleep = (ms) => new Promise((ok) => setTimeout(ok, ms));

describe("the package with the service", () => {
  const plain = read("config.xml"), config = qrConfig(plain);
  it("has the ordinary id, so it installs over the ordinary one", () => {
    for (const re of [/<widget[^>]*\sid="([^"]+)"/, /<tizen:application id="([^"]+)"/, /package="([^"]+)"/]) expect(re.exec(config)[1]).toBe(re.exec(plain)[1]);
  });
  it("asks for Tizen 3, the right to launch and names the file and the id the app launches", () => {
    expect(config).toContain('required_version="3.0"');
    expect(config).toContain('<feature name="http://tizen.org/feature/web.service"/>');
    expect(config).toContain('<tizen:privilege name="http://tizen.org/privilege/application.launch"/>');
    expect(config).toContain('<tizen:service id="SkMateIPTV.Service">');
    expect(config).toContain(`<tizen:content src="${SERVICE_FILE}"/>`);
    expect(config).not.toMatch(/on-boot|auto-restart="true"/);
  });
  it("the ordinary one has neither the service nor what it needs", () => {
    expect(plain).not.toMatch(/tizen:service|web\.service|application\.launch/);
  });
  it("the service is one file in the language of Node 4, without dependencies", () => {
    parse(code, { ecmaVersion: 5 });
    expect([...code.matchAll(/require\("([^"]+)"\)/g)].map((m) => m[1]).filter((n) => !["server", "page"].includes(n)).sort()).toEqual(["http", "http", "os"]);
  });
});

/** The service in the TV: `launch` is what tizen.application.launchAppControl brings it. */
function tv({ from = "SkMateIPTV.SkMate", home = "127.0.0.1" } = {}) {
  let request = null;
  const set = { exits: 0 };
  const tizen = { application: { getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" }, exit: () => { set.exits++; }, getRequestedAppControl: () => request }) } };
  const real = createRequire(import.meta.url), module = { exports: {} };
  const fakeOs = { ...os, networkInterfaces: () => (home ? { wlan0: [{ family: "IPv4", internal: false, address: home }] } : {}) };
  // 127.0.0.1 is no home address: only here the page may use it.
  const src = home === "127.0.0.1" ? code.replace("return x === 10 ||", "return x === 127 || x === 10 ||") : code;
  vm.runInThisContext(`(function (module, exports, require, tizen) {${src}\n})`)(module, module.exports, (n) => (n === "os" ? fakeOs : real(n)), tizen);
  set.launch = (data, who = from, how = "onRequest") => { request = data === null ? null : { callerAppId: who, appControl: { data: [{ key: "skmate-qr", value: [JSON.stringify(data)] }] } }; module.exports[how](); };
  set.stop = () => module.exports.onStop();
  return set;
}
const ask = (port, { method = "POST", path = "/qr", headers = {}, body = OPEN } = {}) => new Promise((ok) => {
  const text = typeof body === "string" ? body : JSON.stringify(body);
  const r = http.request({ host: "127.0.0.1", port, method, path, agent: false, headers: JSON.parse(JSON.stringify({ "Content-Type": "text/plain", "Content-Length": Buffer.byteLength(text), Origin: "null", ...headers })) }, (res) => {
    let t = "";
    res.on("data", (c) => { t += c; });
    res.on("end", () => ok({ status: res.statusCode, headers: res.headers, text: t, json: (() => { try { return JSON.parse(t); } catch { return null; } })() }));
  });
  r.on("error", () => ok({ status: 0 }));
  r.end(method === "GET" ? undefined : text);
});
const freePort = () => new Promise((ok) => { const s = http.createServer().listen(0, "127.0.0.1", () => { const { port } = s.address(); s.close(() => ok(port)); }); });
const opened = async (port, body = OPEN) => { for (let i = 0; i < 40; i++) { const a = await ask(port, { body }); if (a.json && a.json.state.state !== "wait") return a; await sleep(25); } throw new Error("not opened"); };

describe("the service of the Samsung package", () => {
  let port, set;
  beforeEach(async () => { port = await freePort(); set = null; });
  afterEach(() => { set?.stop(); vi.useRealTimers(); });
  const start = async (o) => { set = tv(o); set.launch({ v: 1, port, app: APP, service: SERVICE }); await sleep(30); };

  it("opens the page for the app, hands over the phone's box and closes with the window", async () => {
    await start();
    const a = await opened(port);
    expect(a.json).toMatchObject({ v: 1, mark: SERVICE, state: { state: "open", address: "127.0.0.1" } });
    expect(a.headers["access-control-allow-origin"]).toBe("null");
    const page = a.json.state.port;
    const html = await ask(page, { method: "GET", path: "/", headers: { Origin: undefined } });
    expect(html.status).toBe(200);
    expect(html.text).toContain("LanCrypto");
    expect((await ask(port)).json.state.seen).toBe(true);
    expect((await ask(page, { path: "/send", headers: { Origin: `http://127.0.0.1:${page}`, "X-Skmate-Key": EX[0].mark }, body: EX[0].body })).status).toBe(200);
    expect((await ask(port)).json.state.box).toEqual({ by: "qr", iv: EX[0].body.iv, data: EX[0].body.data });
    expect((await ask(port, { body: { ask: "close", mark: APP } })).status).toBe(200);
    await sleep(600);
    expect((await ask(port)).status).toBe(0);
    expect((await ask(page, { method: "GET", path: "/ping" })).status).toBe(0);
  });
  it("the same question asked again keeps the page, another token opens another", async () => {
    await start();
    const a = await opened(port), b = await ask(port);
    expect(b.json).toEqual(a.json);
    const c = await opened(port, { ...OPEN, token: EX[1].mark });
    expect(c.json.state.state).toBe("open");
    expect((await ask(c.json.state.port, { path: "/send", headers: { Origin: undefined, "X-Skmate-Key": EX[0].mark }, body: EX[0].body })).status).not.toBe(200);
  });
  it("closing the window before a phone came closes the page at once", async () => {
    await start();
    const page = (await opened(port)).json.state.port;
    await ask(port, { body: { ask: "close", mark: APP } });
    await sleep(120);
    expect((await ask(page, { method: "GET", path: "/ping" })).status).toBe(0);
  });

  it("another page or app of the TV hears nothing and changes nothing", async () => {
    await start();
    const page = (await opened(port)).json.state.port;
    const foreign = [
      { body: { ...OPEN, mark: undefined } }, { body: { ...OPEN, mark: "b".repeat(43) } }, { body: { ...OPEN, mark: SERVICE } }, { body: { ...OPEN, mark: APP.slice(1) } },
      { body: { ...OPEN, mark: { length: 43 } } }, { body: { ask: "close" } }, { body: { ask: "close", mark: "" } }, { body: "null" }, { body: "not json" },
      { headers: { Origin: "https://evil.example" } }, { headers: { Origin: `http://127.0.0.1:${port}` } }, // a web page, even with the mark
      { headers: { Host: `evil.example:${port}` } }, { headers: { Host: `localhost:${port}` } }, // a name that leads here
      { method: "GET" }, { method: "OPTIONS", body: "" }, { path: "/" }, { path: `/qr?mark=${APP}` },
      { body: { ...OPEN, more: "x".repeat(2000) } }, { body: { ...OPEN, token: "short" } }, { body: { ...OPEN, ask: "state" } },
    ];
    for (const f of foreign) {
      const a = await ask(port, f);
      expect(a.status, JSON.stringify(f).slice(0, 90)).toBe(403);
      expect(a.text).toBe("");
      expect(a.headers["access-control-allow-origin"]).toBeUndefined();
    }
    expect((await ask(port)).json.state).toMatchObject({ state: "open", port: page });
  });
  it("is not launched by another app, nor by a request without the port and both marks", async () => {
    set = tv();
    const good = { v: 1, port, app: APP, service: SERVICE };
    set.launch(good, "OtherAppID.Main");
    set.launch(good, "SkMateIPTVx.Main");
    set.launch(null);
    for (const bad of [{ ...good, v: 2 }, { ...good, port: 80 }, { ...good, port: "8080x" }, { ...good, app: "" }, { ...good, service: "short" }]) set.launch(bad);
    await sleep(50);
    expect((await ask(port)).status).toBe(0);
    set.launch(good, "SkMateIPTV.SkMate", "onStart");
    set.launch(good); // the same request to both
    await sleep(50);
    expect((await opened(port)).status).toBe(200);
  });
  it("a taken port is left alone, the next launch brings another", async () => {
    const busy = http.createServer((q, s) => s.end("mine"));
    await new Promise((ok) => busy.listen(port, "127.0.0.1", ok));
    await start();
    expect((await ask(port)).text).toBe("mine");
    const next = await freePort();
    set.launch({ v: 1, port: next, app: APP, service: SERVICE });
    await sleep(50);
    expect((await opened(next)).json.state.state).toBe("open");
    await new Promise((ok) => busy.close(ok));
  });
  it("without a home address it says so", async () => {
    await start({ home: "" });
    expect((await opened(port)).json.state).toEqual({ state: "error", why: "no_address" });
  });
  it("an app that fell silent loses the page, and the idle service ends itself", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    const real = (f) => new Promise((ok) => setImmediate(() => setImmediate(() => ok(f?.()))));
    set = tv();
    set.launch({ v: 1, port, app: APP, service: SERVICE });
    for (let i = 0; i < 20; i++) await real();
    let a;
    for (let i = 0; i < 50 && a?.json?.state.state !== "open"; i++) a = await ask(port);
    const page = a.json.state.port;
    vi.advanceTimersByTime(14_000);
    expect((await ask(port)).json.state.state).toBe("open"); // asked: fifteen seconds more
    vi.advanceTimersByTime(14_000);
    expect((await ask(page, { method: "GET", path: "/ping", headers: { Origin: undefined } })).status).toBe(200);
    vi.advanceTimersByTime(1_500);
    expect((await ask(page, { method: "GET", path: "/ping" })).status).toBe(0);
    expect((await ask(port)).status).toBe(0);
    expect(set.exits).toBe(0);
    vi.advanceTimersByTime(60_000);
    expect(set.exits).toBe(1);
  });
});
