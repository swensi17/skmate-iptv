import { describe, expect, it } from "vitest";
import { fetchPast, PAST_MAX, pastOf } from "./pastBuilds";

const sha = (n: number) => String(n).padStart(40, "a");
const commits = ["сборка 2.9.20", "сборка 2.9.19", "сборка 2.9.18", "сборка 2.9.17", "сборка 2.9.16 с группами", "сборка 2.9.16", "страница легче", "сборка 2.9.15"]
  .map((message, i) => ({ sha: sha(i), commit: { message } }));

describe("versions to go back to (#5011)", () => {
  it("offers the one before and those before it, down to the package's own", () => {
    expect(pastOf(commits, "2.9.20", "2.9.15").map((p) => p.version)).toEqual(["2.9.19", "2.9.18", "2.9.17", "2.9.16"]);
    expect(pastOf(commits, "2.9.20", "2.9.17").map((p) => p.version)).toEqual(["2.9.19", "2.9.18"]);
  });
  it("takes the last build of a version, from its own commit", () => {
    expect(pastOf(commits, "2.9.17", "2.9.15")[0]?.bases[0]).toBe(`https://raw.githubusercontent.com/swensi17/skmate-tv/${sha(4)}/`);
  });
  it("is no longer than a screen and stands anything for an answer", () => {
    expect(pastOf(Array.from({ length: 30 }, (_, i) => ({ sha: sha(i), commit: { message: `сборка 2.8.${40 - i}` } })), "2.9.0", "1.0.0")).toHaveLength(PAST_MAX);
    expect(pastOf({ message: "rate limit" }, "2.9.20", "1.0.0")).toEqual([]);
    expect(pastOf([{ sha: "../x", commit: { message: "сборка 2.9.1" } }, null], "2.9.20", "1.0.0")).toEqual([]);
  });
  it("tells no answer from no versions", async () => {
    expect(await fetchPast("2.9.20", "2.9.1", false, (async () => new Response("", { status: 403 })) as unknown as typeof fetch)).toBeNull();
  });
});
