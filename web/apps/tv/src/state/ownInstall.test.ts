import { describe, expect, it } from "vitest";
import { readBytes, shellFault, turned } from "./ownInstall";
import { stood, type OtaState } from "./otaStore";

const stream = (pieces: number[], everyMs: number, thenSilent = false) => (async () => {
  let i = 0;
  return new Response(new ReadableStream<Uint8Array>({
    async pull(c) {
      if (i >= pieces.length) { if (thenSilent) await new Promise(() => undefined); c.close(); return; }
      await new Promise((r) => setTimeout(r, everyMs));
      c.enqueue(new Uint8Array(pieces[i++] as number));
    },
  }));
}) as unknown as typeof fetch;

describe("the app's own fetch of a build", () => {
  it("waits as long as bytes keep coming, however slowly", async () => {
    const seen: number[] = [];
    const got = await readBytes("x", (n) => seen.push(n), 120, stream([3, 3, 3, 3, 3, 3], 40));
    expect(got.byteLength).toBe(18);
    expect(seen[seen.length - 1]).toBe(18);
  });
  it("gives up a connection that opened and went silent (#4636)", async () => {
    await expect(readBytes("x", () => undefined, 60, stream([16384], 1, true))).rejects.toMatchObject({ fault: "net", message: "no answer" });
    await expect(readBytes("x", () => undefined, 60, (() => new Promise(() => undefined)) as unknown as typeof fetch)).rejects.toMatchObject({ fault: "net" });
  });
  it("goes over the addresses from the one that answered", () => {
    expect(turned(["a", "b", "c"], 1)).toEqual(["b", "c", "a"]);
  });
  it("says why the shell could not", () => {
    const of = (v: string | null) => shellFault({ getItem: () => v })?.fault ?? null;
    expect([of(null), of("QuotaExceededError "), of("start script blob:x"), of("Error check a.js"), of("Error no answer")]).toEqual([null, "space", "start", "check", "net"]);
  });
});

describe("a new build closed by its viewer", () => {
  const s: OtaState = { current: { build: 1, version: "1" }, previous: null, candidate: { build: 2, version: "2" }, tries: 1, bad: [] };
  it("is taken for good, the one before it stays the way back", () => {
    expect(stood(s, 2)).toMatchObject({ current: { build: 2 }, previous: { build: 1 }, candidate: null, tries: 0 });
  });
  it("only when it is the one running", () => { expect(stood(s, 1)).toBe(s); });
});
