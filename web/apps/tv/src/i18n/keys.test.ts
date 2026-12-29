import { expect, it } from "vitest";
import { KEY_WORD_COUNT, KEY_WORDS } from "./keys";
import { LANGUAGES } from "./languages";

it("names every key in every language, briefly", () => {
  for (const { code } of LANGUAGES) {
    const words = KEY_WORDS[code];
    expect(words.length, code).toBe(KEY_WORD_COUNT);
    for (const w of words) expect(w.length > 0 && w.length <= 64 && !/[—«»]/.test(w), `${code}: ${w}`).toBe(true);
  }
});
