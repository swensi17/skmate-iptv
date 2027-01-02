import { describe, expect, it } from "vitest";
import { setLanguage } from "../i18n";
import { versionChoices } from "./RollbackList";

describe("the list of the other versions", () => {
  setLanguage("ru");
  const past = [{ version: "2.9.19", bases: ["x"] }, { version: "2.9.10", bases: [], bar: "package" as const }, { version: "2.5.4", bases: [], bar: "file" as const }];
  it("has the kept one, the package's own and all the rest, the newest first", () => {
    const list = versionChoices({ version: "2.9.18", build: 1, apply: () => undefined }, "2.9.11", past);
    expect(list.map((c) => c.value)).toEqual(["", "2.9.19", "2.9.18", "2.9.11", "2.9.10", "2.5.4"]);
    expect(list.map((c) => !!c.off)).toEqual([false, false, false, false, true, true]);
  });
  it("says why one cannot be put on this TV", () => {
    const list = versionChoices(null, null, past);
    expect(list.slice(2).map((c) => c.desc)).toEqual(["Ставится только вручную, пакетом с GitHub", "Для этого телевизора файла нет"]);
  });
});
