import { MARKS, WORDS, type Words } from "./keys";
import { TABLE } from "./table";
export type { WordKey, Words } from "./keys";

/** The words for a language tag ("ru", "pt-BR", "zh-Hant"); English where there is none. */
export function wordsFor(tag: string): Words {
  const t = tag.replace("_", "-");
  const low = t.toLowerCase();
  const code = /^zh/.test(low) ? (/tw|hk|mo|hant/.test(low) ? "zh-TW" : "zh-CN") : /^(no|nn)\b/.test(low) ? "nb" : (low.split("-")[0] as string);
  const line = (TABLE[code] || TABLE.en as string).split("|");
  const out = Object.assign({}, MARKS) as unknown as Words;
  WORDS.forEach((k, i) => { out[k] = line[i] as string; });
  return out;
}
