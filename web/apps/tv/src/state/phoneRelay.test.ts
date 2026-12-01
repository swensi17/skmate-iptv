import { afterEach, describe, expect, it } from "vitest";
import { cachedCode, dropPhoneCode } from "./phoneRelay";

const store = new Map<string, string>();
(globalThis as unknown as { localStorage: Pick<Storage, "getItem" | "setItem" | "removeItem"> }).localStorage = {
  getItem: (k) => store.get(k) ?? null, setItem: (k, v) => { store.set(k, v); }, removeItem: (k) => { store.delete(k); },
};

describe("the kept phone code", () => {
  afterEach(() => store.clear());
  const keep = (until: number) => store.set("skmate.pair.phone", JSON.stringify({ code: "123456", secret: "s", until }));
  it("is shown again while it lives, not in its last moments", () => {
    const now = 1_000_000_000;
    keep(now / 1000 + 300);
    expect(cachedCode(now)?.code).toBe("123456");
    keep(now / 1000 + 20);
    expect(cachedCode(now)).toBeNull();
  });
  it("is forgotten when used or replaced, and a broken one reads as none", () => {
    keep(Date.now() / 1000 + 300);
    dropPhoneCode();
    expect(cachedCode()).toBeNull();
    store.set("skmate.pair.phone", "{bad");
    expect(cachedCode()).toBeNull();
  });
});
