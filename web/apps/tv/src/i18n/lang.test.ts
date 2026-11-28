import { afterEach, describe, expect, it, vi } from "vitest";
import { applyLanguage } from "./index";

/** A page root that counts every write of `lang` and of data-rtl: even a write of the same value restyles the whole page. */
function fakeRoot() {
  const writes = { lang: 0, rtl: 0 };
  let lang = "";
  const data: Record<string, string> = {};
  const dataset = new Proxy(data, {
    set(t, k: string, v: string) { writes.rtl++; t[k] = v; return true; },
    deleteProperty(t, k: string) { writes.rtl++; delete t[k]; return true; },
  });
  const root = { get lang() { return lang; }, set lang(v: string) { writes.lang++; lang = v; }, dataset };
  vi.stubGlobal("document", { documentElement: root });
  return { writes, root };
}

afterEach(() => { vi.unstubAllGlobals(); });

describe("applyLanguage", () => {
  it("writes the page language once, not at every render of the app", () => {
    const { writes, root } = fakeRoot();
    for (let i = 0; i < 20; i++) applyLanguage("ru");
    expect(root.lang).toBe("ru");
    expect(writes.lang).toBe(1);
    expect(writes.rtl).toBe(0);
  });
  it("still follows a change, right to left included", () => {
    const { writes, root } = fakeRoot();
    applyLanguage("ru");
    applyLanguage("ar");
    applyLanguage("ar");
    expect(root.lang).toBe("ar");
    expect(root.dataset.rtl).toBe("");
    applyLanguage("ru");
    expect(root.dataset.rtl).toBeUndefined();
    expect(writes.lang).toBe(3);
    expect(writes.rtl).toBe(2);
  });
});
