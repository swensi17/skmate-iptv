// Только в проверочной сборке.
window.__mark = (name, data = "") => window.skmateHost.ask("check_mark", { name, data: String(data) });
addEventListener("error", (e) => window.__mark("jserror", e.message));
addEventListener("unhandledrejection", (e) => window.__mark("jserror", String(e.reason)));
window.__mark("script");
