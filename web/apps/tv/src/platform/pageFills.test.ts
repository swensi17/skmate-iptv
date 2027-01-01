import { readFileSync } from "node:fs";
import { runInNewContext } from "node:vm";
import { expect, it } from "vitest";

const page = readFileSync(new URL("../../index.html", import.meta.url), "utf8");
const fills = /<script data-fills>([\s\S]*?)<\/script>/.exec(page)?.[1] ?? "";

it("the page brings Promise.allSettled to a browser before Chrome 76, ahead of every other script", async () => {
  expect(page.indexOf("<script data-fills>")).toBe(page.indexOf("<script"));
  const said = await (runInNewContext(
    `Promise.allSettled = undefined; var window = this; ${fills}; Promise.allSettled([Promise.resolve(1), Promise.reject("no"), 3]).then(function (r) { return JSON.stringify(r); })`, {},
  ) as Promise<string>);
  expect(JSON.parse(said)).toEqual([{ status: "fulfilled", value: 1 }, { status: "rejected", reason: "no" }, { status: "fulfilled", value: 3 }]);
});
