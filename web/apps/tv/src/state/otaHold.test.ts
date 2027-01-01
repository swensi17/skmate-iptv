import { describe, expect, it } from "vitest";
import { freeBuild, holdBuild, keepBuilds } from "./otaStore";

/** As much of the store as the sweep asks for. */
const box = (keys: string[]) => {
  const left = keys.slice();
  const db = { transaction: () => {
    const tx: Record<string, unknown> = {};
    const req: { result?: unknown; onsuccess?: () => void } = {};
    let i = 0;
    const all = left.slice();
    const step = () => { setTimeout(() => {
      const key = all[i];
      req.result = key === undefined ? null : { key, delete: () => left.splice(left.indexOf(key), 1), continue: () => { i++; step(); } };
      req.onsuccess?.();
      if (key === undefined) (tx.oncomplete as () => void)();
    }, 0); };
    tx.objectStore = () => ({ openCursor: () => { step(); return req; } });
    return tx;
  } };
  return { db: db as unknown as IDBDatabase, left };
};

describe("the sweep of old builds", () => {
  it("leaves the one fetched to go back to, though the shell has no note of it yet", async () => {
    const b = box(["1/a.js", "1/@manifest", "2/a.js", "3/a.js"]);
    holdBuild(1);
    expect(await keepBuilds(b.db, [3])).toBe(1);
    expect(b.left).toEqual(["1/a.js", "1/@manifest", "3/a.js"]);
    freeBuild(1); // its fetch failed
    await keepBuilds(b.db, [3]);
    expect(b.left).toEqual(["3/a.js"]);
  });
});
