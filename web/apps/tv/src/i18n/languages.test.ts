import { describe, expect, it } from "vitest";
import { en } from "./en";
import { SAME_EVERYWHERE, SAME_IN } from "./sameAsEnglish";

// Every language file next to en.ts: the same keys as English, the same {placeholders} in each string, none empty.
// A translation that drops "{n}" would show "channels" without the number; one that adds "{x}" would show nothing.
const placeholders = (s: string) => (s.match(/\{\w+\}/g) ?? []).sort();
const hasWords = (s: string) => /\p{L}/u.test(s.replace(/\{\w+\}/g, ""));
const modules = import.meta.glob<Record<string, Record<string, string>>>("./*.ts", { eager: true });
const tables = Object.entries(modules)
  .filter(([path]) => /\/[a-z]{2}(-[A-Z]{2})?\.ts$/.test(path) && !path.endsWith("/en.ts"))
  .map(([path, mod]) => [path.slice(2), Object.values(mod)[0] as Record<string, string>] as const);

it("no text shows a stray backslash", () => {
  const bad = [["en.ts", en as Record<string, string>] as const, ...tables].flatMap(([file, t]) => Object.keys(t).filter((k) => t[k]!.includes("\\")).map((k) => `${file} ${k}`));
  expect(bad).toEqual([]);
});

describe.each(tables)("%s", (_file, table) => {
  it("is complete and keeps every placeholder", () => {
    expect(Object.keys(table).sort()).toEqual(Object.keys(en).sort());
    for (const [key, value] of Object.entries(en)) {
      expect(typeof table[key], key).toBe("string");
      expect((table[key] as string).trim().length, key).toBeGreaterThan(0);
      expect(placeholders(table[key] as string), key).toEqual(placeholders(value));
    }
  });

  it("has no string left in English", () => {
    const lang = _file.replace(".ts", "");
    const left = Object.entries(en).filter(([key, value]) => table[key] === value && hasWords(value)
      && !SAME_EVERYWHERE.includes(value) && !(SAME_IN[value] ?? "").split(" ").includes(lang));
    // Translate these; only a word that really is the same in the language goes to sameAsEnglish.ts.
    expect(left.map(([key, value]) => `${key}: ${value}`)).toEqual([]);
  });
});
