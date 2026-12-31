import { expect, it, vi } from "vitest";
import { libraryAgain } from "./libraryAgain";

const press = async (protocol: string, there: number | null) => {
  const reload = vi.fn(), retry = vi.fn();
  await libraryAgain(retry, { protocol, href: `${protocol}//tv.example/#x`, reload }, async () => (there === null ? null : { version: "9.9.9", build: there }), 5);
  return [reload.mock.calls.length, retry.mock.calls.length];
};

it("opens the app anew only where the library's file will not come back", async () => {
  expect(await press("https:", 6)).toEqual([1, 0]);
  expect(await press("https:", 5)).toEqual([0, 1]);
  expect(await press("https:", null)).toEqual([0, 1]); // no line: the running app is kept
  expect(await press("file:", null)).toEqual([1, 0]);
});
