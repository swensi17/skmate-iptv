import { describe, expect, it } from "vitest";
import { fetchPast, pastOf } from "./pastBuilds";

const sha = (n: number) => String(n).padStart(40, "a");
const commits = ["сборка 2.9.20", "сборка 2.9.19", "сборка 2.9.18", "сборка 2.9.17", "сборка 2.9.16 с группами", "сборка 2.9.16", "страница легче", "сборка 2.9.15"]
  .map((message, i) => ({ sha: sha(i), commit: { message } }));
const open = (answers: (url: string) => unknown) => (async (url: string) => {
  const a = answers(url);
  return a === null ? new Response("", { status: 403 }) : new Response(JSON.stringify(a));
}) as unknown as typeof fetch;
const ready = (list: ReturnType<typeof pastOf>) => list.filter((p) => !p.bar).map((p) => p.version);

describe("versions to go back to (#5011)", () => {
  it("offers the one before and those before it, down to the package's own", () => {
    expect(ready(pastOf(commits, "2.9.20", "2.9.15"))).toEqual(["2.9.19", "2.9.18", "2.9.17", "2.9.16"]);
  });
  it("says of those older than the package that they need their own one", () => {
    const list = pastOf(commits, "2.9.20", "2.9.17");
    expect(ready(list)).toEqual(["2.9.19", "2.9.18"]);
    expect(list.filter((p) => p.bar).map((p) => [p.version, p.bar, p.bases.length])).toEqual([["2.9.16", "package", 0], ["2.9.15", "package", 0]]);
  });
  it("lists a release with no build for this TV, and says so", () => {
    const tags = [{ ref: "refs/tags/v2.9.19" }, { ref: "refs/tags/v2.9.14" }, { ref: "refs/tags/v2.9.21" }, null];
    expect(pastOf(commits, "2.9.20", "2.9.1", tags).filter((p) => p.bar)).toEqual([{ version: "2.9.14", bases: [], bar: "file" }]);
  });
  it("takes the last build of a version, from its own commit", () => {
    expect(pastOf(commits, "2.9.17", "2.9.15")[0]?.bases[0]).toBe(`https://raw.githubusercontent.com/swensi17/skmate-tv/${sha(4)}/`);
  });
  it("prefers the release to a later edit of the site written with its number", () => {
    const list = pastOf([{ sha: sha(1), commit: { message: "сайт 2.8.2: удалённо в мастере" } }, { sha: sha(2), commit: { message: "сайт 2.8.2" } }], "2.9.0", "2.7.1");
    expect(list[0]?.bases[0]).toContain(sha(2));
  });
  it("is as long as there are releases and stands anything for an answer", () => {
    expect(pastOf(Array.from({ length: 40 }, (_, i) => ({ sha: sha(i), commit: { message: `сборка 2.8.${40 - i}` } })), "2.9.0", "1.0.0")).toHaveLength(40);
    expect(pastOf({ message: "rate limit" }, "2.9.20", "1.0.0", "x")).toEqual([]);
    expect(pastOf([{ sha: "../x", commit: { message: "сборка 2.9.1" } }, null], "2.9.20", "1.0.0")).toEqual([]);
  });
  it("reads the history page by page to its end", async () => {
    const page = (n: number, size: number) => Array.from({ length: size }, (_, i) => ({ sha: sha(n * 1000 + i), commit: { message: `сборка 2.${9 - n}.${size - i}` } }));
    const list = await fetchPast("2.9.0", "1.0.0", false, open((u) => (/matching-refs/.test(u) ? [] : /page=1$/.test(u) ? page(1, 100) : page(2, 7))));
    expect(list).toHaveLength(107);
  });
  it("shows the pages that came, and tells no answer from no versions", async () => {
    const first = Array.from({ length: 100 }, (_, i) => ({ sha: sha(i), commit: { message: `сборка 2.8.${i}` } }));
    expect(await fetchPast("2.9.0", "1.0.0", false, open((u) => (/page=1$/.test(u) ? first : null)))).toHaveLength(100);
    expect(await fetchPast("2.9.20", "2.9.1", false, open(() => null))).toBeNull();
  });
});
