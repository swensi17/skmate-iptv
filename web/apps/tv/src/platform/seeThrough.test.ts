import { readFileSync, readdirSync } from "node:fs";
import { describe, expect, it } from "vitest";

const views = new URL("../views/", import.meta.url);
const css = readdirSync(views).filter((f) => f.endsWith(".css")).map((f) => readFileSync(new URL(f, views), "utf8")).join("\n");

describe("the windows a picture stands in, on Samsung", () => {
  // The preview, the guide, the search: each has a black ground and a logo, which lay over the picture (#5053, #5160).
  for (const [box, logo] of [["hp-card", "hp-logo"], ["gd-video", "gd-logo"], ["sr-frame", "sr-frame-logo"]]) {
    it(`${box}: nothing of its own over the picture`, () => {
      expect(css).toContain(`:root[data-platform="tizen"] .${box}[data-see] { background: transparent; border-radius: 0; }`);
      expect(css).toContain(`:root[data-platform="tizen"] .${box}[data-see] .${logo} { visibility: hidden; }`);
    });
  }
});
