import { beforeEach, describe, expect, it, vi } from "vitest";
import { noteAnswer, restingOpener, restUntil, retryAfterMs } from "./guideRest";

const H = 3_600_000;
const url = "https://epg.example/files/one.xml.gz?token=secret";

beforeEach(() => {
  const kept = new Map<string, string>();
  vi.stubGlobal("localStorage", { getItem: (k: string) => kept.get(k) ?? null, setItem: (k: string, v: string) => void kept.set(k, v), removeItem: (k: string) => void kept.delete(k) });
});

describe("a guide's server that asks to wait", () => {
  it("reads Retry-After as seconds and as a date", () => {
    const now = Date.UTC(2026, 11, 23, 10);
    expect(retryAfterMs("120", now)).toBe(120_000);
    expect(retryAfterMs("Wed, 23 Dec 2026 11:00:00 GMT", now)).toBe(H);
    expect(retryAfterMs(null, now)).toBe(0);
    expect(retryAfterMs("soon", now)).toBe(0);
  });

  it("is not asked again until the wait is over, and longer after each refusal; an answer ends it", () => {
    noteAnswer(url, 429, null, 1000);
    expect(restUntil(url, 1000)).toBe(1000 + H);
    expect(restUntil("https://epg.example/files/two.xml.gz", 1000)).toBe(0);
    expect(restUntil(url, 1000 + H)).toBe(0);
    noteAnswer(url, 429, null, 1000 + H);
    expect(restUntil(url, 1000 + H)).toBe(1000 + 4 * H);
    noteAnswer(url, 429, "60", 5 * H);
    expect(restUntil(url, 5 * H)).toBe(5 * H + 60_000);
    noteAnswer(url, 200, null, 6 * H);
    noteAnswer(url, 429, null, 7 * H);
    expect(restUntil(url, 7 * H)).toBe(8 * H);
  });

  it("a wait of days, or one written by a clock that ran ahead, does not lock the guide out", () => {
    noteAnswer(url, 429, String(30 * 24 * 3600), 1000);
    expect(restUntil(url, 1000)).toBe(1000 + 24 * H);
    noteAnswer(url, 429, null, 900 * H);
    expect(restUntil(url, 1000)).toBe(0);
  });

  it("its other files are not asked for in the same go, by hand either", async () => {
    const open = vi.fn(async () => new Response("", { status: 429 }));
    const go = restingOpener(open, true);
    await go(url);
    await expect(go("https://epg.example/files/two.xml.gz")).rejects.toThrow("HTTP 429");
    expect(open).toHaveBeenCalledTimes(1);
  });

  it("the opener leaves it alone, except by hand, and the address is not written down", async () => {
    const open = vi.fn(async () => new Response("", { status: 429 }));
    await restingOpener(open, false)(url);
    await expect(restingOpener(open, false)(url)).rejects.toThrow("HTTP 429");
    expect(open).toHaveBeenCalledTimes(1);
    await restingOpener(open, true)(url);
    expect(open).toHaveBeenCalledTimes(2);
    expect(localStorage.getItem("skmate.guideRest")).not.toContain("secret");
  });
});
