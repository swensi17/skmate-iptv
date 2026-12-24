import { describe, expect, it } from "vitest";
import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";

const g = globalThis;
g.__SKMATE_TEST__ = true;
new Function(readFileSync(new URL("./shell.js", import.meta.url), "utf8"))();
const sh = g.__skmateShell;
const blank = { current: null, previous: null, candidate: null, tries: 0, bad: [] };

describe("the TV shell (updates over the air, 2.7.1)", () => {
  it("starts a new candidate twice at most, else the one that held", () => {
    const s = { ...blank, current: { build: 1, version: "2.7.1" }, candidate: { build: 2, version: "2.7.2" } };
    expect(sh.pick(s)).toEqual({ build: s.candidate, trial: true });
    expect(sh.pick({ ...s, tries: 2 })).toEqual({ build: s.current, trial: false });
    expect(sh.pick(blank)).toBeNull();
  });
  it("a candidate that held becomes the one in use, the old one the way back", () => {
    const s = sh.promote({ ...blank, current: { build: 1 }, candidate: { build: 2 } });
    expect(s.current).toEqual({ build: 2 });
    expect(s.previous).toEqual({ build: 1 });
    expect(s.candidate).toBeNull();
  });
  it("a build that failed is never taken again; the one before it runs", () => {
    const s = sh.fail({ ...blank, current: { build: 2 }, previous: { build: 1 } }, 2);
    expect(s.current).toEqual({ build: 1 });
    expect(s.bad).toEqual([2]);
    expect(sh.pick(s)?.build).toEqual({ build: 1 });
  });
  it("a build that ran for weeks is not given up for one failed start", () => {
    let s = sh.strike({ ...blank, current: { build: 2 }, previous: { build: 1 } }, 2);
    expect(s).toMatchObject({ current: { build: 2 }, previous: { build: 1 }, bad: [] });
    expect(sh.pick(s)?.build).toEqual({ build: 2 });
    s = sh.strike(s, 2);
    expect(s).toMatchObject({ current: { build: 1 }, bad: [2] });
  });
  it("a new build whose first start failed has one more, and is given up after it", () => {
    let s = sh.strike({ ...blank, candidate: { build: 2 }, tries: 1 }, 2);
    expect(sh.pick(s)).toEqual({ build: { build: 2 }, trial: true });
    s = sh.strike({ ...s, tries: 2 }, 2);
    expect(s).toMatchObject({ candidate: null, bad: [2] });
    expect(sh.wanted({ build: 3, files: { a: {} }, entry: "a", polyfills: "a" }, s, 1)).toBe(true); // the next release still comes
  });
  it("records the new build also when copies of playlists fill the storage", () => {
    const kept = new Map([["skmate.cache.1", "x".repeat(900)], ["skmate.settings.v1", "own"]]);
    const store = {
      get length() { return kept.size; }, key: (i) => [...kept.keys()][i] ?? null, getItem: (k) => kept.get(k) ?? null,
      removeItem: (k) => { kept.delete(k); },
      setItem: (k, v) => { let n = v.length; kept.forEach((x, y) => { if (y !== k) n += x.length; }); if (n > 1000) throw new Error("QuotaExceededError"); kept.set(k, v); },
    };
    sh.writeState(store, { ...blank, candidate: { build: 7, version: "2.9.17" } });
    expect(sh.readState(store).candidate).toEqual({ build: 7, version: "2.9.17" });
    expect(kept.get("skmate.settings.v1")).toBe("own");
  });
  it("writes only the files not kept yet at the end", () => {
    expect(sh.unkept({ "a.js": 1, "b.js": 2, "@manifest": 3 }, { "a.js": 1 })).toEqual({ "b.js": 2, "@manifest": 3 });
  });
  it("a kept copy that could not be read is fetched again, and given up only after three starts", () => {
    let s = { ...blank, current: { build: 1 }, candidate: { build: 2 } };
    s = sh.miss(s, 2);
    expect(s).toMatchObject({ candidate: null, current: { build: 1 }, bad: [] });
    s = sh.miss({ ...s, candidate: { build: 2 } }, 2);
    expect(s.bad).toEqual([]);
    s = sh.miss({ ...s, candidate: { build: 2 } }, 2);
    expect(s.bad).toEqual([2]);
  });
  it("a candidate closed twice before it held does not block its own update", () => {
    const m = { build: 5, version: "2.7.2", files: { "a.js": {} }, entry: "a.js", polyfills: "p.js" };
    const s = { ...blank, candidate: { build: 5 } };
    expect(sh.wanted(m, s, 4)).toBe(false);
    expect(sh.wanted(m, { ...s, tries: 2 }, 4)).toBe(true);
  });
  it("goes on with a fetch cut off earlier: files already kept are not asked for again", async () => {
    const data = new TextEncoder().encode("two");
    const m = { path: "assets/", files: { "a.js": { size: 3, sha256: "x" }, "b.js": { size: 3, sha256: sh.sha256(data.buffer) } } };
    const asked = [], put = [];
    const was = g.fetch;
    g.fetch = async (u) => { asked.push(u); return { ok: true, arrayBuffer: async () => data.buffer }; };
    try {
      const got = await sh.download(m, "http://x/", async (n) => (n === "a.js" ? new Blob(["one"]) : undefined), async (n) => { put.push(n); });
      expect(Object.keys(got)).toEqual(["a.js", "b.js"]);
    } finally { g.fetch = was; }
    expect(asked).toEqual(["http://x/assets/b.js"]);
    expect(put).toEqual(["b.js"]);
  });
  it("a file is waited for while its bytes come, and given up once they stop (#4636)", async () => {
    const was = g.XMLHttpRequest;
    let ticks = 0;
    g.XMLHttpRequest = class {
      status = 200; response = "all";
      open() {}
      abort() { clearInterval(this.t); }
      send() { let n = 0; this.t = setInterval(() => { if (n++ < ticks) this.onprogress(); else if (ticks > 3) { clearInterval(this.t); this.onload(); } }, 15); }
    };
    try {
      ticks = 8;
      await expect(sh.bytes("u", 60)).resolves.toBe("all"); // 120 ms in all, never silent for 60
      ticks = 1;
      await expect(sh.bytes("u", 60)).rejects.toThrow("no answer");
    } finally { g.XMLHttpRequest = was; }
  });
  it("takes only a newer, whole update meant for this shell", () => {
    const m = { build: 5, version: "2.7.2", files: { "a.js": {} }, entry: "a.js", polyfills: "p.js", minShell: 1 };
    expect(sh.wanted(m, blank, 4)).toBe(true);
    expect(sh.wanted(m, blank, 5)).toBe(false);
    expect(sh.wanted({ ...m, minShell: sh.SHELL + 1 }, blank, 4)).toBe(false);
    expect(sh.wanted(m, { ...blank, bad: [5] }, 4)).toBe(false);
    expect(sh.wanted({ ...m, entry: undefined }, blank, 4)).toBe(false);
    expect(sh.wanted({ ...m, line: "old" }, blank, 4)).toBe(false); // the light line's build, on the full line
  });
  it("gives up on a kept build that never answers, so the package's own build starts", async () => {
    await expect(sh.inTime(new Promise(() => undefined), 20)).rejects.toThrow("did not answer");
    await expect(sh.inTime(Promise.resolve(7), 20)).resolves.toBe(7);
  });
  it("makes room and tries once more when the storage refuses a new build", async () => {
    let dropped = 0, tries = 0;
    const drop = () => { dropped++; return Promise.resolve(); };
    await expect(sh.withRoom(() => Promise.resolve(), drop)).resolves.toBe(false);
    expect(dropped).toBe(0);
    await expect(sh.withRoom(() => (++tries === 1 ? Promise.reject(new Error("quota")) : Promise.resolve()), drop)).resolves.toBe(true);
    expect(dropped).toBe(1);
    await expect(sh.withRoom(() => Promise.reject(new Error("quota")), drop)).rejects.toThrow("quota");
  });
  it("checks files with SHA-256 like any other tool", () => {
    const b = Buffer.from("SkMate".repeat(5000));
    expect(sh.sha256(b.buffer.slice(b.byteOffset, b.byteOffset + b.length))).toBe(createHash("sha256").update(b).digest("hex"));
  });
  it("points a stylesheet's fonts and pictures at the kept copies, never scripts", () => {
    const out = sh.rewrite(`a{src:url(./assets/font-1.woff2)} b{background:url("logo.png")} x="./assets/chunk-legacy.js"`, { "font-1.woff2": "blob:1", "logo.png": "blob:2", "chunk-legacy.js": "blob:3" });
    expect(out).toBe(`a{src:url(blob:1)} b{background:url("blob:2")} x="./assets/chunk-legacy.js"`);
  });
});

