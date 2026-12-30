import { describe, expect, it } from "vitest";
import { parseM3U } from "./parse";

/** Playlists as people's editors and panels write them: each holds the same two channels (#6293). */
const names = (text: string) => parseM3U(text).map((c) => `${c.name}|${c.url}`);
const TWO = ["Один|http://tv.example/1", "Два|http://tv.example/2"];

describe("a playlist written in an unusual way", () => {
  const plain = "#EXTM3U\n#EXTINF:-1,Один\nhttp://tv.example/1\n#EXTINF:-1,Два\nhttp://tv.example/2\n";
  const forms: Record<string, string> = {
    "with a mark at the start": `\ufeff${plain}`,
    "with a mark on every glued part": plain.replace(/#EXTINF/g, "\ufeff#EXTINF"),
    "Windows line ends": plain.replace(/\n/g, "\r\n"),
    "old Mac line ends": plain.replace(/\n/g, "\r"),
    "old Mac line ends after a first line of another kind": plain.replace(/\n/g, "\r").replace("\r", "\n"),
    "doubled line ends": plain.replace(/\n/g, "\r\r\n"),
    "empty lines and spaces": plain.replace(/\n/g, "\n \n\t\n  "),
    "UTF-16 read byte by byte": plain.split("").join("\u0000"),
    "small letters": plain.replace(/#EXTINF/g, "#extinf").replace("#EXTM3U", "#extm3u"),
    "a space before the colon": plain.replace(/#EXTINF:/g, "#EXTINF :"),
    "no first line": plain.replace("#EXTM3U\n", ""),
    "no last line end": plain.trim(),
  };
  for (const [what, text] of Object.entries(forms)) it(what, () => { expect(names(text)).toEqual(TWO); });
  it("an entry without a comma is called by its tvg-name, else by its address", () => {
    expect(names('#EXTM3U\n#EXTINF:-1 tvg-name="Один"\nhttp://tv.example/1\n#EXTINF:-1\nhttp://tv.example/2')).toEqual(["Один|http://tv.example/1", "http://tv.example/2|http://tv.example/2"]);
  });
});
