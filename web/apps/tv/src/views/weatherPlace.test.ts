import { describe, expect, it } from "vitest";
import { nearbyName, pickPlace } from "./HomeStatus";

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

describe("the city in the interface's language", () => {
  it("takes the name of the same place within half a degree, else none", () => {
    const tashkent = { lat: 41.31, lon: 69.28 };
    const results = [
      { name: "Ташкент", latitude: 54.2, longitude: 60.1 },
      { name: "Ташкент", latitude: 41.26, longitude: 69.21 },
    ];
    expect(nearbyName(results, tashkent)).toBe("Ташкент");
    expect(nearbyName([{ name: "Самара", latitude: 53.2, longitude: 50.1 }], tashkent)).toBeNull();
    expect(nearbyName(undefined, tashkent)).toBeNull();
    expect(nearbyName([{ latitude: 41.3, longitude: 69.3 }], tashkent)).toBeNull();
  });
});
