import { beforeEach, describe, expect, it } from "vitest";
import { setLanguage } from "../i18n";
import { trackLabel, trackLabels } from "./PlayerChrome";

const track = (label: string, lang: string, id = 0) => ({ id, label, lang, selected: false });

describe("the names of the sound tracks (#6017)", () => {
  beforeEach(() => setLanguage("ru"));
  it("the language and the stream's own name, else the place", () => {
    expect(trackLabel(track("Дубляж", "rus"), "audio", 0)).toBe("Русский, Дубляж");
    expect(trackLabel(track("", "zz-unknown"), "audio", 0)).toBe("ZZ");
    expect(trackLabel(track("", ""), "audio", 2)).toBe("Звуковая дорожка 3");
    expect(trackLabel(track("LostFilm", ""), "audio", 0)).toBe("LostFilm");
    expect([track("SoundHandler", "rus"), track("SoundHandler", "")].map((x) => trackLabel(x, "audio", 1))).toEqual(["Русский", "Звуковая дорожка 2"]);
    expect(trackLabel(track("Русский (дубляж)", "ru"), "audio", 0)).toBe("Русский (дубляж)");
    expect(["Russian", "RUS", "Track 2 - [Russian]"].map((l) => trackLabel(track(l, ""), "audio", 1))).toEqual(["Русский", "Русский", "Русский"]);
    expect(trackLabel(track("3", ""), "audio", 2)).toBe("Звуковая дорожка 3");
  });
  it("a code in the place of a name is read as the language, on an old engine too", () => {
    const own = Object.getOwnPropertyDescriptor(Intl, "DisplayNames");
    Object.defineProperty(Intl, "DisplayNames", { value: undefined, configurable: true, writable: true });
    try {
      expect(trackLabel(track("rus", "rus"), "audio", 0)).toBe("Русский");
      expect(trackLabel(track("", "ukr"), "audio", 1)).toBe("Украинский");
    } finally { if (own) Object.defineProperty(Intl, "DisplayNames", own); }
  });
  it("two alike are told apart", () => {
    expect(trackLabels([track("", "rus"), track("", "rus"), track("AC3", "")], "audio").map((n) => n.slice(-2))).toEqual([" 1", " 2", "C3"]);
    const ac = (codec: string, id: number) => ({ ...track("", "rus", id), codec });
    expect(trackLabels([ac("mp4a.40.2", 0), ac("ac-3", 1)], "audio")).toEqual(["Русский, AAC", "Русский, AC3"]);
    expect(trackLabels([ac("ac3", 0), ac("ac3", 1)], "audio")).toEqual(["Русский 1", "Русский 2"]);
    expect(new Set(trackLabels([track("Stereo", "rus"), track("Stereo", "eng")], "audio")).size).toBe(2);
  });
});
