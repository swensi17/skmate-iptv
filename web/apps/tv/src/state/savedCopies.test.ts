import { afterEach, describe, expect, it, vi } from "vitest";
import { buildBackup, parseBackup } from "./backup";
import { copyFault, copyTime, everyCopy, KEEP_COPIES, saveCopy, savedCopies, SILENT_MS, type CopyStore, type SavedCopy } from "./savedCopies";

const disk = (room = Infinity) => {
  const kept = new Map<number, SavedCopy>();
  const store: CopyStore = {
    all: async () => [...kept.values()],
    put: async (c) => { if (kept.size >= room) throw new Error("QuotaExceededError"); kept.set(c.at, c); },
    drop: async (at) => { kept.delete(at); },
  };
  return { kept, store };
};
const backup = (at: number) => {
  const items = new Map([["skmate.settings.v1", `{"n":${at}}`]]);
  return buildBackup({ length: items.size, key: (i) => [...items.keys()][i] ?? null, getItem: (k) => items.get(k) ?? null }, at);
};

describe("backups kept on the TV (#4468)", () => {
  it("a saved copy is listed with its date and reads back as the same backup", async () => {
    const { store } = disk();
    await saveCopy(backup(1000), store);
    const [c] = await savedCopies(store);
    expect(c?.at).toBe(1000);
    expect(parseBackup(c!.text)).toEqual(backup(1000));
  });
  it("keeps the newest five, newest first", async () => {
    const { store } = disk();
    for (let i = 1; i <= 8; i++) await saveCopy(backup(i), store);
    expect((await savedCopies(store)).map((c) => c.at)).toEqual([8, 7, 6, 5, 4]);
    expect(KEEP_COPIES).toBe(5);
  });
  it("with no room the oldest goes, but never the last good one", async () => {
    const two = disk(2);
    for (const i of [1, 2, 3]) await saveCopy(backup(i), two.store, async () => undefined);
    expect((await savedCopies(two.store)).map((c) => c.at)).toEqual([3, 2]);
    const one = disk(1);
    await saveCopy(backup(1), one.store);
    await expect(saveCopy(backup(2), one.store, async () => undefined)).rejects.toThrow("Quota");
    expect((await savedCopies(one.store)).map((c) => c.at)).toEqual([1]);
  });
  it("storage that cannot be read shows no copies", async () => {
    expect(await savedCopies({ all: () => Promise.reject(new Error("off")), put: async () => undefined, drop: async () => undefined })).toEqual([]);
  });
  it("writes the date the same on every engine", () => {
    expect(copyTime(new Date(2026, 11, 2, 9, 5).getTime())).toBe("02.12.2026, 09:05");
  });
});

describe("a copy on a TV with no room (#5560)", () => {
  it("what is downloaded again gives way first, the older copies stay", async () => {
    const { store } = disk();
    await saveCopy(backup(1), store);
    let taken = 5;
    const full: CopyStore = { ...store, put: async (c) => { if (taken > 0) throw new Error("QuotaExceededError"); await store.put(c); } };
    const steps: number[] = [];
    await saveCopy(backup(2), full, async (n) => { steps.push(n); taken--; });
    expect(steps).toEqual([0, 1, 2, 3, 4]);
    expect((await savedCopies(store)).map((c) => c.at)).toEqual([2, 1]);
  });
  it("another fault frees nothing and loses no copy", async () => {
    const { store } = disk();
    for (const i of [1, 2]) await saveCopy(backup(i), store);
    const steps: number[] = [];
    await expect(saveCopy(backup(3), { ...store, put: async () => { throw new Error("UnknownError"); } }, async (n) => { steps.push(n); })).rejects.toThrow("Unknown");
    expect(steps).toEqual([]);
    expect((await savedCopies(store)).map((c) => c.at)).toEqual([2, 1]);
  });
});

describe("why a copy was not kept", () => {
  afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });
  it("a store that says nothing ends the wait, and is not called full", async () => {
    vi.useFakeTimers();
    vi.stubGlobal("indexedDB", { open: () => ({}) });
    let why: unknown = null;
    void saveCopy(backup(1)).catch((e: unknown) => { why = e; });
    await vi.advanceTimersByTimeAsync(2 * SILENT_MS + 1);
    expect(why).toBeInstanceOf(Error);
    expect(copyFault(why)).toBe("sa_settings_backup_export_error");
  });
  it("a full one is", () => {
    const e = new Error("Encountered full disk while committing transaction.");
    e.name = "QuotaExceededError";
    expect(copyFault(e)).toBe("bkNoRoom");
  });
});

describe("the copies on an engine without getAll (Chrome before 48)", () => {
  it("are read one by one", () => {
    const list = [{ at: 1, text: "a" }, { at: 2, text: "b" }];
    const req: { result: unknown; onsuccess: (() => void) | null } = { result: null, onsuccess: null };
    const got = everyCopy({ openCursor: () => req } as unknown as IDBObjectStore);
    for (let i = 0, on = true; on;) { on = false; req.result = list[i] ? { value: list[i], continue: () => { i++; on = true; } } : null; req.onsuccess!(); }
    expect(got.result).toEqual(list);
  });
});
