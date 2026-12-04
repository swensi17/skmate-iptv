import { describe, expect, it } from "vitest";
import { installFetch, setOnPlainHttp } from "./fetchXhr";

/** An XHR whose HTTPS never connects (a 2016 TV without Let's Encrypt's roots) and whose HTTP answers. */
class FakeXhr {
  static opened: string[] = [];
  status = 0; statusText = ""; response: ArrayBuffer | null = null; responseURL = ""; responseType = "";
  onload: (() => void) | null = null; onerror: (() => void) | null = null; ontimeout: (() => void) | null = null;
  private url = "";
  open(_m: string, url: string) { this.url = url; FakeXhr.opened.push(url); }
  setRequestHeader() { /* none */ }
  getResponseHeader() { return null; }
  abort() { /* none */ }
  send() {
    setTimeout(() => {
      if (this.url.startsWith("https:")) { this.onerror?.(); return; }
      this.status = 200; this.response = new TextEncoder().encode("#EXTM3U").buffer as ArrayBuffer; this.onload?.();
    }, 0);
  }
}

describe("fetch on an old TV", () => {
  it("tries plain HTTP once HTTPS fails, then asks that host over HTTP at once", async () => {
    const g = globalThis as unknown as { XMLHttpRequest: unknown };
    const before = g.XMLHttpRequest;
    g.XMLHttpRequest = FakeXhr;
    const told: string[] = [];
    setOnPlainHttp((h) => told.push(h));
    const w = {} as Window & { fetch?: (u: string) => Promise<{ ok: boolean; text(): Promise<string> }> };
    installFetch(w);
    const r = await w.fetch!("https://a.tv/skmate/playlist.m3u8");
    expect(r.ok).toBe(true);
    expect(await r.text()).toBe("#EXTM3U");
    await w.fetch!("https://a.tv/other");
    expect(FakeXhr.opened).toEqual(["https://a.tv/skmate/playlist.m3u8", "http://a.tv/skmate/playlist.m3u8", "http://a.tv/other"]);
    expect(told).toEqual(["a.tv"]);
    g.XMLHttpRequest = before;
  });
});
