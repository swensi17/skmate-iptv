import { readFileSync, readdirSync, statSync } from "node:fs";
import { join } from "node:path";
import { expect, test } from "vitest";

/**
 * The light build for the oldest TVs turns a `let` of a loop outside any function into a variable of the whole bundle,
 * without checking that the name is free: `for (let m = ...)` in SettingsRows overwrote Preact's own `m`, every
 * unmount threw and the channel list never came. So no such loop: a function (or Array.from) keeps its names inside.
 */
const root = join(__dirname, "../../..");
const sources = (dir: string): string[] => readdirSync(dir).flatMap((n) => {
  const p = join(dir, n);
  if (statSync(p).isDirectory()) return n === "node_modules" ? [] : sources(p);
  return /\.tsx?$/.test(n) && !/\.test\./.test(n) ? [p] : [];
});

test("no loop with its own variable outside a function", () => {
  const dirs = [join(root, "apps/tv/src"), ...readdirSync(join(root, "packages")).map((n) => join(root, "packages", n, "src"))];
  const files = dirs.flatMap(sources);
  expect(files.length).toBeGreaterThan(100);
  expect(files.filter((f) => /^(for|while) ?\(/m.test(readFileSync(f, "utf8")))).toEqual([]);
});
