import { describe, expect, it } from "vitest";
import { arrange, canPickFiles, canPickFolder, EXTENSIONS, readPicture, sizeText, wanted, type FsEntry } from "./files";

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
  it("offers a folder only where one can be chosen: a computer", () => {
    const field = { webkitdirectory: false };
    const pc = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/130.0.0.0 Electron/33.2.1 Safari/537.36";
    expect(canPickFolder(pc, field)).toBe(true);
    expect(canPickFolder(pc, {})).toBe(false);
    for (const ua of ["Mozilla/5.0 (Web0S; Linux/SmartTV) Chrome/120", "Mozilla/5.0 (SMART-TV; Linux; Tizen 6.0)", "Mozilla/5.0 (Linux; Android 14; Pixel) Mobile", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)"]) expect(canPickFolder(ua, field), ua).toBe(false);
  });
  it("reads a picture of a Samsung's drive as a data address, and no larger than the limit", async () => {
    const file = (name: string, fileSize: number, stream: object) => ({ name, fullPath: name, isDirectory: false, fileSize, listFiles() {}, readAsText() {}, openStream: (_: string, ok: (s: never) => void) => ok({ close() {}, ...stream } as never) });
    expect(await readPicture(file("a.PNG", 3, { readBase64: (n: number) => (n === 3 ? "AQ\nID" : "") }) as never)).toBe("data:image/png;base64,AQID");
    expect(await readPicture(file("a.jpg", 3, { readBytes: () => [1, 2, 3] }) as never)).toBe("data:image/jpeg;base64,AQID");
    await expect(readPicture(file("a.png", 9e6, {}) as never)).rejects.toThrow("big");
    await expect(readPicture(file("a.png", 3, {}) as never)).rejects.toThrow();
  });
  it("offers a file row in a browser", () => {
    expect(canPickFiles()).toBe(true);
  });
});
