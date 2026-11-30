import { describe, expect, it } from "vitest";

// Node's modules by a computed name: this package is typed for the browser, not for Node.
type Fs = { readFileSync(f: string, e: "utf8"): string };
type Req = ((id: string) => { version: string }) & { resolve(id: string): string };
const node = (name: string) => import(/* @vite-ignore */ `node:${name}`);

// portal.ts repeats compat's Portal with Preact 10's internal field names. If Preact changes them (an update), this
// fails before a dialog silently stops drawing on a TV. The drawing itself is checked in the app (bench in a browser).
describe("createPortal", () => {
  it("uses the internal names of the installed Preact", async () => {
    const { readFileSync } = (await node("fs")) as Fs;
    const require = ((await node("module")) as { createRequire(u: string): Req }).createRequire(import.meta.url);
    const file = require.resolve("preact/compat").replace(/compat\.js$/, "compat.module.js");
    const compat = readFileSync(file, "utf8");
    expect(require("preact/package.json").version).toMatch(/^10\./);
    expect(compat).toMatch(/\.__v;null!==(\w)&&!\1\.__m&&null!==\1\.__;\)\1=\1\.__/);
    expect(compat).toMatch(/__k:\{__m:\w\.__m\}/);
  });
});
