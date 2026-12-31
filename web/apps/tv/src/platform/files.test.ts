import { describe, expect, it } from "vitest";
import { arrange, canPickFiles, canPickFolder, EXTENSIONS, isPacked, readPacked, readPicture, sizeText, wanted, type FsEntry } from "./files";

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
  it("shows the Android app's copy on a drive and reads it as bytes (#6655)", async () => {
    expect(arrange([f("owntv-backup.own"), f("Skmate-backup.JSON"), f("photo.jpg")], EXTENSIONS.backup).map((e) => e.name)).toEqual(["owntv-backup.own", "Skmate-backup.JSON"]);
    expect([isPacked("backup", "owntv-backup.own"), isPacked("backup", "a.json"), isPacked("playlist", "a.m3u")]).toEqual([true, false, false]);
    const whole = Uint8Array.from({ length: 700_001 }, (_, i) => (i * 7) & 255);
    const file = (read: (from: number, n: number) => object) => { let pos = 0; return { name: "a.own", fullPath: "a.own", isDirectory: false, fileSize: whole.length, listFiles() {}, readAsText() {}, openStream: (_: string, ok: (s: never) => void) => ok({ close() {}, ...read(0, 0), ...Object.fromEntries(Object.entries(read(0, 0)).map(([k]) => [k, (n: number) => { const r = (read(pos, n) as Record<string, () => unknown>)[k]!(); pos += n; return r; }])) } as never) }; };
    const want = `data:application/octet-stream;base64,${Buffer.from(whole).toString("base64")}`;
    expect(await readPacked(file((at, n) => ({ readBytes: () => Array.from(whole.slice(at, at + n)).map((b) => (b > 127 ? b - 256 : b)) })) as never)).toBe(want);
    expect(await readPacked(file((at, n) => ({ readBase64: () => Buffer.from(whole.slice(at, at + n)).toString("base64") })) as never)).toBe(want);
    await expect(readPacked({ ...file(() => ({})), fileSize: 0 } as never)).rejects.toThrow();
  });
  it("offers a file row in a browser", () => {
    expect(canPickFiles()).toBe(true);
  });
  it("offers none in a TV's own browser, which opens no dialog", () => {
    for (const ua of ["Mozilla/5.0 (X11; Linux armv7l) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/88.0.4324.150 Safari/537.36 OPR/46.0.2207.0 OMI/4.21.0.273.DIA6.149 Model/Philips-MT5802", "Mozilla/5.0 (Linux; U; Linux; ja-jp; DTV; TSBNetTV/T3E01CD.0203.DDD) HbbTV/1.1.1"]) expect(canPickFiles(ua)).toBe(false);
    expect(canPickFiles("Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/140.0 Safari/537.36 Edg/140.0")).toBe(true);
    expect(canPickFiles("Mozilla/5.0 (Linux; Android 12; SmartTV) Chrome/120.0")).toBe(true);
  });
});
