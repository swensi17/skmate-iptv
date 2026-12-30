import { describe, expect, it } from "vitest";
import { focusLost, settingsRow } from "./giveBack";

type Doc = Document;
const node = (name: string): HTMLElement => ({ name }) as unknown as HTMLElement;

describe("the focus after the menu and the settings", () => {
  const row = node("row"), first = node("first"), gone = node("gone");
  const settings = { contains: (n: unknown) => n === row || n === first, querySelector: () => first };
  const page = (body: unknown): Doc => ({ querySelector: () => body }) as unknown as Doc;
  it("goes from the menu to the row of the settings it was left from", () => {
    expect(settingsRow(row, page(settings))).toBe(row);
  });
  it("goes to the first control when that row is no longer there", () => {
    expect(settingsRow(gone, page(settings))).toBe(first);
    expect(settingsRow(null, page(settings))).toBe(first);
  });
  it("is not looked for in settings that are not open", () => {
    expect(settingsRow(row, page(null))).toBeNull();
  });
  it("is lost when what had it was taken off the screen", () => {
    const body = node("body"), on = (activeElement: unknown): Doc => ({ body, activeElement, contains: (n: unknown) => n !== gone }) as unknown as Doc;
    expect([on(null), on(body), on(gone), on(row)].map((d) => focusLost(d))).toEqual([true, true, true, false]);
  });
});
