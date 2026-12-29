import { describe, expect, it } from "vitest";
import { GROUP_ITEMS } from "./SettingsRows";
import src from "./SettingsRows.tsx?raw";

/** Rows kept off the pages on purpose: the quick menu's own switches, a row the web cannot offer, and the metadata page left out with the rows that do not work yet. */
const ELSEWHERE = new Set(["quick_autoplay", "quick_channel_numbers", "quick_check_update", "quick_hdr", "quick_live_preview", "quick_preview_sound", "vp_hw", "tab_METADATA",
  "film_trailer", "film_picks"]); // a computer alone lists these two

describe("the settings pages", () => {
  it("list every row that is made: a row on no page is never seen (seek posters, info clock and text size, user-agent were)", () => {
    const made: string[] = [];
    const re = /add\(\{\s*key:\s*"([^"]+)"/g;
    for (let m = re.exec(src); m; m = re.exec(src)) made.push(m[1]!);
    const listed = new Set<string>();
    for (const items of Object.values(GROUP_ITEMS)) for (const x of items) if (typeof x === "string") listed.add(x);
    expect(made.length).toBeGreaterThan(50);
    expect(made.filter((k) => !listed.has(k) && !ELSEWHERE.has(k))).toEqual([]);
  });
});
