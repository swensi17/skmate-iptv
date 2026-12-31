import { existsSync, readFileSync, statSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { expect, it } from "vitest";
import config from "../vite.config.ts?raw";
import old from "./views/screens.old.ts?raw";
import screens from "./views/screens.ts?raw";

/** What the main script of the ordinary build takes in: every file main.tsx reaches without a dynamic import, in the order it runs. */
const web = resolve(__dirname, "../../..");
function reached(): string[] {
  const out: string[] = [], seen = new Set<string>();
  const find = (from: string, name: string): string | null => {
    if (name === "./en") name = "./en.web"; // as vite.config.ts has it
    const at = /^@skmate\/\w+$/.test(name) ? join(web, "packages", name.slice(8), "src/index.ts") : name.startsWith("@skmate/") ? join(web, "packages", name.slice(8)) : name.startsWith(".") ? join(dirname(from), name) : null;
    return at === null ? null : ["", ".ts", ".tsx", "/index.ts", "/index.tsx"].map((e) => at + e).find((f) => existsSync(f) && statSync(f).isFile()) ?? null;
  };
  const go = (file: string): void => {
    if (seen.has(file)) return;
    seen.add(file);
    if (/\.tsx?$/.test(file)) {
      const text = readFileSync(file, "utf8").replace(/\/\*[\s\S]*?\*\//g, "");
      for (const m of text.matchAll(/^\s*(import|export)\b(?!\s+type\b)([^;"']*?)(?:from\s*)?["']([^"']+)["']/gm)) {
        if (m[1] === "export" && !m[0].includes("from")) continue;
        if (/^\s*\{(\s*type\s+\w+\s*,?)+\}\s*$/.test((m[2] ?? "").replace(/from\s*$/, ""))) continue;
        const next = find(file, m[3] as string);
        if (next) go(next);
      }
    }
    out.push(file.slice(web.length + 1).split("\\").join("/"));
  };
  go(join(web, "apps/tv/src/main.tsx"));
  return out;
}
const files = reached();
const names = files.map((f) => f.split("/").pop() as string);

it("the first screen brings only its own: the films, the guide, the wizard, the settings and the players come when wanted", () => {
  expect(names).toContain("LiveView.tsx");
  expect(names).toContain("PlayerView.tsx");
  const late = ["VodPlayer.tsx", "VodDetails.tsx", "VodView.tsx", "KinoView.tsx", "TrailerPlayer.tsx", "GuideView.tsx", "Wizard.tsx", "LinkDialog.tsx", "SettingsSheet.tsx",
    "SearchView.tsx", "SportView.tsx", "MultiviewScreen.tsx", "DrmView.tsx", "film.css", "guide.css", "kino.css", "en.ts", "de.ts"];
  expect(names.filter((n) => late.includes(n))).toEqual([]);
  const text = files.filter((f) => /\.tsx?$/.test(f)).map((f) => readFileSync(join(web, f), "utf8")).join("\n");
  expect(text).not.toMatch(/^import (?!type\b)[^;]*from "(hls|mpegts)\.js"/m);
});

it("the sheets that stay keep their order: a later rule still wins where it did", () => {
  const css = ["tokens.css", "ui.css", "app.css", "screens.css", "settings.css", "textEntry.css", "compact.css", "explorer.css", "wizard.css", "channel.css", "home.css", "player.css", "phone.css"];
  expect(names.filter((n) => css.includes(n))).toEqual(css);
});

it("the light build has the same screens inside, and both languages", () => {
  const made = (s: string) => (s.match(/export const load\w+/g) ?? []).sort();
  expect(made(old)).toEqual(made(screens));
  expect(old).not.toMatch(/import\(/);
  expect(config).toMatch(/alias: old \? \[[^\]]*screens\.old\.ts[^\]]*\]\s*(\/\/[^\n]*\s*)*: \[[^\]]*en\.web\.ts/);
});
