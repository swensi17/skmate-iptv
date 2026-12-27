import { expect, it } from "vitest";
import { maybePlaylist, nameOfFile } from "./localFiles";
import { freeName } from "./playlists";

it("a playlist pasted as text gets a name no other has (#5676)", () => {
  expect(freeName("Мой плейлист", [])).toBe("Мой плейлист");
  expect(freeName("Мой плейлист", [{ name: "мой плейлист " }, { name: "Мой плейлист 2" }])).toBe("Мой плейлист 3");
});
it("a file is named after itself", () => {
  expect(nameOfFile("Мой ТВ.m3u8")).toBe("Мой ТВ");
  expect(nameOfFile("usb/lists/Дача.m3u.gz")).toBe("Дача");
  expect(nameOfFile(".m3u")).toBe(".m3u");
});
it("a file that is no playlist is refused before its name is asked", () => {
  expect(maybePlaylist("<html>oops</html>")).toBe(false);
  expect(maybePlaylist("#EXTM3U\n#EXTINF:-1,A\nudp:1")).toBe(true);
  expect(maybePlaylist("http://a/b")).toBe(true);
});
