import { afterEach, expect, it, vi } from "vitest";
import { layOutAnew } from "./ChannelLogo";

afterEach(() => vi.unstubAllGlobals());

it("rows whose logos failed are laid out anew together, with one layout of the page", () => {
  const frames: Array<() => void> = [];
  vi.stubGlobal("requestAnimationFrame", (f: () => void) => frames.push(f));
  let layouts = 0;
  const hidden: string[] = [];
  const row = () => ({ style: { display: "" }, get offsetWidth() { layouts++; hidden.push(...rows.map((r) => r.style.display)); return 1; } });
  const rows = [row(), row(), row()];
  rows.forEach((r) => layOutAnew(r as unknown as HTMLElement));
  expect(frames).toHaveLength(1);
  frames[0]?.();
  expect(layouts).toBe(1);
  expect(hidden).toEqual(["none", "none", "none"]);
  expect(rows.map((r) => r.style.display)).toEqual(["", "", ""]);
  layOutAnew(rows[0] as unknown as HTMLElement);
  expect(frames).toHaveLength(2);
});
