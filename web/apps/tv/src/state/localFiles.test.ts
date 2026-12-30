import { describe, expect, it } from "vitest";
import { unpackText } from "@skmate/epg";
import { fileKeep, isLocal, localUrl, readPlaylistFile } from "./localFiles";
import page from "../../public/add/index.html?raw";

describe("playlist from a file", () => {
  it("takes the name from the file and checks it holds channels", () => {
    expect(readPlaylistFile("Мой ТВ.m3u8", "#EXTM3U\n#EXTINF:-1,Первый\nhttp://a/1.m3u8")).toEqual({ name: "Мой ТВ", ok: true });
    expect(readPlaylistFile("list.M3U", "#EXTM3U\n")).toEqual({ name: "list", ok: false });
    expect(readPlaylistFile("notes.txt", "hello").ok).toBe(false);
  });
  it("gives each file its own local address, never a network one", () => {
    const a = localUrl(1_000, 0.1);
    expect(isLocal(a)).toBe(true);
    expect(a).not.toBe(localUrl(1_000, 0.2));
    expect(isLocal("http://x/list.m3u")).toBe(false);
  });
});

describe("keeping a playlist's text", () => {
  const text = "#EXTM3U\n" + Array.from({ length: 3000 }, (_, i) => `#EXTINF:-1 group-title="Кино",Канал ${i}\nhttp://tv.example/${i}\n`).join("");
  it("is kept as it is where it fits, packed where it does not (#6293)", async () => {
    const kept: Array<string | Uint8Array> = [];
    await fileKeep("local:a", text, async (_, v) => { kept.push(v); });
    expect(kept).toEqual([text]);
    kept.length = 0;
    const room = 60_000;
    await fileKeep("local:a", text, async (_, v) => { if (v.length > room) throw new Error("QuotaExceededError"); kept.push(v); });
    expect(await unpackText(kept[0] as Uint8Array)).toBe(text);
    await expect(fileKeep("local:a", text, async () => { throw new Error("full"); })).rejects.toThrow("full");
  });
});

describe("the page /add reads the phone's file", () => {
  const decode = new Function(`${/function decode\(buf\) \{[\s\S]*?\n {2}\}/.exec(page)![0]}; return decode;`)() as (b: ArrayBuffer) => string;
  const buf = (...b: number[]) => new Uint8Array(b).buffer as ArrayBuffer;
  it("in UTF-8, UTF-16 both ways and Windows-1251", () => {
    expect(decode(new TextEncoder().encode("#EXTM3U Мир").buffer as ArrayBuffer)).toBe("#EXTM3U Мир");
    expect(decode(buf(0xff, 0xfe, 0x23, 0, 0x1c, 0x04))).toBe("#М");
    expect(decode(buf(0xfe, 0xff, 0, 0x23, 0x04, 0x1c))).toBe("#М");
    expect(decode(buf(0x23, 0, 0x45, 0))).toBe("#E");
    expect(decode(buf(0x23, 0xcc, 0xe8, 0xf0))).toBe("#Мир");
  });
});
