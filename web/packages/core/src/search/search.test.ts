import { describe, expect, it } from "vitest";
import {
  QueryVariants, MAX_VARIANTS, Rank, SearchIndex, damerauLevenshtein, hasCyrillic, normalize, score, searchBy, stem, swapped, toCyrillic, toLatin,
} from "./index";

// The cases mirror SmartSearchTest.kt of the Android app: both must agree.
describe("normalize", () => {
  it("folds case, ё, accents and apostrophes", () => {
    expect(normalize("  ПЕРВЫЙ   Канал ")).toBe("первый канал");
    expect(normalize("Ёлка")).toBe("елка");
    expect(normalize("Café")).toBe("cafe");
    expect(normalize("O‘zbekiston")).toBe("ozbekiston");
    expect(normalize("TV-1000")).toBe("tv 1000");
    expect(normalize("Йошкар-Ола")).toBe("йошкар ола");
    expect(normalize("Ўзбекистон")).toBe("ўзбекистон");
    expect(normalize("--- ")).toBe("");
  });
});

describe("layouts", () => {
  it("recognises a wrong layout", () => {
    expect(swapped("ntktrfyfk")).toBe("телеканал");
    expect(swapped("rjvtlbz")).toBe("комедия");
    expect(swapped("вшысщмукн")).toBe("discovery");
    expect(swapped("1234")).toBeNull();
  });
  it("transliterates both ways", () => {
    expect(toLatin("кино")).toBe("kino");
    expect(toLatin("харкив")).toBe("kharkiv");
    expect(toLatin("хоразм", true)).toBe("xorazm");
    expect(toCyrillic("kino")).toBe("кино");
    expect(toCyrillic("shou")).toBe("шоу");
    expect(toCyrillic("toshkent", true)).toBe("тошкент");
    expect(toCyrillic("hayot", true)).toBe("ҳаёт");
    expect(hasCyrillic("ўзбек")).toBe(true);
  });
});

describe("QueryVariants", () => {
  it("starts with the typed text and stays bounded", () => {
    const v = QueryVariants.of("Ntktrfyfk");
    expect(v.typed).toBe("ntktrfyfk");
    expect(v.all).toContain("телеканал");
    expect(v.all.length).toBeLessThanOrEqual(MAX_VARIANTS);
    expect(new Set(v.all).size).toBe(v.all.length);
    expect(QueryVariants.of("   ").all).toEqual([]);
  });
  it("covers transliteration", () => {
    expect(QueryVariants.of("kino").all).toContain("кино");
    expect(QueryVariants.of("КИНО").all).toContain("kino");
  });
});

describe("rank", () => {
  const s = (name: string, q: string) => score(normalize(name), QueryVariants.of(q).all);
  it("orders exact, prefix, word prefix, substring", () => {
    expect(s("Disc", "disc")).toBe(Rank.EXACT);
    expect(s("Discovery Channel", "disc")).toBe(Rank.PREFIX);
    expect(s("Animal Discovery", "disc")).toBe(Rank.WORD_PREFIX);
    expect(s("Nordisc", "disc")).toBe(Rank.SUBSTRING);
    expect(s("Sports", "disc")).toBeNull();
  });
  it("matches across layout and case", () => {
    expect(s("ПЕРВЫЙ КАНАЛ HD", "gthdsq")).toBe(Rank.PREFIX);
    expect(s("Кино ТВ", "KINO")).toBe(Rank.PREFIX);
    expect(s("Ёлки", "елки")).toBe(Rank.EXACT);
  });
  it("allows one typo from four letters, two from eight", () => {
    expect(s("Discovery", "dsicovery")).toBe(Rank.FUZZY);
    expect(s("Discovery Channel", "discovry")).toBe(Rank.FUZZY);
    expect(s("National Geographic", "natinoal geografic")).toBe(Rank.FUZZY);
    expect(s("Sport", "spot")).toBe(Rank.FUZZY);
    expect(s("Sport", "spxt")).toBeNull();
    expect(s("Discovery", "dxxcovery")).toBe(Rank.FUZZY);
    expect(s("Discovery", "dxxxovery")).toBeNull();
  });
  it("ranks multi-word prefixes", () => {
    expect(s("Discovery Channel HD", "disc ch")).toBe(Rank.WORD_PREFIX);
    expect(s("Discovery Channel HD", "ch disc")).toBe(Rank.WORD_PREFIX);
  });
  it("computes Damerau-Levenshtein distance", () => {
    expect(damerauLevenshtein("abc", "abc")).toBe(0);
    expect(damerauLevenshtein("abc", "acb")).toBe(1);
    expect(damerauLevenshtein("abc", "abcd")).toBe(1);
    expect(damerauLevenshtein("kitten", "sittin")).toBe(2);
    expect(damerauLevenshtein("abcdef", "xbcdyf", 1)).toBe(2);
  });
});

