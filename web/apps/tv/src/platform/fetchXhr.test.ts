import { describe, expect, it } from "vitest";
import { installFetch, installPlainFallback, mayLackLetsEncrypt, setOnPlainHttp } from "./fetchXhr";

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
  it("tries plain HTTP on our own sites once HTTPS fails, never on a provider's", async () => {
    const g = globalThis as unknown as { XMLHttpRequest: unknown };
    const before = g.XMLHttpRequest;
    g.XMLHttpRequest = FakeXhr;
    const told: string[] = [];
    setOnPlainHttp((h) => told.push(h));
    const w = {} as Window & { fetch?: (u: string) => Promise<{ ok: boolean; text(): Promise<string> }> };
    installFetch(w);
    installPlainFallback(w);
    const r = await w.fetch!("https://nutrokstore.xyz/skmate/playlist.m3u8");
    expect(r.ok).toBe(true);
    expect(await r.text()).toBe("#EXTM3U");
    await w.fetch!("https://nutrokstore.xyz/other");
    // A provider's server, its login in the address: never sent over plain HTTP.
    await expect(w.fetch!("https://user:pass@iptv.example/get.php")).rejects.toThrow();
    expect(FakeXhr.opened).toEqual(["https://nutrokstore.xyz/skmate/playlist.m3u8", "http://nutrokstore.xyz/skmate/playlist.m3u8", "http://nutrokstore.xyz/other", "https://user:pass@iptv.example/get.php"]);
    expect(told).toEqual(["nutrokstore.xyz"]);
    g.XMLHttpRequest = before;
  });

  it("on the oldest TV the plain address goes first, the secure one is the second try", async () => {
    const g = globalThis as unknown as { XMLHttpRequest: unknown };
    const before = g.XMLHttpRequest;
    g.XMLHttpRequest = FakeXhr;
    FakeXhr.opened = [];
    setOnPlainHttp(() => undefined);
    const w = {} as Window & { fetch?: (u: string) => Promise<{ ok: boolean; text(): Promise<string> }> };
    installFetch(w);
    installPlainFallback(w, true);
    await w.fetch!("https://cdn.skmate.uz/update-old.json");
    await expect(w.fetch!("https://user:pass@iptv.example/get.php")).rejects.toThrow();
    expect(FakeXhr.opened).toEqual(["http://cdn.skmate.uz/update-old.json", "https://user:pass@iptv.example/get.php"]);
    g.XMLHttpRequest = before;
  });

  it("does the same over a TV's own fetch (LG webOS 4.3: fetch is there, Let's Encrypt is not)", async () => {
    const asked: string[] = [];
    const own = (u: string) => { asked.push(u); return u.startsWith("https:") ? Promise.reject(new TypeError("Failed to fetch")) : Promise.resolve({ ok: true, url: u }); };
    const w = { fetch: own } as unknown as Window & { fetch?: (u: string) => Promise<{ ok: boolean; url: string }> };
    installPlainFallback(w);
    expect((await w.fetch!("https://skmate.uz/update.json")).url).toBe("http://skmate.uz/update.json");
    await expect(w.fetch!("https://cdn.example/a.m3u8")).rejects.toThrow("Failed to fetch");
    expect(asked).toEqual(["https://skmate.uz/update.json", "http://skmate.uz/update.json", "https://cdn.example/a.m3u8"]);
  });

  it("is meant only for engines that may not know Let's Encrypt", () => {
    // LG webOS 4.3 (Chromium 53), Tizen 2.4 (no Chrome in it): yes; webOS 6 (Chromium 79): yes; webOS 22 (Chromium 87): no.
    expect(mayLackLetsEncrypt("Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/53.0.2785.34 Safari/537.36 WebAppManager")).toBe(true);
    expect(mayLackLetsEncrypt("Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebkit/538.1 (KHTML, like Gecko) SamsungBrowser/1.1 TV Safari/538.1")).toBe(true);
    expect(mayLackLetsEncrypt("Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/79.0.3945.79 Safari/537.36")).toBe(true);
    expect(mayLackLetsEncrypt("Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 Chrome/87.0.4280.88 Safari/537.36")).toBe(false);
  });
});
