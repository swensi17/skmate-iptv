// The service of the home screen's row, the very file the TV runs, with a stand-in for `tizen` and `webapis`.
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { readFileSync } from "node:fs";
import vm from "node:vm";
import { parse } from "acorn";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { PREVIEW_FILE, previewService, qrConfig } from "./qr.mjs";

const code = previewService(), ROW = JSON.stringify({ sections: [{ title: "a", tiles: [] }] });
let root;
beforeEach(() => { vi.useFakeTimers(); root = fs.mkdtempSync(path.join(os.tmpdir(), "skrow-")); fs.mkdirSync(path.join(root, "data")); });
afterEach(() => { vi.useRealTimers(); fs.rmSync(root, { recursive: true, force: true }); });
function start(row, { from = "SkMateIPTV.SkMate", preview, asked = true } = {}) {
  let ready = false, early = null;
  const set = { exits: 0, rows: [], told: [] }, module = { exports: {} };
  const request = row === null ? null : { callerAppId: from, appControl: { data: [{ key: "skmate-row", value: [row] }] } };
  const tizen = { messageport: { requestRemoteMessagePort: (app, port) => ({ sendMessage: (d) => { set.told.push([app, port, d[0].value]); } }) }, application: { getCurrentApplication: () => ({ appInfo: { packageId: "SkMateIPTV" }, exit: () => { set.exits++; }, getRequestedAppControl: () => (ready ? early : null) }) } };
  const webapis = { preview: preview ?? { setPreviewData: (json, ok) => { set.rows.push(json); ok(); } } };
  vm.runInThisContext(`(function (module, exports, require, tizen, webapis, __filename) {${code}\n})`)(module, module.exports, () => fs, tizen, webapis, `${root.replace(/\\/g, "/")}/res/wgt/service/preview.js`);
  early = request; // the TV hands the request over after onStart
  module.exports.onStart();
  const before = set.rows.length + set.exits;
  ready = true;
  if (asked) { module.exports.onRequest(); vi.advanceTimersByTime(500); }
  return Object.assign(set, { before });
}

describe("the service of the home screen's row", () => {
  it("gives the row once and ends; started by the TV it gives the last one again", () => {
    expect(start(ROW)).toMatchObject({ rows: [ROW], exits: 1 });
    expect(start(null)).toMatchObject({ rows: [ROW], exits: 1 });
  });
  it("waits for the request, and without one gives the last row", () => {
    expect(start(ROW).before).toBe(0);
    const set = start(null, { asked: false });
    expect(set.exits).toBe(0);
    vi.advanceTimersByTime(3_500);
    expect(set).toMatchObject({ rows: [ROW], exits: 1 });
  });
  it("leaves the TV's answer for the settings", () => {
    const answer = () => fs.readFileSync(path.join(root, "data/skmate-row-answer.txt"), "utf8");
    start(ROW);
    expect(answer()).toMatch(/^\d+ ok 0$/);
    expect(start(ROW).told).toEqual([["SkMateIPTV.SkMate", "skmate-row", expect.stringMatching(/^\d+ ok 0$/)]]);
    start(JSON.stringify({ sections: [{ tiles: [{}, {}] }] }));
    expect(answer()).toMatch(/^\d+ ok 2$/);
    start(ROW, { preview: { setPreviewData: (_, _ok, no) => no({ name: "NotSupportedError" }) } });
    expect(answer()).toMatch(/^\d+ NotSupportedError$/);
  });
  it("takes no row from another app, and none that is broken", () => {
    expect(start(ROW, { from: "Other.App" })).toMatchObject({ rows: [], exits: 1 });
    for (const bad of ["{", "null", "{}", `{"sections":[],"x":"${"a".repeat(70000)}"}`]) expect(start(bad)).toMatchObject({ rows: [], exits: 1 });
  });
  it("ends on a TV without the row, and when the TV never answers", () => {
    expect(start(ROW, { preview: {} })).toMatchObject({ exits: 1 });
    const set = start(ROW, { preview: { setPreviewData: () => undefined } });
    expect(set.exits).toBe(0);
    vi.advanceTimersByTime(20_000);
    expect(set.exits).toBe(1);
  });
  it("is old plain JavaScript, named in config.xml of the package with the service only", () => {
    parse(code, { ecmaVersion: 5 });
    const plain = readFileSync(new URL("config.xml", import.meta.url), "utf8"), config = qrConfig(plain);
    expect(config).toContain('<tizen:service id="SkMateIPTV.Preview" auto-restart="false">');
    expect(config).toContain(`<tizen:content src="${PREVIEW_FILE}"/>`);
    expect(config).toContain('key="http://samsung.com/tv/metadata/use.preview" value="bg_service"');
    expect(config).toContain('<tizen:src name="index.html" reload="disable"/>');
    expect(config.indexOf("SkMateIPTV.Preview")).toBeLessThan(config.indexOf("SkMateIPTV.Service"));
    expect(plain).not.toMatch(/use\.preview|app-control/);
  });
});
