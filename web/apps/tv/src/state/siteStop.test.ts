import { describe, expect, it } from "vitest";
import { afterStop, atEnd } from "./siteStop";

const film = { begun: true, said: false, at: 60, length: 600, again: false, more: false };
describe("плеер сайта остановился сам (#6596)", () => {
  it("ошибка на 60-й секунде из 600: тот же ролик заново, потом другой плеер, потом ошибка", () => {
    expect(afterStop(film)).toBe("again");
    expect(afterStop({ ...film, again: true, more: true })).toBe("next");
    expect(afterStop({ ...film, again: true })).toBe("failed");
  });
  it("ложный конец на 60-й: то же самое, следующий ролик не включается", () => {
    expect(afterStop({ ...film, said: true })).toBe("again");
    expect(afterStop({ ...film, said: true, again: true })).toBe("failed");
  });
  it("настоящий конец, и ошибка в последние секунды тоже конец", () => {
    for (const at of [600, 598.4, 586]) expect(afterStop({ ...film, said: true, at })).toBe("ended");
    expect(afterStop({ ...film, at: 597 })).toBe("ended");
    expect(afterStop({ ...film, said: true, at: 40, length: 0 })).toBe("ended");
  });
  it("не начался вовсе: заново не открывается", () => {
    expect(afterStop({ ...film, begun: false, at: 0, length: 0 })).toBe("failed");
    expect(afterStop({ ...film, begun: false, at: 0, more: true })).toBe("next");
  });
  it("короткий ролик: конец ближе к его концу", () => {
    expect([atEnd(50, 60), atEnd(57, 60), atEnd(584, 600)]).toEqual([false, true, false]);
  });
});
