import { describe, expect, it } from "vitest";
import { ACTIONS, actionOf, DEFAULT_KEYS, FREE_KEYS } from "./actions";
import { keyName, makeKeys } from "./keys";
import { lastOf, pageOf, pagesOf, topOf } from "./list";
import { defaults, followRows, parsePrefs } from "./prefs";
import { clampMoment, heldStep } from "./seek";
import { WORDS } from "./strings/keys";
import { wordsFor } from "./strings";
import { TABLE } from "./strings/table";
import { ACCENTS, contrast, look, shades, THEME_ORDER } from "./theme";

describe("the number of channels chosen in the app", () => {
  const p = defaults();
  it("is followed once each time it is set, a number chosen here stays", () => {
    expect(followRows(p, 0)).toEqual({ rows: 0 });
    expect(followRows(p, 10)).toEqual({ rows: 10, lines: 10 });
    expect(followRows({ ...p, lines: 22 }, 10)).toEqual({ rows: 10 });
    expect(followRows({ ...p, lines: 22, rows: 10 }, 10)).toBe(null);
    expect(followRows({ ...p, lines: 22, rows: 10 }, 15)).toEqual({ rows: 15, lines: 15 });
    expect(followRows({ ...p, lines: 10, rows: 10 }, 0)).toEqual({ rows: 0, lines: 16 });
    expect(followRows({ ...p, lines: 22, rows: 10 }, 0)).toEqual({ rows: 0 });
  });
});

describe("pages of rows that differ in height", () => {
  const heads = [1, 6, 14, 18], head = (i: number) => heads.indexOf(i) >= 0, units = (i: number) => (head(i) ? 1 : 2);
  it("fit the room, hold every row once and never end with a heading", () => {
    for (let room = 3; room < 30; room++) {
      const from = pagesOf(21, room, units, head);
      from.forEach((a, k) => {
        const b = from[k + 1] === undefined ? 21 : (from[k + 1] as number);
        let used = 0; for (let i = a; i < b; i++) used += units(i);
        expect(b).toBeGreaterThan(a); expect(used, `${room}`).toBeLessThanOrEqual(room); expect(head(b - 1), `${room}`).toBe(false);
      });
    }
  });
});

describe("the last page", () => {
  it("is full, ends with the last row, and stays while the cursor is on it", () => {
    for (const lines of [1, 7, 18, 25]) for (const count of [0, 1, lines, lines + 1, 48, 120]) {
      const last = Math.max(0, count - lines);
      let top = -1;
      const walk = Array.from({ length: count }, (_, i) => i), way = walk.concat(walk.slice().reverse());
      way.forEach((at) => {
        const was = top;
        top = topOf(at, top, lines, count);
        expect(at >= top && at < top + lines && top <= last, `${at} of ${count}`).toBe(true);
        if (was >= 0 && at >= was && at < was + lines) expect(top).toBe(was);
      });
      if (count) expect(topOf(count - 1, -1, lines, count)).toBe(last);
    }
  });
  it("of rows that differ in height leaves less than one row of two lines", () => {
    const head = (i: number) => [0, 5, 13, 17].indexOf(i) >= 0, units = (i: number) => (head(i) ? 1 : 2);
    for (let room = 3; room < 38; room++) {
      const from = lastOf(20, room, units);
      let used = 0; for (let i = from; i < 20; i++) used += units(i);
      expect(used, `${room}`).toBeLessThanOrEqual(room); if (from > 0) expect(used + units(from - 1), `${room}`).toBeGreaterThan(room);
    }
  });
});

