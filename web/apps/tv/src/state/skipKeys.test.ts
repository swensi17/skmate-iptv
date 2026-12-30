import { describe, expect, it } from "vitest";
import { SKIP, skipPress, WATCH } from "./skipKeys";

describe("кнопки пропуска под пультом", () => {
  it("ок нажимает кнопку в фокусе и не доходит до паузы, с панелью и без неё", () => {
    for (const shown of [true, false]) {
      expect(skipPress("ok", false, SKIP, shown, false, false)).toBe("leave");
      expect(skipPress("ok", false, WATCH, shown, false, false)).toBe("watch");
      expect(skipPress("ok", false, SKIP, shown, true, false)).toBe("nothing");
    }
    expect(skipPress("ok", false, null, false, false, false)).toBe("leave"); // the picture is clear: there is nothing else
  });
  it("влево и вправо ходят между ними, назад убирает", () => {
    expect(skipPress("right", false, SKIP, false, false, false)).toBe("to-watch");
    expect(skipPress("left", false, WATCH, true, false, false)).toBe("to-leave");
    expect(skipPress(null, true, SKIP, false, false, false)).toBe("watch");
    expect(skipPress(null, true, null, true, false, false)).toBe("watch");
  });
  it("вниз ведёт в панель, и там клавиши её", () => {
    expect(skipPress("down", false, SKIP, true, false, false)).toBe("controls");
    expect(skipPress("ok", false, null, true, false, false)).toBeNull();
    expect(skipPress("left", false, null, true, false, false)).toBeNull();
  });
  it("зажатая перемотка идёт дальше, кнопки паузы работают", () => {
    expect(skipPress("right", false, SKIP, false, true, true)).toBeNull();
    expect(skipPress("playPause", false, SKIP, false, false, false)).toBeNull();
  });
});