describe("one package for every TV (2.7.5)", () => {
  it("an engine without CSS variables is old, as is one forced so for a test", () => {
    const store = (v) => ({ getItem: () => v });
    expect(sh.oldEngine({ CSS: { supports: () => true }, localStorage: store(null) })).toBe(false);
    expect(sh.oldEngine({ CSS: { supports: () => false }, localStorage: store(null) })).toBe(true);
    expect(sh.oldEngine({ localStorage: store(null) })).toBe(true);
    expect(sh.oldEngine({ CSS: { supports: () => true }, localStorage: store("1") })).toBe(true);
  });
});

describe("update.json must carry the author's signature", () => {
  it("opens only what the key signed", async () => {
    const { generateKeyPairSync, sign } = await import("node:crypto");
    const nacl = (await import("tweetnacl")).default;
    const k = generateKeyPairSync("ed25519");
    const pub = k.publicKey.export({ type: "spki", format: "der" }).subarray(-32).toString("base64");
    const payload = JSON.stringify({ build: 9, version: "2.7.9" });
    const sig = sign(null, Buffer.from(payload), k.privateKey).toString("base64");
    expect(sh.opened({ payload, sig }, nacl, pub)).toEqual({ build: 9, version: "2.7.9" });
    expect(sh.opened({ payload: payload.replace("9,", "10,"), sig }, nacl, pub)).toBeNull();
    expect(sh.opened({ payload, sig }, nacl)).toBeNull(); // another key: the author's
    expect(sh.opened({ build: 9 }, nacl, pub)).toBeNull();
  });
});
