import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { keepsPackage, packageMark } from "./packageMark.mjs";

let dir;
const put = (name, text) => writeFileSync(join(dir, name), text);
const page = (build) => `<body>\n<script>window.__SKMATE_EMBEDDED__={"build":${build}};window.__SKMATE_EMBEDDED_OLD__={};</script>\n<script src="shell.js"></script>\n</body>`;
beforeEach(() => {
  dir = mkdtempSync(join(tmpdir(), "skmate-mark-"));
  put("index.html", page(1));
  put("appinfo.json", '{"id":"x","version":"2.9.17"}');
  for (const n of ["shell.js", "nacl.min.js", "icon.png", "icon-large.png", "splash.png"]) put(n, n);
});
afterEach(() => rmSync(dir, { recursive: true, force: true }));

describe("what the Homebrew Channel offers", () => {
  it("a new build of the app alone leaves the package's mark as it is", () => {
    const was = packageMark(dir);
    put("index.html", page(2).replace(/\n/g, "\r\n"));
    put("appinfo.json", '{\r\n"id":"x","version":"2.9.18"}');
    expect(packageMark(dir)).toBe(was);
  });
  it("a changed shell, card, page or picture changes it", () => {
    const was = packageMark(dir);
    for (const [name, text] of [["shell.js", "new"], ["appinfo.json", '{"id":"x","version":"2.9.17","a":1}'], ["index.html", `${page(1)}<p>`], ["icon.png", "new"]]) {
      put(name, text);
      expect(packageMark(dir), name).not.toBe(was);
    }
  });
  it("a service, and a change in it, change it: only an install brings the service", () => {
    const service = join(dir, "service"), was = packageMark(dir, service);
    mkdirSync(service);
    put("service/server.js", "one");
    const one = packageMark(dir, service);
    put("service/server.js", "two");
    expect(new Set([was, one, packageMark(dir, service)]).size).toBe(3);
    expect(was).toBe(packageMark(dir));
  });
  it("the package offered stays only when it is the same and really there", () => {
    const last = { version: "2.9.17", mark: "m" };
    expect(keepsPackage(last, "m", dir)).toBe(false); // no package on the site
    put("manifest.json", '{"version":"2.9.17"}');
    put("SkMate-IPTV-webos-v2.9.17.ipk", "ipk");
    expect(keepsPackage(last, "m", dir)).toBe(true);
    expect(keepsPackage(last, "other", dir)).toBe(false);
    expect(keepsPackage(last, "m", dir, true)).toBe(false);
    expect(keepsPackage(null, "m", dir)).toBe(false);
    put("manifest.json", '{"version":"2.9.16"}');
    expect(keepsPackage(last, "m", dir)).toBe(false);
  });
});
