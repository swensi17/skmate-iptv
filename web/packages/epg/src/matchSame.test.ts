import { describe, expect, it } from "vitest";
import { AUTO_THRESHOLD, digitRuns, GuideIndex, type GuideCandidate, type Match } from "./match";
import { normalizeForEpg } from "./normalize";

/*
 * The search as it was up to 2.9.32, word for word: the faster one must give every channel the same guide and the same
 * score. Its votes were counted in a Map and sorted whole for each name, its strings compared up to 120 times.
 */
const DIGIT_MISMATCH_CAP = 0.6;
const DIGIT_MISSING_CAP = 0.9;
const same = (a: string[], b: string[]) => a.length === b.length && a.every((v, i) => v === b[i]);
const weakKey = (t: string) => t.length < 2 || /^[0-9]+$/.test(t);
interface Prepared { id: string; normName: string; normId: string; digitsName: string[]; digitsId: string[] }

function jaro(a: string, b: string): number {
  const dist = Math.max(a.length, b.length) / 2 - 1;
  const aM = new Array<boolean>(a.length).fill(false);
  const bM = new Array<boolean>(b.length).fill(false);
  let matches = 0;
  for (let i = 0; i < a.length; i++) {
    const start = Math.max(0, i - Math.floor(dist));
    const end = Math.min(i + Math.floor(dist) + 1, b.length);
    for (let j = start; j < end; j++) {
      if (bM[j] || a[i] !== b[j]) continue;
      aM[i] = true; bM[j] = true; matches++;
      break;
    }
  }
  if (matches === 0) return 0;
  let transpositions = 0;
  let k = 0;
  for (let i = 0; i < a.length; i++) {
    if (!aM[i]) continue;
    while (!bM[k]) k++;
    if (a[i] !== b[k]) transpositions++;
    k++;
  }
  return (matches / a.length + matches / b.length + (matches - transpositions / 2) / matches) / 3;
}

function jaroWinkler(a: string, b: string): number {
  if (a === b) return 1;
  if (a === "" || b === "") return 0;
  const j = jaro(a, b);
  let prefix = 0;
  const max = Math.min(4, a.length, b.length);
  while (prefix < max && a[prefix] === b[prefix]) prefix++;
  return j + prefix * 0.1 * (1 - j);
}


function tokenDice(a: string, b: string): number {
  const ta = new Set(a.split(" "));
  const tb = new Set(b.split(" "));
  if (ta.size === 0 || tb.size === 0) return 0;
  let inter = 0;
  ta.forEach((t) => { if (tb.has(t)) inter++; });
  return (2 * inter) / (ta.size + tb.size);
}

function oldScore(target: string, other: string, otherDigits: string[], dt: string[], floor: number): number {
  if (target === "" || other === "") return 0;
  if (target === other) return 1;
  const cap = same(dt, otherDigits) ? 1 : dt.length > 0 && otherDigits.length > 0 ? DIGIT_MISMATCH_CAP : DIGIT_MISSING_CAP;
  if (cap < floor) return 0;
  return Math.min(cap, Math.max(jaroWinkler(target, other), tokenDice(target, other)));
}

