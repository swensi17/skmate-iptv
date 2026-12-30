import { describe, expect, it } from "vitest";
import { KEY_ACTIONS } from "./SettingsPages";
import { PLAYER_TILES } from "../state/playerTiles";
import { backLeaves, listBackLeaves, BY_LABEL, LIVE_JOB_TILES, liveJobRepeats, liveKeyFree, liveKeyIsCustom, liveKeyJob } from "./liveKeys";

describe("live keys (Settings > Remote buttons)", () => {
  it("a key left alone does its usual job (Android: OK info, up next, down previous, left list, right history)", () => {
    expect(liveKeyJob({}, "ok")).toBe("info");
    expect(liveKeyJob({}, "up")).toBe("next");
    expect(liveKeyJob({}, "down")).toBe("previous");
    expect(liveKeyJob({}, "left")).toBe("list");
    expect(liveKeyJob(undefined, "right")).toBe("history");
    expect(liveKeyIsCustom({}, "ok")).toBe(false);
  });
  it("the Description action (2.7.2) is a job of its own", () => {
    expect(liveKeyJob({ ok: "sa_settings_live_key_action_describe" }, "ok")).toBe("describe");
    expect(liveJobRepeats("describe")).toBe(false);
  });
  it("reads the stored action and ignores what it does not know", () => {
    const map = { ok: "sa_settings_live_key_action_pause", up: "sa_settings_live_key_action_next", left: "nonsense" };
    expect(liveKeyJob(map, "ok")).toBe("pause");
    expect(liveKeyIsCustom(map, "ok")).toBe(true);
    expect(liveKeyIsCustom(map, "up")).toBe(false); // the usual job chosen again is not custom
    expect(liveKeyJob(map, "left")).toBe("list");
  });
  it("every action offered is one the player knows, and a button's action names a button there is (#4736, #4737)", () => {
    expect(KEY_ACTIONS.filter((k) => !BY_LABEL[k])).toEqual([]);
    expect(Object.keys(BY_LABEL).filter((k) => !(KEY_ACTIONS as string[]).includes(k))).toEqual(["backUsual"]); // Back's own usual job, offered for Back alone
    expect(Object.values(LIVE_JOB_TILES).filter((id) => !PLAYER_TILES.some((x) => x.id === id))).toEqual([]);
    expect(liveKeyJob({ down: "navSettings" }, "down")).toBe("settings");
  });
  it("a key can open the film library, and so can a button of the player (#6303)", () => {
    expect(liveKeyJob({ up: "tbLibrary" }, "up")).toBe("library");
    expect(LIVE_JOB_TILES.library).toBe("tb-library");
    expect(PLAYER_TILES.filter((x) => x.id === "tb-library")).toHaveLength(1);
  });
  it("the search is in reach of the player too, by a button and by a key (#6501)", () => {
    expect(liveKeyJob({ up: "navSearch" }, "up")).toBe("search");
    expect(PLAYER_TILES.some((x) => x.id === LIVE_JOB_TILES.search)).toBe(true);
  });
  it("applies with the controls hidden, and on the info for OK and the sideways arrows only", () => {
    expect(liveKeyFree(false, "info", "up")).toBe(true);
    expect(liveKeyFree(true, "info", "ok")).toBe(true);
    expect(liveKeyFree(true, "info", "left")).toBe(true);
    expect(liveKeyFree(true, "info", "up")).toBe(false);
    expect(liveKeyFree(true, "tiles", "ok")).toBe(false);
    expect(liveKeyFree(true, "seek", "left")).toBe(false);
  });
  it("Back does the job it was given, and still leaves when pressed twice in a row (#4927)", () => {
    expect(liveKeyJob({}, "back")).toBe("leave");
    expect(backLeaves({}, 0, 100_000)).toBe(true);
    const map = { back: "sa_settings_live_key_action_list" };
    expect(liveKeyJob(map, "back")).toBe("list");
    expect(backLeaves(map, 0, 100_000)).toBe(false);
    expect(backLeaves(map, 99_000, 100_000)).toBe(true);
    expect(liveKeyFree(true, "info", "back")).toBe(false);
  });
  it("a held key repeats only for zapping and rewinding", () => {
    expect(liveJobRepeats("next")).toBe(true);
    expect(liveJobRepeats("rewind")).toBe(true);
    expect(liveJobRepeats("info")).toBe(false);
    expect(liveJobRepeats("pause")).toBe(false);
  });
});

describe("Back on the list that Back opened (#5975)", () => {
  it("leaves the picture, unless other channels were put on from the list", () => {
    expect(listBackLeaves(true, true, null, "a")).toBe(true);
    expect(listBackLeaves(true, true, "a", "a")).toBe(true); // looked at another and came back to it
    expect(listBackLeaves(true, true, "a", "b")).toBe(false);
    expect(listBackLeaves(true, false, null, "a")).toBe(false);
    expect(listBackLeaves(false, true, null, "a")).toBe(false);
  });
});
