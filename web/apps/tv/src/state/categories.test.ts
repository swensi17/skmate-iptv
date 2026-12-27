import { describe, expect, it, vi } from "vitest";
import { arrangeCategories, besideCategory, hideCategory, moveItem, restorePlan } from "./categories";

const g = (...n: string[]) => n.map((name) => ({ name }));
describe("home categories (hide / move / restore)", () => {
  it("hidden ones leave the list, the saved order comes first", () => {
    const s = hideCategory({ hidden: [], order: ["c", "a"] }, "b");
    expect(arrangeCategories(g("a", "b", "c", "d"), s).map((x) => x.name)).toEqual(["c", "a", "d"]);
  });
  it("a hidden category gives way to the next one, the last to the one before", () => {
    expect(besideCategory(["~all", "Moldova", "Russia"], "Moldova")).toBe("Russia");
    expect(besideCategory(["~all", "Moldova", "Russia"], "Russia")).toBe("Moldova");
    expect(besideCategory(["~all"], "Moldova")).toBeNull();
  });
  it("moving a carried row", () => {
    expect(moveItem(["a", "b", "c"], 0, 2)).toEqual(["b", "c", "a"]);
    expect(moveItem(["a", "b", "c"], 1, 1)).toEqual(["a", "b", "c"]);
    expect(moveItem(["a", "b", "c"], 2, 5)).toEqual(["a", "b", "c"]);
  });
  it("restore plan counts what comes back", () => {
    expect(restorePlan({ hidden: ["a", "b"], order: [] })).toEqual({ hidden: 2, order: false });
    expect(restorePlan({ hidden: [], order: ["a"] })).toEqual({ hidden: 0, order: true });
  });
});

describe("each playlist keeps its own groups", () => {
  it("arranging one playlist leaves the other's order alone, and a new one starts from the old shared state", async () => {
    const { loadCategories, saveCategories } = await import("./categories");
    const store = new Map<string, string>();
    vi.stubGlobal("localStorage", { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } });
    saveCategories({ hidden: [], order: ["Кино", "Спорт"] }, null); // the state kept before, one for all
    saveCategories({ hidden: [], order: ["Новости", "Детские"] }, "a");
    saveCategories({ hidden: ["Взрослые"], order: ["Музыка"] }, "b");
    expect(loadCategories("a").order).toEqual(["Новости", "Детские"]);
    expect(loadCategories("b")).toEqual({ hidden: ["Взрослые"], order: ["Музыка"] });
    expect(loadCategories("c").order).toEqual(["Кино", "Спорт"]);
    vi.unstubAllGlobals();
  });
});