class OldIndex {
  private readonly items: Prepared[] = [];
  private readonly byKey = new Map<string, number[]>();
  private readonly exact = new Map<string, number>();
  constructor(candidates: readonly GuideCandidate[]) {
    candidates.forEach((c, i) => {
      const normName = c.name ? normalizeForEpg(c.name) : "", normId = normalizeForEpg(c.id);
      this.items.push({ id: c.id, normName, normId, digitsName: digitRuns(normName), digitsId: digitRuns(normId) });
      if (normName !== "" && !this.exact.has(normName)) this.exact.set(normName, i);
      for (const text of [normName, normId]) for (const t of text.split(" ")) {
        if (t === "") continue;
        this.add(t, i);
        if (t.length >= 4) this.add(`^${t.slice(0, 3)}`, i);
      }
    });
  }
  private add(key: string, index: number) {
    const list = this.byKey.get(key);
    if (!list) this.byKey.set(key, [index]);
    else if (list[list.length - 1] !== index) list.push(index);
  }
  best(name: string, minScore: number): Match | null {
    const target = normalizeForEpg(name);
    if (target === "") return null;
    const exact = this.exact.get(target);
    if (exact !== undefined) return { id: (this.items[exact] as Prepared).id, score: 1 };
    const votes = new Map<number, number>();
    const tokens = target.split(" ");
    for (const t of tokens) {
      const keys = [weakKey(t) && tokens.length > 1 ? "" : t, t.length >= 4 ? `^${t.slice(0, 3)}` : ""];
      for (const k of keys) {
        if (k === "") continue;
        for (const i of this.byKey.get(k) ?? []) votes.set(i, (votes.get(i) ?? 0) + 1);
      }
    }
    // The candidates sharing the most words come first; far fewer than the guide, but never zero for a real match.
    const ranked = Array.from(votes).sort((x, y) => y[1] - x[1]).slice(0, 120);
    let best: Match | null = null;
    const dt = digitRuns(target);
    for (const [i] of ranked) {
      const it = this.items[i] as Prepared;
      // A score that cannot reach the bar or beat the best so far is not worked out (the string measures are the cost).
      const floor = Math.max(minScore, best?.score ?? 0);
      const byName = it.normName === "" ? 0 : oldScore(target, it.normName, it.digitsName, dt, floor);
      const byId = oldScore(target, it.normId, it.digitsId, dt, floor);
      const score = Math.max(byName, byId);
      if (score >= minScore && (best === null || score > best.score)) best = { id: it.id, score };
      if (score === 1) break;
    }
    return best;
  }
}

/** The same "chance" at every run. */
function dice100(seed: number) {
  let s = seed;
  return (n: number) => { s = (s * 16807) % 2147483647; return s % n; };
}

const WORDS = ("канал телеканал россия первый кино кинохит спорт футбол премиум детский мир наука история музыка новости дом сад звезда экшен комедия драма "
  + "охота рыбалка авто бокс теннис мульт хит ретро рок шансон юмор сериал семья эфир матч арена плюс восток запад tv тв news sport movie music kids world "
  + "premium action nature travel food one two discovery channel cinema max extra плюс о a").split(" ");
const LATIN: Record<string, string> = { а: "a", в: "b", е: "e", к: "k", м: "m", н: "h", о: "o", р: "p", с: "c", т: "t", х: "x" };

function maker(seed: number) {
  const rnd = dice100(seed);
  const plain = () => {
    const n = 1 + rnd(4), out: string[] = [];
    for (let i = 0; i < n; i++) out.push(WORDS[rnd(WORDS.length)] as string);
    if (rnd(10) < 3) out.push(String(1 + rnd(30)));
    return out.join(" ");
  };
  /** As providers write it: marks of quality, countries, time shifts, look-alike letters, a letter lost, words run together. */
  const written = (name: string) => {
    const at = rnd(name.length);
    switch (rnd(14)) {
      case 0: return `${name} HD`;
      case 1: return `${name} HD (orig)`;
      case 2: return `RU| ${name.toUpperCase()} FHD`;
      case 3: return `${name} +${1 + rnd(9)}`;
      case 4: return `${name} ${rnd(12)}`;
      case 5: return `Телеканал ${name}`;
      case 6: return name.replace(/[авекмнорстх]/g, (c) => LATIN[c] ?? c);
      case 7: return name.slice(0, at) + name.slice(at + 1);
      case 8: return name.replace(/ /g, "");
      case 9: return `[UHD] ${name}. 4K`;
      case 10: return name.split(" ").reverse().join(" ");
      case 11: return `${name.slice(0, at)}й${name.slice(at)}`;
      default: return name;
    }
  };
  return { rnd, plain, written };
}

