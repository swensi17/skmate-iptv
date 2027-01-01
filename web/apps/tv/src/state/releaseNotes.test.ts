import { describe, expect, it } from "vitest";
import { boldPieces, fetchNotes, readNotes } from "./releaseNotes";

const words = (s: string) => readNotes(s).map((l) => l.text);

describe("what a release says in the update window", () => {
  it("keeps what is new and nothing of the files, the sums and the links", () => {
    const body = "# SkMate IPTV 2.9.34\n\n## Что нового\n\n- плеер [легче](https://x.y/z)\n- **звук** на `samsung`\n- всё: https://github.com/swensi17\n\n## Какой файл скачать\n\n- `SkMate.wgt` sha-256: " + "ab".repeat(32);
    expect(readNotes(body)).toEqual([{ kind: "point", text: "плеер легче" }, { kind: "point", text: "**звук** на samsung" }]);
  });
  it("gives an older release without such a section everything but the files", () => {
    expect(readNotes("## Плеер\n- звук\n## Файлы\n- a.wgt\n## Samsung\n- меню")).toEqual([
      { kind: "heading", text: "Плеер" }, { kind: "point", text: "звук" }, { kind: "heading", text: "Samsung" }, { kind: "point", text: "меню" }]);
  });
  it("reads the plain lines of the changelog", () => {
    expect(words("- первый запуск быстрее\n- меню поверх списка")).toEqual(["первый запуск быстрее", "меню поверх списка"]);
  });
  it("drops pictures, tags and bare addresses, and leaves no brackets behind", () => {
    expect(words("![значок](a.svg)\n<img src=\"x\">\nсайт <https://skmate.uz>\n\nhttps://t.me/x")).toEqual(["сайт"]);
    expect(words("[![a](b)](c)")).toEqual([]);
  });
  it("cuts bold pieces; a mark without its pair is plain", () => {
    expect(boldPieces("**a** b")).toEqual([{ text: "a", bold: true }, { text: " b", bold: false }]);
    expect(boldPieces("a ** b")).toEqual([{ text: "a ** b", bold: false }]);
  });
  it("asks GitHub once, and says nothing when nobody answers", async () => {
    let asked = 0;
    const open = (async () => { asked++; return new Response(JSON.stringify({ body: "- новое" })); }) as unknown as typeof fetch;
    expect(await fetchNotes("9.1.1", open)).toHaveLength(1);
    expect(await fetchNotes("9.1.1", open)).toHaveLength(1);
    expect(asked).toBe(1);
    expect(await fetchNotes("9.1.2", (async () => { throw new Error("net"); }) as unknown as typeof fetch)).toEqual([]);
  });
});
