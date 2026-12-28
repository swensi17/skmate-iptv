import { expect, it } from "vitest";
import { allKeys } from "./idbKeys";

/** A store of a set older than Chrome 48: a cursor, and no getAllKeys. */
const old = (keys: string[]) => ({
  openCursor() {
    const r: { result: unknown; onsuccess: () => void } = { result: null, onsuccess: () => undefined };
    let i = 0;
    const step = () => setTimeout(() => { r.result = i < keys.length ? { key: keys[i], continue: () => { i++; step(); } } : null; r.onsuccess(); }, 0);
    step();
    return r;
  },
}) as unknown as IDBObjectStore;

it("an old set lists the keys with a cursor", async () => {
  expect(await new Promise((ok) => allKeys(old(["a", "b", "c"]), ok))).toEqual(["a", "b", "c"]);
  expect(await new Promise((ok) => allKeys(old([]), ok))).toEqual([]);
});

it("a newer one asks for them at once", async () => {
  const s = { getAllKeys() { const r = { result: ["a", 2], onsuccess: () => undefined }; setTimeout(() => r.onsuccess(), 0); return r; } } as unknown as IDBObjectStore;
  expect(await new Promise((ok) => allKeys(s, ok))).toEqual(["a", "2"]);
});
