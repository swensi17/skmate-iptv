import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";
import { lanPage } from "./page.mjs";

const at = (p) => fileURLToPath(new URL(p, import.meta.url));

describe("the page and the service of the home network", () => {
  it("pass their own checks, a script that also runs on the old Nodes of the TVs", () => {
    expect(execFileSync(process.execPath, ["--no-deprecation", at("../webos/service/check.js")], { encoding: "utf8" })).toMatch(/^ok \d+/m);
  }, 30_000);
  it("the page has all of it inside and one key place, after the #", () => {
    const html = lanPage();
    expect(html).not.toMatch(/\/\*(STYLE|LOGO|CRYPTO)\*\//);
    expect(html.replace(/http:\/\/(server\.com:8080|www\.w3\.org[^"]*)/g, "")).not.toMatch(/https?:\/\/[a-z]/);
    expect(html.length).toBeLessThan(80_000);
  });
  it("the service is named after the app, or the LG packer refuses it", () => {
    const read = (p) => JSON.parse(readFileSync(at(p), "utf8"));
    const id = `${read("../webos/appinfo.json").id}.service`;
    expect([read("../webos/service/package.json").name, read("../webos/service/services.json").id, read("../webos/service/services.json").services[0].name]).toEqual([id, id, id]);
    expect(readFileSync(at("../tizen/config.xml"), "utf8")).not.toContain("tizen:service"); // the ordinary Samsung package has none
  });
});
