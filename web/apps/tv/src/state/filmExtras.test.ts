import { expect, it } from "vitest";
import { trailerPlays } from "./filmExtras";

const lg = (n: number) => `Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/${n}.0.0.0 Safari/537.36`;

it("the trailer plays on a page with an address of its own, in an engine that keeps up", () => {
  expect(trailerPlays({ protocol: "https:", ua: lg(79), old: false })).toBe(true);
  expect(trailerPlays({ protocol: "https:", ua: lg(68), old: false })).toBe(false);
  expect(trailerPlays({ protocol: "https:", ua: lg(120), old: true })).toBe(false);
});
it("an installed package has no address for YouTube (error 153)", () => {
  expect(trailerPlays({ protocol: "file:", ua: lg(120), old: false })).toBe(false);
  expect(trailerPlays({ protocol: "app:", ua: lg(120), old: false })).toBe(false);
});
