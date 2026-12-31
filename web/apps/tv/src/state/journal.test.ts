import { beforeEach, describe, expect, it } from "vitest";
import { clean, clearJournal, entriesNow, lineOf, note, reportText } from "./journal";

describe("journal", () => {
  beforeEach(() => clearJournal());
  it("cuts addresses to the host and removes secrets", () => {
    expect(clean("GET http://user:pass@iptv.example.com:8080/get.php?username=a&password=b failed")).toBe("GET http://iptv.example.com/… failed");
    for (const s of [
      "/__proxy?url=http%3A%2F%2Fh.tv%2Fget.php%3Fusername%3Dulogin%26password%3Dpsecret 502", "http%253A%252F%252Fh.tv%252Fget.php%253Fusername%253Dulogin%2526password%253Dpsecret",
      'Unexpected token \',\', "{"username":"ulogin","password":"psecret"}" is not valid JSON', "{'user': 'ulogin', 'pass': 'psecret'}", 'cut short {"password":"psecr psecret',
      "/ulogin/psecret/3005.ts failed", "http://ulogin:psecret@h.tv/x", "xmltv.php?username=ulogin&password=psecret",
    ]) expect(clean(s)).not.toMatch(/ulogin|psecret/);
    expect(clean("text/html at 12:30 HTTP 404 /assets/index.js")).toBe("text/html at 12:30 HTTP 404 /assets/index.js");
    expect(clean("password=hunter2 token: abcDEF")).toBe("password=… token=…");
    expect(clean("id 0123456789abcdef0123456789abcdef0123 ok")).toBe("id … ok");
    expect(clean("mac aa:bb:cc:dd:ee:ff")).toBe("mac xx:xx:xx:xx:xx:xx");
  });
  it("does not leak a login whose password holds a slash, an escaped address or a bare Xtream path", () => {
    expect(clean("failed http://bob:p/ss@iptv.example.com:80/live/x")).toBe("failed http://iptv.example.com/…");
    expect(clean('{"url":"http:\\/\\/iptv.example.com\\/get.php?username=a&password=b"}')).toBe('{"url":"http://iptv.example.com/…');
    expect(clean("iptv.example.com:8080/live/bob/secret12/55.ts")).not.toMatch(/bob|secret12/);
  });
  it("counts a line that repeats and keeps the order", () => {
    note("guide", "HTTP 404", 1000);
    note("guide", "HTTP 404", 2000);
    note("player", "no engine left", 3000);
    expect(entriesNow().map((e) => e.n)).toEqual([2, 1]);
    expect(lineOf(entriesNow()[0] as never)).toContain("guide: HTTP 404 (×2)");
  });
  it("keeps at most a hundred lines", () => {
    for (let i = 0; i < 130; i++) note("x", `line ${i}`);
    expect(entriesNow().length).toBe(100);
    expect(entriesNow()[0]?.text).toBe("line 30");
  });
  it("builds a report with the facts and the lines", () => {
    note("guide", "HTTP 404");
    const r = reportText({ version: "2.8.0", build: 1, platform: "tizen", ua: "Mozilla/5.0 (Tizen 4.0)", screen: "1920x1080", language: "ru" });
    expect(r).toContain("SkMate IPTV 2.8.0 (1)");
    expect(r).toContain("journal (1):");
    expect(r).toContain("guide: HTTP 404");
  });
});
