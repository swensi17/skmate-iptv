import { describe, expect, it, vi } from "vitest";
import { gzipSync, strToU8 } from "fflate";
import { fetchPlaylist, plainOwn } from "./fetchPlaylist";

const OWN = "https://nutrokstore.xyz/skmate/playlist.m3u8";
const M3U = "#EXTM3U\n#EXTINF:-1,Первый\nhttp://a/1\n";
const slow = (text: string, everyMs: number, silentAfter = Infinity) => {
  const bytes = new TextEncoder().encode(text);
  let i = 0;
  return new Response(new ReadableStream<Uint8Array>({
    async pull(c) {
      if (i >= bytes.length) { c.close(); return; }
      if (i >= silentAfter) { await new Promise(() => undefined); return; }
      await new Promise((r) => setTimeout(r, everyMs));
      c.enqueue(bytes.subarray(i, i += 5));
    },
  }));
};

describe("a playlist kept as gzip", () => {
  const packed = gzipSync(strToU8(M3U));
  it("is unpacked as it comes", async () => {
    expect(await fetchPlaylist("http://a/list", vi.fn(async () => new Response(packed)) as unknown as typeof fetch)).toContain("Первый");
  });
  it("is unpacked where the engine hands the file over whole", async () => {
    const res = { ok: true, status: 200, body: null, arrayBuffer: async () => packed.slice().buffer, text: async () => "?" };
    expect(await fetchPlaylist("http://a/list.m3u.gz", vi.fn(async () => res) as unknown as typeof fetch)).toContain("Первый");
  });
});

describe("a playlist on a slow line (#4692)", () => {
  it("is not given up while it keeps coming, longer than the wait for an answer", async () => {
    const t0 = Date.now();
    expect(await fetchPlaylist("http://x.tv/a.m3u8", (async () => slow(M3U, 25)) as unknown as typeof fetch, 150)).toBe(M3U);
    expect(Date.now() - t0).toBeGreaterThan(150);
  });
  it("is given up when it goes silent", async () => {
    await expect(fetchPlaylist("http://x.tv/a.m3u8", (async () => slow(M3U, 1, 10)) as unknown as typeof fetch, 60)).rejects.toMatchObject({ kind: "timeout" });
  });
  it("from our own server comes over plain HTTP when the secure one says nothing; a provider's never does", async () => {
    const asked: string[] = [];
    const open = vi.fn(async (u: string) => { asked.push(u); return u.startsWith("https:") ? new Promise<Response>(() => undefined) : new Response(M3U); }) as unknown as typeof fetch;
    expect(await fetchPlaylist(OWN, open, 40)).toBe(M3U);
    expect(asked).toEqual([OWN, OWN.replace("https", "http")]);
    expect(plainOwn("https://iptv.example/get.php?username=a&password=b")).toBeNull();
    await expect(fetchPlaylist("https://iptv.example/a.m3u", open, 40)).rejects.toMatchObject({ kind: "timeout" });
    expect(asked).toHaveLength(3);
  });
});