describe("keys", () => {
  it("reads the remotes of LG, Samsung and Android", () => {
    const by = (keyCode: number, key = "") => keyName({ keyCode, key });
    expect([by(461), by(10009), by(27, "Escape")]).toEqual(["back", "back", "back"]);
    expect([by(33), by(427), by(34), by(428)]).toEqual(["chUp", "chUp", "chDown", "chDown"]);
    expect([by(403), by(404), by(405), by(406)]).toEqual(["red", "green", "yellow", "blue"]);
    expect([by(48), by(105), by(65, "a")]).toEqual(["0", "9", null]);
  });
  it("drops the repeats a slow screen has not drawn yet", () => {
    const got: string[] = [];
    let frame: (() => void) | null = null;
    const k = makeKeys({ press: (n) => got.push(n), hold: () => undefined }, (cb) => { frame = cb; }, () => 1, () => undefined);
    k.down("down", false); k.down("down", true); k.down("down", true); k.down("down", true);
    expect(got).toHaveLength(2);
    frame!(); k.down("down", true);
    expect(got).toHaveLength(3);
  });
  it("lets OK be given another job but never Back: held down it is the way to the settings", () => {
    expect(actionOf({}, "ok")).toBe("list"); expect(actionOf({ ok: "recents" }, "ok")).toBe("recents");
    expect(actionOf({ back: "list" }, "back")).toBe("none"); expect(FREE_KEYS).not.toContain("back");
    Object.values(DEFAULT_KEYS).forEach((a) => expect(ACTIONS).toContain(a));
  });
});
describe("settings", () => {
  it("reads what it wrote and repairs what it cannot read", () => {
    const p = { ...defaults(), lines: 22, palette: 2 };
    expect(parsePrefs(JSON.stringify(p))).toEqual(p);
    expect(parsePrefs("{broken")).toEqual(defaults());
    expect(parsePrefs('{"lines":999,"palette":77,"keys":{"red":"fly"}}')).toEqual(defaults());
    expect(parsePrefs(null)).toEqual(defaults());
  });
});
describe("themes", () => {
  it("keeps every word readable whatever the viewer puts together", () => {
    const bad: string[] = [];
    THEME_ORDER.forEach((palette) => ACCENTS.forEach((_a, accent) => [0, 1, 2, 3].forEach((cursor) => [0, 1, 2, 3].forEach((sub) => {
      const c = shades({ palette, accent, cursor, sub });
      const pairs: Array<[string, string, string]> = [["name", c.ink, c.ground], ["playing", c.mark, c.ground], ["programme", c.sub, c.ground], ["number", c.dim, c.ground], ["chosen", c.pickInk, c.pick], ["chosen playing", c.pickMark, c.pick], ["chosen programme", c.pickSub, c.pick]];
      pairs.forEach(([what, on, under]) => { if (contrast(on, under) < 4.5) bad.push(`${palette}/${accent}/${cursor}/${sub} ${what} ${on} on ${under}`); });
    }))));
    expect(bad).toEqual([]);
  });
  it("keeps the viewer's colours and repairs unknown ones", () => {
    const p = { ...defaults(), palette: 5, accent: 3, cursor: 3, sub: 2 };
    expect(parsePrefs(JSON.stringify(p))).toEqual(p);
    expect(parsePrefs('{"accent":99,"cursor":9,"sub":-1}')).toEqual(defaults());
  });
  it("puts no variable, flex or gap on a 2015 screen", () => { expect(look(defaults())).not.toMatch(/var\(|flex|[;{]gap:|undefined|NaN/); });
});
describe("pages and winding", () => {
  it("finds the page of a row", () => { expect([pageOf(0, 18), pageOf(17, 18), pageOf(18, 18), pageOf(9999, 18)]).toEqual([0, 0, 18, 9990]); });
  it("goes faster the longer the key is held and stays inside the archive", () => {
    expect(heldStep(15, 0)).toBe(15); expect(heldStep(15, 8)).toBeGreaterThan(15); expect(heldStep(-15, 50)).toBeLessThan(-60);
    const now = 1e12;
    expect(clampMoment(now + 5, now, 7)).toBe(now);
    expect(clampMoment(0, now, 7)).toBeGreaterThan(now - 7 * 86400000);
  });
});
describe("words", () => {
  it("has every word in every language", () => {
    expect(Object.keys(TABLE).length).toBe(24);
    Object.keys(TABLE).forEach((l) => { const w = wordsFor(l); WORDS.forEach((k) => expect(w[k], `${l} ${k}`).toBeTruthy()); });
  });
});
