import { expect, it } from "vitest";
import { setVodSleep, sleepFor, sleepLeft, vodSleep } from "./sleep";

it("outlives the player of one episode", () => {
  setVodSleep(sleepFor(30, 1000));
  expect(vodSleep()).toEqual({ at: 1000 + 30 * 60_000 });
  setVodSleep(null);
  expect(vodSleep()).toBeNull();
});

it("says what is left", () => {
  expect(sleepLeft(null, 0, 5)).toBeNull();
  expect(sleepLeft({ at: 9000 }, 4000, 1)).toBe(5000);
  expect(sleepLeft(sleepFor("end", 0), 0, 7000)).toBe(7000);
  expect(sleepLeft("end", 0, Infinity)).toBeNull();
});
