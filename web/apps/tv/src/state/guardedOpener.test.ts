import { describe, expect, it } from "vitest";
import { guardedOpener } from "./guideTransport";

const never = <T,>() => new Promise<T>(() => undefined);
const body = (pieces: Array<Uint8Array | null>) => ({ getReader: () => ({ read: () => (pieces.length ? Promise.resolve(pieces[0] === null ? { done: true } : { done: false, value: pieces.shift() }) : never()), cancel: () => Promise.resolve() }) });
const res = (b: unknown) => ({ ok: true, status: 200, body: b }) as unknown as Response;

describe("a guide's download that hangs", () => {
  it("fails when the server does not answer, or stops in the middle", async () => {
    await expect(guardedOpener(() => never(), () => false, 30, 5)("http://a")).rejects.toThrow("no answer");
    const r = await guardedOpener(async () => res(body([new Uint8Array(3)])), () => false, 30, 5)("http://a");
    const reader = r.body!.getReader();
    expect((await reader.read()).value).toHaveLength(3);
    await expect(reader.read()).rejects.toThrow("no answer");
  });
  it("is left at once when another playlist is chosen", async () => {
    let gone = false;
    const job = guardedOpener(() => never(), () => gone, 60_000, 5)("http://a");
    gone = true;
    await expect(job).rejects.toThrow("cancelled");
  });
});
