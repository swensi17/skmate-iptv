import { describe, expect, it } from "vitest";
import { utf8, adultResetLeftAfter, ADULT_RESET_MS, ADULT_RESET_TICK_MS, hashPin, isAdultCategory, isAdultChannel, sha256Hex, validPin, verifyPin, visibleTo } from "./parental";

// The cases of the Android app's AdultCategoryClassifierTest, so both apps hide the same categories.
describe("isAdultCategory", () => {
  it("recognizes common provider adult category names", () => {
    for (const name of ["ADULT", "UK | Adults 18+", "XXX Movies", "Erotik", "Für Erwachsene", "Para Adultos", "Dla dorosłych", "Для взрослых", "للكبار", "成人频道", "성인"]) {
      expect(isAdultCategory(name), name).toBe(true);
    }
  });
  it("does not classify adult swim or ordinary categories as adult", () => {
    for (const name of ["Adult Swim", "US | Adult-Swim HD", "Kids", "Family Movies", "Channel 18", "Sports +1", ""]) {
      expect(isAdultCategory(name), name).toBe(false);
    }
  });
  it("classifies the category names seen on live panels", () => {
    expect(isAdultCategory("18| FOR ADULTS")).toBe(true);
    expect(isAdultCategory("NETFLIX ADULT-SWIM")).toBe(false);
    expect(isAdultCategory("HBO MAX (ADULT SWIM)")).toBe(false);
  });
  it("does not let the adult swim exception mask another marker", () => {
    expect(isAdultCategory("Adult Swim | XXX")).toBe(true);
  });
});

describe("visibleTo", () => {
  const list = [{ group: "Adults 18+" }, { group: "Family Movies" }];
  it("shows a normal profile everything and a kids profile no adult category", () => {
    expect(visibleTo(list, false)).toHaveLength(2);
    expect(visibleTo(list, true)).toEqual([{ group: "Family Movies" }]);
  });
});

describe("sha256Hex", () => {
  it("matches the standard test vectors", () => {
    expect(sha256Hex(new TextEncoder().encode("abc"))).toBe("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    expect(sha256Hex(new TextEncoder().encode("a".repeat(1000)))).toBe("41edece42d63e8d9bf515a9ba6932e1c20cbc9f5a5d134645adb5db1b9737ea3");
  });
});

describe("PIN", () => {
  const salt = new Uint8Array([1, 2, 3, 4, 5, 6, 7, 8]);
  it("is stored as the Android app stores it: salt:sha256(salt+pin), hex", () => {
    // The expected value is Python's hashlib on the same bytes, computed apart from this code.
    expect(hashPin("1234", salt)).toBe("0102030405060708:ca5a65d6cd9d88cc63703811a33307250272e3d8c9f515e55dce92b005966632");
  });
  it("opens with the right PIN only", () => {
    const stored = hashPin("2468");
    expect(verifyPin("2468", stored)).toBe(true);
    expect(verifyPin("2469", stored)).toBe(false);
  });
  it("uses a fresh salt each time", () => {
    expect(hashPin("2468")).not.toBe(hashPin("2468"));
  });
  it("opens a profile without a PIN, and never a damaged one", () => {
    expect(verifyPin("0000", undefined)).toBe(true);
    expect(verifyPin("1234", "broken")).toBe(false);
    expect(verifyPin("1234", "zz:00")).toBe(false);
  });
  it("is 4 to 6 digits", () => {
    expect(["1234", "123456"].map(validPin)).toEqual([true, true]);
    expect(["123", "1234567", "12a4", ""].map(validPin)).toEqual([false, false, false, false]);
  });
});

describe("adult groups and channels named in other words", () => {
  it("knows the Russian and other names providers give the 18+ groups", () => {
    for (const g of ["Эротика", "Эротические", "Эротичекие", "Клубничка", "Порно", "Порнуха", "Секс", "ХХХ", "XXX 18+", "Для дорослих", "Еротика",
      "Hentai", "NSFW", "Erotika", "Eroticheskie", "Pornos", "Kattalar uchun", "Ересектерге"]) {
      expect(isAdultCategory(g), g).toBe(true);
    }
  });
  it("leaves ordinary groups alone", () => {
    for (const g of ["Кино", "Детские", "Познавательные", "Музыка", "Развлекательные", "Ночные новости", "Adult Swim"]) {
      expect(isAdultCategory(g), g).toBe(false);
    }
  });
  it("hides an adult channel put in an ordinary group, by its own name", () => {
    for (const n of ["Playboy TV", "PlayboyTV HD", "Brazzers TV Europe", "Русская ночь", "О-ля-ля", "Шалун HD", "Penthouse Gold", "Dorcel TV HD", "Erotic HD 18+", "Eroxxx HD"]) {
      expect(isAdultChannel(n), n).toBe(true);
    }
    for (const n of ["Первый канал", "СТС", "Ночной Гость (2024)", "Sex Education", "TLC", "Дом кино"]) {
      expect(isAdultChannel(n), n).toBe(false);
    }
    const all = [{ group: "Кино", name: "Playboy TV" }, { group: "Кино", name: "Дом кино" }, { group: "Эротика", name: "Канал" }];
    expect(visibleTo(all, true).map((c) => c.name)).toEqual(["Дом кино"]);
    expect(visibleTo(all, false)).toHaveLength(3);
  });
});

describe("18+ PIN reset", () => {
  it("counts down by app-on time only, a jump counting for no more than one step", () => {
    expect(adultResetLeftAfter(ADULT_RESET_MS, 60_000)).toBe(ADULT_RESET_MS - 60_000);
    expect(adultResetLeftAfter(ADULT_RESET_MS, 48 * 3_600_000)).toBe(ADULT_RESET_MS - ADULT_RESET_TICK_MS);
    expect(adultResetLeftAfter(ADULT_RESET_MS, -3_600_000)).toBe(ADULT_RESET_MS);
    expect(adultResetLeftAfter(1000, ADULT_RESET_TICK_MS)).toBe(0);
  });
  it("needs a whole day of steps", () => {
    let left = ADULT_RESET_MS, steps = 0;
    while (left > 0) { left = adultResetLeftAfter(left, ADULT_RESET_TICK_MS); steps++; }
    expect(steps).toBe(ADULT_RESET_MS / ADULT_RESET_TICK_MS);
  });
});

describe("a TV without TextEncoder (Tizen 2.4)", () => {
  it("writes UTF-8 as TextEncoder does", () => {
    for (const x of ["1234", "", "é€", "я😀z"]) expect(Array.from(utf8(x))).toEqual(Array.from(new TextEncoder().encode(x)));
  });
  it("still hashes and checks a PIN", () => {
    const saved = (globalThis as { TextEncoder?: unknown }).TextEncoder;
    (globalThis as { TextEncoder?: unknown }).TextEncoder = undefined;
    try {
      const stored = hashPin("2468");
      expect(verifyPin("2468", stored)).toBe(true);
      expect(verifyPin("1111", stored)).toBe(false);
    } finally { (globalThis as { TextEncoder?: unknown }).TextEncoder = saved; }
  });
});
