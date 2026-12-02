import { describe, expect, it } from "vitest";
import { MemoryKv } from "@skmate/epg";
import { localBytes, pruneStaleGuides, sizeLabel, STALE_MS } from "./memory";

const store = (o: Record<string, string>) => ({ length: Object.keys(o).length, key: (i: number) => Object.keys(o)[i] ?? null, getItem: (k: string) => o[k] ?? null });

describe("memory", () => {
  it("splits localStorage into caches and the viewer's own data", () => {
    const r = localBytes(store({ "skmate.cache.p1": "x".repeat(100), "skmate.epg.p1": "y".repeat(50), "skmate.settings": "z" }));
    expect(r.caches).toBeGreaterThan(300);
    expect(r.own).toBeLessThan(60);
  });
  it("writes sizes in the chosen unit", () => {
    expect(sizeLabel(500)).toBe("500 B");
    expect(sizeLabel(2048)).toBe("2 KB");
    expect(sizeLabel(5 * 1048576)).toBe("5.0 MB");
    expect(sizeLabel(84 * 1048576, ["Б", "КБ", "МБ"])).toBe("84 МБ");
  });
  it("prunes only guides not renewed for weeks, never the kept one (a persistent store)", async () => {
    const kv = new MemoryKv();
    Object.defineProperty(kv, "persistent", { value: true });
    const now = 10 * STALE_MS;
    await kv.write([["m|old", { at: now - STALE_MS - 1 }], ["b|old|1|0|0", {}], ["m|fresh", { at: now - 1000 }], ["m|keep", { at: 0 }], ["b|keep|1|0|0", {}]]);
    expect(await pruneStaleGuides(kv, "keep", now)).toBe(1);
    expect(kv.keys()).toEqual(["b|keep|1|0|0", "m|fresh", "m|keep"]);
  });
});
