/*
 * The row of recently watched channels on the Samsung home screen (SkMateIPTV.Preview, only in the -wifi package).
 * The app hands the row over in the launch request (src/state/homeRow.ts); it is kept in the app's own folder, because
 * the TV also starts this service by itself, about every ten minutes, and then the last row is given once more.
 * It gives the row to the TV and ends at once: the TV shows it once the service is gone. What the TV answered is left in
 * a second file for the settings of the app, and told to it by a message. Written for the Node of Tizen 3 (4.4), without dependencies.
 */
"use strict";
var fs = require("fs");
var MAX = 65536;
var END_MS = 20000;
var WAIT_MS = 3000;
var END_AFTER_MS = 500; // the TV shows the row once the service is gone, and is given a moment to keep it first
var ran = false;

function end() { try { tizen.application.getCurrentApplication().exit(); } catch (e) { /* the system ends it */ } } // eslint-disable-line no-undef
function file(name) {
  var at = typeof __filename === "string" ? __filename.indexOf("/res/wgt/") : -1;
  return at < 0 ? "" : __filename.slice(0, at) + "/data/" + name;
}
function say(text) {
  var line = Date.now() + " " + text;
  try { fs.writeFileSync(file("skmate-row-answer.txt"), line); } catch (e) { /* only for the settings */ }
  try {
    var own = tizen.application.getCurrentApplication().appInfo.packageId; // eslint-disable-line no-undef
    tizen.messageport.requestRemoteMessagePort(own + ".SkMate", "skmate-row").sendMessage([{ key: "answer", value: line }]); // eslint-disable-line no-undef
  } catch (e) { /* the app is not there to hear it */ }
}
function failed(e) { say(String((e && (e.name || e.message)) || "error").slice(0, 60)); end(); }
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
function count(json) {
  var n = 0, s = JSON.parse(json).sections;
  for (var i = 0; i < s.length; i++) n += (s[i].tiles || []).length;
  return n;
}
function run() {
  if (ran) return;
  ran = true;
  setTimeout(end, END_MS);
  var json = given(), to = file("skmate-row.json");
  if (good(json)) { try { fs.writeFileSync(to, json); } catch (e) { /* given now all the same */ } }
  else { try { json = String(fs.readFileSync(to, "utf8")); } catch (e) { json = ""; } }
  if (!good(json)) { say("empty"); end(); return; }
  try { webapis.preview.setPreviewData(json, function () { say("ok " + count(json)); setTimeout(end, END_AFTER_MS); }, failed); } catch (e) { failed(e); } // eslint-disable-line no-undef
}
// The request is there in onRequest only (Samsung's own sample reads it there): read in onStart, an older TV has none yet,
// and the service ended without a row. A start that no request follows gives the last row again.
module.exports.onStart = function () { setTimeout(run, WAIT_MS); };
module.exports.onRequest = run;
module.exports.onStop = module.exports.onExit = function () { /* nothing is left open */ };
