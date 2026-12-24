import { describe, expect, it } from "vitest";
import { guidesForPlaylist } from "./guides";

describe("one feed named twice (#857)", () => {
  it("keeps .xml.gz and .xml of the same address once", () => {
    const g = guidesForPlaylist("YOSSO TV", null, ["http://epg.rapidnas.org/xmltv/epg.xml.gz", "http://epg.rapidnas.org/xmltv/epg.xml"]);
    expect(g.filter((x) => x.name === "YOSSO TV").map((x) => x.url)).toEqual(["http://epg.rapidnas.org/xmltv/epg.xml.gz"]);
  });
});

describe("the shared guides can be switched off", () => {
  it("drops it999 when asked", () => {
    expect(guidesForPlaylist("P", null, ["http://a/epg.xml"]).some((g) => g.url.includes("it999"))).toBe(true);
    expect(guidesForPlaylist("P", null, ["http://a/epg.xml"], false).some((g) => g.url.includes("it999"))).toBe(false);
  });
});

describe("several guides of one playlist", () => {
  it("are told apart by their site, by the file where the site has two", () => {
    const names = (own: string[]) => guidesForPlaylist("playlist 06.12.", null, own, false).map((g) => g.name);
    expect(names(["http://epg.one/epg.xml.gz,http://iptvx.one/epg/epg_lite.xml.gz"])).toEqual(["playlist 06.12. · epg.one", "playlist 06.12. · iptvx.one"]);
    expect(names(["https://www.open-epg.com/files/cz1.xml", "https://www.open-epg.com/files/cz2.xml"])).toEqual(["playlist 06.12. · open-epg.com/cz1.xml", "playlist 06.12. · open-epg.com/cz2.xml"]);
    expect(names(["http://epg.one/epg.xml.gz"])).toEqual(["playlist 06.12."]);
  });
});
