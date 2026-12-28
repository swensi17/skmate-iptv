/*
 * The row of recently watched channels on the Samsung home screen (SkMateIPTV.Preview, only in the -wifi package).
 * The app hands the row over in the launch request (src/state/homeRow.ts); it is kept in the app's own folder, because
 * the TV also starts this service by itself, about every ten minutes, and then the last row is given once more.
 * It gives the row to the TV and ends at once. Written for the Node of Tizen 3 (4.4), without dependencies.
 */
"use strict";
var fs = require("fs");
var MAX = 65536;
var END_MS = 20000;
var ran = false;

function end() { try { tizen.application.getCurrentApplication().exit(); } catch (e) { /* the system ends it */ } } // eslint-disable-line no-undef
function file() {
  var at = typeof __filename === "string" ? __filename.indexOf("/res/wgt/") : -1;
  return at < 0 ? "" : __filename.slice(0, at) + "/data/skmate-row.json";
}
/** The row from the app, or "" when the TV itself or another app started the service. */
function given() {
  try {
    var me = tizen.application.getCurrentApplication(), r = me.getRequestedAppControl(); // eslint-disable-line no-undef
    var from = r.callerAppId, own = me.appInfo && me.appInfo.packageId;
    if (from && own && String(from).split(".")[0] !== own) return "";
    var data = r.appControl.data;
    for (var i = 0; i < data.length; i++) if (data[i].key === "skmate-row") return String(data[i].value[0]);
  } catch (e) { /* no request */ }
  return "";
}
function good(json) {
  try { return json.length <= MAX && Array.isArray(JSON.parse(json).sections); } catch (e) { return false; }
}
function run() {
  if (ran) return;
  ran = true;
  setTimeout(end, END_MS);
  var json = given(), to = file();
  if (good(json)) { try { fs.writeFileSync(to, json); } catch (e) { /* given now all the same */ } }
  else { try { json = String(fs.readFileSync(to, "utf8")); } catch (e) { json = ""; } }
  if (!good(json)) { end(); return; }
  try { webapis.preview.setPreviewData(json, end, end); } catch (e) { end(); } // eslint-disable-line no-undef
}
module.exports.onStart = run;
module.exports.onRequest = run;
module.exports.onStop = module.exports.onExit = function () { /* nothing is left open */ };
