import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { installBuild, InstallError, readBytes } from "./ownInstall";

/** The longest a viewer may look at one percent. */
const STALL_MS = 180_000;
const BUILD = 4_000_000_000_000;
const FILES = { "a.js": { size: 10, sha256: "a" }, "b.js": { size: 990, sha256: "b" } };
const buf = (n: number) => new Uint8Array(n).buffer;

/** The shell's store on a TV: every write is kept, or ([mute]) says nothing at all, as on a full disk. */
function store() {
  const x = { mute: false, kept: new Map<string, unknown>(), opened: 0, closed: 0 };
  const db = {
    close: () => { x.closed++; },
    transaction: () => {
      const tx: Record<string, unknown> = { abort: () => undefined, error: null };
      const end = (result: unknown) => { const r = { result }; if (!x.mute) void Promise.resolve().then(() => (tx.oncomplete as () => void)()); return r; };
      tx.objectStore = () => ({ get: (k: string) => end(x.kept.get(k)), put: (b: unknown, k: string) => { if (!x.mute) x.kept.set(k, b); return end(k); } });
      return tx;
    },
  };
  const open = () => { x.opened++; const r: Record<string, unknown> = { result: db }; void Promise.resolve().then(() => (r.onsuccess as () => void)()); return r; };
  return { x, open };
}

describe("an update that cannot go on (#6631, webOS 4.10)", () => {
  let s: ReturnType<typeof store>;
  let file: (name: string) => Promise<ArrayBuffer>;
  const data = new Map<string, string>();
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "Date"] });
    s = store(); data.clear();
    file = (n) => Promise.resolve(buf(FILES[n as keyof typeof FILES].size));
    vi.stubGlobal("indexedDB", { open: s.open });
    vi.stubGlobal("localStorage", { getItem: (k: string) => data.get(k) ?? null, setItem: (k: string, v: string) => { data.set(k, v); }, removeItem: (k: string) => { data.delete(k); } });
    vi.stubGlobal("window", { nacl: {}, __skmateShell: { SHELL: 1, opened: (o: { payload: string }) => JSON.parse(o.payload) as unknown, sha256: (b: ArrayBuffer) => (b.byteLength === 10 ? "a" : "b") } });
    const signed = JSON.stringify({ payload: JSON.stringify({ version: "9.9.9", build: BUILD, path: "assets/", files: FILES }) });
    vi.stubGlobal("fetch", (url: string) => Promise.resolve({ ok: true, body: null, arrayBuffer: () => (/update\.json/.test(url) ? Promise.resolve(new TextEncoder().encode(signed).buffer) : file((url.split("?")[0] as string).split("/").pop() as string)) }));
  });
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });
  const go = () => { const shares: number[] = [], x: { end: number | InstallError | null } = { end: null }; void installBuild(BUILD, (n) => shares.push(n)).then((b) => { x.end = b; }, (e: InstallError) => { x.end = e; }); return { shares, x }; };

  it("a store that says nothing ends in an error, and the next try installs", async () => {
    s.x.mute = true;
    const first = go();
    await vi.advanceTimersByTimeAsync(STALL_MS);
    expect(first.x.end).toMatchObject({ fault: "slow", message: "StoreSilent store silent" });
    s.x.mute = false;
    const second = go();
    await vi.advanceTimersByTimeAsync(1_000);
    expect(second.x.end).toBe(BUILD);
    expect(JSON.parse(data.get("skmate.ota.v1") as string)).toMatchObject({ candidate: { build: BUILD } });
  });
  it("the percent only grows, also over the second look", async () => {
    const { shares, x } = go();
    await vi.advanceTimersByTimeAsync(1_000);
    expect(x.end).toBe(BUILD);
    expect(shares).toEqual(shares.slice().sort((a, b) => a - b));
  });
  it("a file that never comes from any address is given up in minutes, and can be asked for again", async () => {
    file = (n) => (n === "b.js" ? new Promise(() => undefined) : Promise.resolve(buf(10)));
    const first = go();
    await vi.advanceTimersByTimeAsync(STALL_MS + 1_000);
    expect(first.shares).toEqual([0.01]);
    expect(first.x.end).toMatchObject({ fault: "net" });
    file = (n) => Promise.resolve(buf(FILES[n as keyof typeof FILES].size));
    const second = go();
    await vi.advanceTimersByTimeAsync(1_000);
    expect(second.x.end).toBe(BUILD);
  });
  it("an engine with no AbortController lets a silent connection go (Chrome 53)", async () => {
    let aborted = 0;
    vi.stubGlobal("AbortController", undefined);
    vi.stubGlobal("XMLHttpRequest", class { open() { /* */ } send() { /* silent */ } abort() { aborted++; } });
    let why: unknown = null;
    void readBytes("http://x/a.js", () => undefined, 20_000).catch((e: unknown) => { why = e; });
    await vi.advanceTimersByTimeAsync(20_000);
    expect(why).toMatchObject({ fault: "net", message: "no answer" });
    expect(aborted).toBe(1);
  });
});
