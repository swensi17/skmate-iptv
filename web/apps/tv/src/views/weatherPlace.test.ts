import { describe, expect, it } from "vitest";
import { pickPlace } from "./HomeStatus";

const at = (city: string, lat = 1, lon = 2) => ({ city, lat, lon });

describe("pickPlace", () => {
  it("takes the city most services agree on", () => {
    expect(pickPlace([at("Moscow", 55), at("Ivanovo", 57), at("ivanovo ", 57.1), null])?.lat).toBe(57);
  });
  it("on a tie keeps the earlier service", () => {
    expect(pickPlace([null, at("Tashkent", 41), at("Moscow", 55)])?.city).toBe("Tashkent");
  });
  it("one answer is enough, none gives null", () => {
    expect(pickPlace([null, null, at("Kazan")])?.city).toBe("Kazan");
    expect(pickPlace([null, null])).toBeNull();
  });
});
