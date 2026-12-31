// Окно прежнего Chromium с кодеками: страницу открывает стенд.
var e = require("electron"), app = e.app, w = null;
process.argv.forEach(function (a) { if (a.indexOf("--user-data-dir=") === 0) app.setPath("userData", a.slice(16)); });
app.on("ready", function () { w = new e.BrowserWindow({ width: 1920, height: 1080, useContentSize: true, show: true, webPreferences: { nodeIntegration: false, webSecurity: false } }); w.loadURL("about:blank"); });
