import { expect, it } from "vitest";
import { packedAssets } from "./files.mjs";

it("a TV gets the legacy scripts and the linked stylesheet, not what only the modern build asks for", () => {
  const all = ["index-a.js", "index-a.js.map", "index-legacy-b.js", "GuideView-c.js", "GuideView-legacy-d.chunk", "GuideView-e.css", "index-f.css", "logo-g.png", "inter-h.woff2"];
  expect(packedAssets(all, ["index-f.css"])).toEqual(["index-legacy-b.js", "GuideView-legacy-d.chunk", "index-f.css", "logo-g.png", "inter-h.woff2"]);
});