describe("searchBy", () => {
  const items = ["Nordisc", "Discovery", "Animal Discovery", "Sports"].map((name) => ({ name }));
  it("puts better matches first and keeps ties in order", () => {
    expect(searchBy(items, "disc", (i) => i.name).map((r) => r.item.name)).toEqual(["Discovery", "Animal Discovery", "Nordisc"]);
  });
});

describe("SearchIndex", () => {
  it("gives the same answer as a one-off search, repeatedly", () => {
    const items = ["Nordisc", "Discovery", "Animal Discovery", "Sports"].map((name) => ({ name }));
    const index = new SearchIndex(items, (i) => i.name);
    const expected = searchBy(items, "disc", (i) => i.name).map((r) => r.item.name);
    expect(index.search("disc").map((r) => r.item.name)).toEqual(expected);
    expect(index.search("disc").map((r) => r.item.name)).toEqual(expected);
    expect(index.search("disc", 1)).toHaveLength(1);
    expect(index.search("   ")).toEqual([]);
  });
});

describe("SearchIndex.searchSliced", () => {
  const names = Array.from({ length: 3000 }, (_, i) => (i % 7 === 0 ? `Бокс ТВ ${i}` : `Канал ${i}`));
  it("gives the same answer as search, and lets the screen breathe on the way", async () => {
    const idx = new SearchIndex(names, (n) => n);
    let pauses = 0;
    const got = await idx.searchSliced("бокс", async () => { pauses++; }, { sliceMs: 0 });
    expect(got?.map((r) => r.item)).toEqual(idx.search("бокс").map((r) => r.item));
    expect(pauses).toBeGreaterThan(10);
  });
  it("stops with null when another query was asked meanwhile", async () => {
    const idx = new SearchIndex(names, (n) => n);
    let stop = false;
    const got = await idx.searchSliced("бокс", async () => { stop = true; }, { sliceMs: 0, cancelled: () => stop });
    expect(got).toBeNull();
  });
});

describe("every alphabet, endings and digits", () => {
  const names = ["الجزيرة الإخبارية", "स्टार प्लस", "স্টার জলসা", "ഏഷ്യാനെറ്റ് ന്യൂസ്", "CCTV-4 中文国际", "NHK総合", "KBS 한국방송", "כאן 11", "Матч! Футбол 1", "Новости 24", "Movie Box", "Noticias Telemundo"];
  const find = (q: string) => searchBy(names, q, (x) => x).map((r) => r.item);
  it("keeps the letters of scripts without upper and lower case", () => {
    expect(normalize("中央电视台 新闻")).toBe("中央电视台 新闻");
    expect(normalize("स्टार प्लस")).toBe("स्टार प्लस");
    expect(normalize("NHK総合!")).toBe("nhk総合");
  });
  it("finds names in Arabic, Hindi, Bengali, Malayalam, Chinese, Japanese, Korean and Hebrew", () => {
    expect(find("الجزيرة")).toEqual(["الجزيرة الإخبارية"]);
    expect(find("اخبارية")).toEqual(["الجزيرة الإخبارية"]); // without the hamza, as typed
    expect(find("स्टार")).toEqual(["स्टार प्लस"]);
    expect(find("জলসা")).toEqual(["স্টার জলসা"]);
    expect(find("ന്യൂസ്")).toEqual(["ഏഷ്യാനെറ്റ് ന്യൂസ്"]);
    expect(find("中文")).toEqual(["CCTV-4 中文国际"]);
    expect(find("総合")).toEqual(["NHK総合"]);
    expect(find("한국")).toEqual(["KBS 한국방송"]);
    expect(find("כאן")).toEqual(["כאן 11"]);
  });
  it("reads other scripts' digits and full-width letters as plain ones", () => {
    expect(normalize("قناة ٢٤")).toBe("قناه 24");
    expect(normalize("ＮＨＫ")).toBe("nhk");
  });
  it("finds a word typed with another ending", () => {
    expect(find("футбола")).toEqual(["Матч! Футбол 1"]);
    expect(find("новостей")).toEqual(["Новости 24"]);
    expect(find("movies")).toEqual(["Movie Box"]);
    expect(find("noticia")).toEqual(["Noticias Telemundo"]);
    expect(stem("кот")).toBe("кот"); // a short word is compared whole
  });
});
