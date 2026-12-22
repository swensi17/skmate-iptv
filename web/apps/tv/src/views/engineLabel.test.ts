import { expect, it } from "vitest";
import { engineLabel } from "./StreamCorner";

it("the player's tag says what it plays, not the library's name", () => {
  expect(["hlsjs", "mpegts", "native"].map(engineLabel)).toEqual(["HLS", "MPEG-TS", "NATIVE"]);
});
