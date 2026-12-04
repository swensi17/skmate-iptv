import { describe, expect, it } from "vitest";
import { polyfillNormalize } from "./legacy";

describe("normalize on an engine without it (Tizen 2.4)", () => {
  const proto: { normalize?: (this: string, form?: string) => string } = {};
  polyfillNormalize(proto);
  const norm = (s: string, f?: string) => proto.normalize!.call(s, f);

  it("folds accented Latin letters for the decomposed forms, as the real one does once the marks are dropped", () => {
    expect(norm("Café Ñandú Škoda", "NFKD")).toBe("Cafe Nandu Skoda");
    expect(norm("Ćelić", "NFD")).toBe("Celic");
  });

  it("leaves Cyrillic, й included, and the composed forms alone", () => {
    expect(norm("Первый канал йод", "NFKD")).toBe("Первый канал йод");
    expect(norm("Café", "NFKC")).toBe("Café");
  });

  it("keeps the engine's own normalize", () => {
    expect(polyfillNormalize(String.prototype as never)).toBe(false);
  });
});
