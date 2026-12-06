import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { guideOpener, playlistOpener, resolveEnd } from "./guideTransport";

const ok = (u: string) => ({ ok: true, url: u, status: 200, json: async () => ({ url: "http://cdn.example/guide.xml.gz" }) }) as unknown as Response;

beforeEach(() => vi.stubEnv("DEV", false)); // a packaged TV app has no dev proxy
afterEach(() => { vi.unstubAllGlobals(); vi.unstubAllEnvs(); });

describe("a guide address that is only a signpost", () => {
  it("is asked where it ends after the browser refuses it, and read there", async () => {
    const asked: string[] = [];
    vi.stubGlobal("fetch", vi.fn(async (u: string) => {
      asked.push(u);
      if (u === "https://sign.example/guide-a.xml.gz") throw new TypeError("Failed to fetch");
      if (u.endsWith("/tv/resolve")) return ok(u);
      return { ok: true, url: u, status: 200 } as unknown as Response;
    }));
    const res = await guideOpener("")("https://sign.example/guide-a.xml.gz");
    expect(res.url).toBe("http://cdn.example/guide.xml.gz");
    expect(asked).toEqual(["https://sign.example/guide-a.xml.gz", "https://nutrokstore.xyz/skmate/tv/resolve", "http://cdn.example/guide.xml.gz"]);
    asked.length = 0;
    await guideOpener("")("https://sign.example/guide-a.xml.gz"); // the end is remembered: no second question
    expect(asked).toEqual(["http://cdn.example/guide.xml.gz"]);
  });

  it("keeps the first failure when the server knows no other end", async () => {
    vi.stubGlobal("fetch", vi.fn(async (u: string) => {
      if (u.endsWith("/tv/resolve")) return { ok: false, status: 400 } as unknown as Response;
      throw new TypeError("Failed to fetch");
    }));
    await expect(guideOpener("")("https://sign.example/guide-b.xml.gz")).rejects.toThrow("Failed to fetch");
  });

  it("never sends an address with a login in it, nor a playlist address", async () => {
    const f = vi.fn(async () => { throw new TypeError("Failed to fetch"); });
    vi.stubGlobal("fetch", f);
    expect(await resolveEnd("http://user:pass@host.example/guide.xml.gz")).toBeNull();
    expect(await resolveEnd("https://host.example/guide.xml.gz?token=abc")).toBeNull();
    expect(await resolveEnd("https://host.example/guide.xml.gz?username=a&password=b")).toBeNull();
    await expect(playlistOpener()("https://sign.example/list.m3u?token=abc")).rejects.toThrow("Failed to fetch");
    expect(f.mock.calls.map((c) => (c as unknown[])[0])).toEqual(["https://sign.example/list.m3u?token=abc"]);
  });

  it("takes only a web address from the server's answer", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => ({ ok: true, status: 200, json: async () => ({ url: "file:///etc/passwd" }) }) as unknown as Response));
    expect(await resolveEnd("https://sign.example/guide-d.xml.gz")).toBeNull();
  });

  it("does not ask after an abort", async () => {
    const f = vi.fn(async () => { throw new TypeError("aborted"); });
    vi.stubGlobal("fetch", f);
    const ctl = new AbortController();
    ctl.abort();
    await expect(guideOpener("")("https://sign.example/guide-c.xml.gz", { signal: ctl.signal })).rejects.toThrow();
    expect(f).toHaveBeenCalledTimes(1);
  });
});
