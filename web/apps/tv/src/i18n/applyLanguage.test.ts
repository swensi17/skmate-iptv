import { afterEach, describe, expect, it } from "vitest";
import { applyLanguage } from "./index";

// An old TV engine (WebKit 538) as far as it matters here: deleting a missing data- attribute throws.
function fakeRoot() {
  const attrs = new Set<string>();
  return {
    attrs,
    lang: "",
    dataset: new Proxy({}, { deleteProperty: () => { throw new TypeError("Unable to delete property."); } }),
    setAttribute: (n: string) => { attrs.add(n); },
    removeAttribute: (n: string) => { attrs.delete(n); },
  };
}

describe("applyLanguage on an old TV", () => {
  const g = globalThis as unknown as { document?: unknown };
  const had = g.document;
  afterEach(() => { g.document = had; });

  it("does not delete what is not there", () => {
    const root = fakeRoot();
    g.document = { documentElement: root };
    expect(() => applyLanguage("ru")).not.toThrow();
    applyLanguage("ar");
    expect(root.attrs.has("data-rtl")).toBe(true);
    applyLanguage("ru");
    expect(root.attrs.has("data-rtl")).toBe(false);
  });
});