describe("the faster search of a guide channel by name", () => {
  const all = (guide: GuideCandidate[], names: string[], bar: number) => {
    const was = new OldIndex(guide), now = new GuideIndex(guide), other: string[] = [];
    let found = 0;
    for (const n of names) {
      const a = was.best(n, bar), b = now.best(n, bar);
      if (a) found++;
      if (a?.id !== b?.id || a?.score !== b?.score) other.push(`${n}: ${JSON.stringify(a)} -> ${JSON.stringify(b)}`);
    }
    return { found, other };
  };

  it("links every one of thousands of varied names as the old one did", () => {
    const m = maker(7);
    const base = Array.from({ length: 1500 }, m.plain);
    // Some channels of a guide have no name, some an id that says something, some two names.
    const guide = base.map((name, i): GuideCandidate => (i % 9 === 0 ? { id: `${name.replace(/ /g, ".")}.ru` } : { id: i % 4 ? `c${i}` : name.replace(/ /g, "-"), name: i % 5 ? name : m.written(name) }));
    const names = [...base.map(m.written), ...Array.from({ length: 2500 }, () => m.written(m.plain()))];
    for (const bar of [AUTO_THRESHOLD, 0.7]) {
      const r = all(guide, names, bar);
      expect(r.other).toEqual([]);
      expect(r.found).toBeGreaterThan(500);
    }
  }, 60_000);

  it("does the same where one word is in every name, and more than 120 share as many words", () => {
    const guide = Array.from({ length: 700 }, (_, i) => ({ id: `c${i}`, name: `Канал номер ${i} HD` }));
    expect(all(guide, Array.from({ length: 1500 }, (_, i) => `Канал намер ${i}`), AUTO_THRESHOLD).other).toEqual([]);
    expect(all(guide, ["Канал", "канал номер", "нoмер канал 5", "каналы номера 12", "к", "7"], 0.5).other).toEqual([]);
  }, 60_000);

  it("leaves no votes behind for the next name, also when the index grows between searches", async () => {
    const m = maker(11), guide = Array.from({ length: 300 }, (_, i) => ({ id: `c${i}`, name: m.plain() })), now = new GuideIndex(guide);
    const asked = Array.from({ length: 200 }, () => m.written(m.plain()));
    const first = asked.map((n) => now.best(n, 0.7)), fresh = asked.slice().reverse().map((n) => new GuideIndex(guide).best(n, 0.7)).reverse();
    expect(first).toEqual(fresh);
  });
});

describe("cleaning a name", () => {
  const isAlnum = (ch: string) => ch.toLowerCase() !== ch.toUpperCase() || (ch >= "0" && ch <= "9");
  it("keeps and drops the same signs as letter by letter", () => {
    const rnd = dice100(5);
    for (let i = 0; i < 20_000; i++) {
      let s = "ы"; // a letter of no meaning at each end: a country is dropped only there
      for (let k = 0; k < 7; k++) s += String.fromCharCode(rnd(2) ? 32 + rnd(96) : rnd(65_536));
      s += "ы";
      const clean = s.normalize("NFKC").toLowerCase().replace(/[[({][^\])}]*[\])}]/g, " ").replace(/[._\-:|/+]/g, " ");
      const want = Array.from(clean).map((c) => (isAlnum(c) ? c : " ")).join("").split(/\s+/).filter((x) => x !== "" && !/^(hd|sd|hq|lq|4k|8k)$/.test(x)).join(" ");
      expect(normalizeForEpg(s)).toBe(want);
    }
    for (const [raw, name] of [["𐐀𐐨 ТВ", "𐐨𐐨 тв"], ["🎬 Кино🎬Хит", "кино хит"], ["ᴴᴰ Мир", "мир"], ["a\ud800b", "a b"]] as const) expect(normalizeForEpg(raw)).toBe(name);
  });
});
