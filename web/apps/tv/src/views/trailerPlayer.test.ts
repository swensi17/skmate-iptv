import { expect, it } from "vitest";
import { trailerUrl } from "./TrailerPlayer";

it("the trailer stands in YouTube's own player, or in our page around it for an installed package", () => {
  expect(trailerUrl("abcdefghijk", true, "https://skmate.uz")).toMatch(/^https:\/\/www\.youtube-nocookie\.com\/embed\/abcdefghijk\?.*origin=https%3A%2F%2Fskmate\.uz$/);
  expect(trailerUrl("abcdefghijk", false, "file://")).toBe("https://skmate.uz/trailer/?v=abcdefghijk");
});
