import { expect, it } from "vitest";
import { PictureMouse, REST_MS } from "./windowBar";

it("moving the mouse brings the buttons, but not after a click put them away", () => {
  let at = 1_000_000;
  const m = new PictureMouse(() => at);
  expect(m.moved()).toBe(true);
  m.clicked(true);
  for (let i = 0; i < 30; i++) { at += 900; expect(m.moved()).toBe(false); }
  m.clicked(false);
  expect(m.moved()).toBe(true);
});

it("a mouse that has rested brings them again", () => {
  let at = 1_000_000;
  const m = new PictureMouse(() => at);
  m.clicked(true);
  at += REST_MS - 1; expect(m.moved()).toBe(false);
  at += REST_MS - 1; expect(m.moved()).toBe(false);
  at += REST_MS; expect(m.moved()).toBe(true);
  at += 10; expect(m.moved()).toBe(true);
});
