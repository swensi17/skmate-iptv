import { beforeAll, describe, expect, it } from "vitest";
import { readGuide } from "./stream";

const xml = `<?xml version="1.0"?><tv>${Array.from({ length: 4000 }, (_, i) => `<channel id="c${i}"><display-name>Канал ${i}</display-name></channel>`).join("")}</tv>`;
/** A response that arrives in pieces of [size] bytes, as from the network. */
const piecemeal = (bytes: Uint8Array, size: number): Response => new Response(new ReadableStream<Uint8Array>({
  start(c) { for (let i = 0; i < bytes.length; i += size) c.enqueue(bytes.subarray(i, i + size)); c.close(); },
}));
const read = async (res: Response) => { let s = ""; await readGuide(res, (t) => { s += t; }); return s; };

/** [text] gzipped by the engine's own packer. */
const gzip = async (text: string): Promise<Uint8Array> => new Uint8Array(await new Response(new Blob([text]).stream().pipeThrough(new CompressionStream("gzip"))).arrayBuffer());

describe("a guide read from the network", () => {
  let packed = new Uint8Array(0);
  beforeAll(async () => { packed = await gzip(xml); });
  it("unpacks gzip with the engine's own unpacker, the same text", async () => {
    expect(typeof (globalThis as { DecompressionStream?: unknown }).DecompressionStream).toBe("function");
    expect(await read(piecemeal(packed, 7_000))).toBe(xml);
  });
  it("unpacks it in script where the engine has none", async () => {
    const g = globalThis as { DecompressionStream?: unknown };
    const native = g.DecompressionStream;
    g.DecompressionStream = undefined;
    try { expect(await read(piecemeal(packed, 7_000))).toBe(xml); } finally { g.DecompressionStream = native; }
  });
  it("reads a plain file as it is", async () => {
    expect(await read(piecemeal(new TextEncoder().encode(xml), 5_000))).toBe(xml);
  });
});
