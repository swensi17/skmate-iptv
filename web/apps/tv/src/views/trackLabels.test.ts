import { beforeEach, describe, expect, it } from "vitest";
import { setLanguage } from "../i18n";
import { trackLabel, trackLabels } from "./PlayerChrome";

const track = (label: string, lang: string, id = 0) => ({ id, label, lang, selected: false });

describe("the names of the sound tracks (#6017)", () => {
  beforeEach(() => setLanguage("ru"));
  it("the stream's own name, else the language, else the place", () => {
    expect(trackLabel(track("Дубляж", "rus"), "audio", 0)).toBe("Дубляж");
    expect(trackLabel(track("", "zz-unknown"), "audio", 0)).toBe("ZZ-UNKNOWN");
    expect(trackLabel(track("", ""), "audio", 2)).toBe("Звуковая дорожка 3");
    expect(trackLabel(track("3", ""), "audio", 2)).toBe("Звуковая дорожка 3");
  });
  it("a code in the place of a name is read as the language, on an old engine too", () => {
    const own = Object.getOwnPropertyDescriptor(Intl, "DisplayNames");
    Object.defineProperty(Intl, "DisplayNames", { value: undefined, configurable: true, writable: true });
    try {
      expect(trackLabel(track("rus", "rus"), "audio", 0)).toBe("Русский");
      expect(trackLabel(track("", "ukr"), "audio", 1)).toBe("Українська");
    } finally { if (own) Object.defineProperty(Intl, "DisplayNames", own); }
  });
  it("two alike are told apart", () => {
    expect(trackLabels([track("", "rus"), track("", "rus"), track("AC3", "")], "audio").map((n) => n.slice(-2))).toEqual([" 1", " 2", "C3"]);
    expect(new Set(trackLabels([track("Stereo", "rus"), track("Stereo", "eng")], "audio")).size).toBe(2);
  });
});
