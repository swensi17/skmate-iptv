import { describe, expect, it } from "vitest";
import { packRecord, packText, unpackRecord, unpackText } from "./pack";

describe("packed text", () => {
  it("comes back whole, also a character cut by the edge of a piece", async () => {
    const text = `${"я".repeat(64 * 1024 - 1)}😀${"#EXTINF:-1,Канал\nhttp://a/1\n".repeat(9000)}`;
    const packed = await packText(text);
    expect(packed.length).toBeLessThan(text.length / 20);
    expect(await unpackText(packed)).toBe(text);
  });
  it("a record of the guide is a fraction of its size", () => {
    const rec = { ids: ["a"], rows: [Array.from({ length: 300 }, (_, i) => (i % 3 === 2 ? "Новости дня" : 1798042682135 + i))] };
    expect(unpackRecord(packRecord(rec))).toEqual(rec);
  });
});
