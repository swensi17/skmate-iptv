import { describe, expect, it } from "vitest";
import { normalize } from "./text";

// The slow reference: what normalize did before the fast path for plain names was added.
const APOSTROPHES = "'’‘ʻʼ`´";
const BREVE = "̆";
const isLetterOrDigit = (ch: string) => ch.toLowerCase() !== ch.toUpperCase() || (ch >= "0" && ch <= "9");
const isMark = (ch: string) => { const c = ch.charCodeAt(0); return (c >= 0x0300 && c <= 0x036f) || (c >= 0x1ab0 && c <= 0x1aff) || (c >= 0x20d0 && c <= 0x20ff); };
function reference(s: string): string {
  const lower = s.toLowerCase().replace(/ё/g, "е");
  const decomposed = lower.normalize("NFD");
  let out = "";
  let pendingSpace = false;
  for (const ch of decomposed) {
    if (isMark(ch)) {
      if (ch === BREVE && out.length > 0) {
        const last = out[out.length - 1];
        if (last === "и") out = out.slice(0, -1) + "й";
        else if (last === "у") out = out.slice(0, -1) + "ў";
      }
      continue;
    }
    if (APOSTROPHES.includes(ch)) continue;
    if (isLetterOrDigit(ch)) { if (pendingSpace && out.length > 0) out += " "; pendingSpace = false; out += ch; } else pendingSpace = true;
  }
  return out;
}

describe("normalize", () => {
  it("keeps the old result for channel names, with and without the fast path", () => {
    const names = [
      "Первый канал HD", "Россия 1 +2", "  Матч!  ТВ  ", "Дискавери Европа (backup) [SD]", "rock'n'roll TV", "BBC One - UK", "Ё-канал",
      "Узбекистан 24", "Ўзбекистон", "Йога & Фитнес", "ТНТ4", "---", "", "a_b.c/d", "Телеканал «Звезда»", "Кино\tПремьера\n", "Pokémon", "İstanbul",
      "Ünal TV", "O‘zbekiston 24", "Беларусь 1/ БТ", "tv-3", "2x2", "Мир 24 `HD`", "Zee+", "日本テレビ", "قناة", "Fußball №1",
    ];
    for (const n of names) expect(normalize(n), JSON.stringify(n)).toBe(reference(n));
  });
  it("agrees on random mixtures of the characters names are made of", () => {
    const alphabet = "abcxyz019 -_.,'`()[]+/&!йёуяЯАбВ \tqЙ";
    let seed = 7;
    const rnd = () => { seed = (seed * 1103515245 + 12345) & 0x7fffffff; return seed; };
    for (let i = 0; i < 3000; i++) {
      let s = "";
      for (let k = rnd() % 14; k > 0; k--) s += alphabet[rnd() % alphabet.length];
      expect(normalize(s), JSON.stringify(s)).toBe(reference(s));
    }
  });
});
