import { expect, it } from "vitest";
import { hlsFile } from "./engines/hls";

it("finds the library's file in both builds, and none in the sources", () => {
  expect(hlsFile('()=>i(()=>import("./hls-Cqrg8zSH.js"),[],import.meta.url)', "https://tv.example/assets/index-a.js")).toBe("https://tv.example/assets/hls-Cqrg8zSH.js");
  expect(hlsFile("function(){return e.import('./hls-legacy-D8_a-DKNv.chunk')}", "file:///app/assets/index-legacy-b.js")).toBe("file:///app/assets/hls-legacy-D8_a-DKNv.chunk");
  expect(hlsFile('() => import("hls.js")')).toBeNull();
});
