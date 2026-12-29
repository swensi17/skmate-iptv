import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";

const read = (name: string) => readFileSync(new URL(name, import.meta.url), "utf8");
/** The classes a stylesheet dresses wherever they stand (".film { ... }"). */
const alone = (css: string): string[] => {
  const out: string[] = [];
  for (const rule of css.replace(/\/\*[\s\S]*?\*\//g, "").match(/[^{}]+(?=\{)/g) ?? []) {
    for (const s of rule.split(",")) { const m = /^\.([\w-]+)$/.exec(s.trim()); if (m) out.push(m[1] as string); }
  }
  return out;
};

describe("the film player's controls after a film's page (#5992)", () => {
  // The page of a film covers the screen as ".film", and its stylesheet stays loaded: the tiles of the player carried
  // the same class, left the panel and lay over it as a dark sheet.
  it("wear no class the page of a film dresses", () => {
    const page = alone(read("./film.css"));
    expect(page).toContain("film");
    for (const file of ["./FilmHud.tsx", "./VodPlayer.tsx"]) {
      const worn = (read(file).match(/class=(?:"[^"]*"|\{`[^`]*`\})/g) ?? []).join(" ").split(/[^\w-]+/);
      expect(worn.filter((c) => page.indexOf(c) >= 0), file).toEqual([]);
    }
  });
});
