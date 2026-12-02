import { describe, expect, it } from "vitest";
import { arrange, canPickFiles, EXTENSIONS, sizeText, wanted, type FsEntry } from "./files";

const f = (name: string, dir = false): FsEntry => ({ name, path: name, dir });

describe("files", () => {
  it("knows which files a kind wants", () => {
    expect(wanted("A.M3U8", EXTENSIONS.playlist)).toBe(true);
    expect(wanted("list.txt", EXTENSIONS.playlist)).toBe(true);
    expect(wanted("b.json", EXTENSIONS.playlist)).toBe(false);
    expect(wanted("skmate-backup.json", EXTENSIONS.backup)).toBe(true);
  });
  it("puts folders first, in a person's order, and hides dot-files and other files", () => {
    const out = arrange([f("b.m3u"), f("10", true), f("2", true), f("a.m3u"), f("pic.jpg"), f(".x.m3u"), f(".cache", true)], EXTENSIONS.playlist);
    expect(out.map((e) => e.name)).toEqual(["2", "10", "a.m3u", "b.m3u"]);
  });
  it("writes sizes short", () => {
    expect(sizeText(812)).toBe("812 B");
    expect(sizeText(14 * 1024)).toBe("14 KB");
    expect(sizeText(2.4 * 1024 * 1024)).toBe("2.4 MB");
    expect(sizeText(undefined)).toBe("");
  });
  it("offers a file row in a browser", () => {
    expect(canPickFiles()).toBe(true);
  });
});
