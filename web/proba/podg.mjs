// первый запуск: мастер и плейлист, затем список экранов
process.env.CDP = "9561"; process.env.AT = "";
const { win, sleep } = await import("./c.mjs"); const w = await win(), L = process.argv[2] ?? "tv";
await w.send("Page.enable"); await w.send("Emulation.setDeviceMetricsOverride", { width: 1920, height: 1080, deviceScaleFactor: 1, mobile: false });
await w.send("Page.navigate", { url: "http://127.0.0.1:5231/?msx=1&layout=tv" }); await sleep(9000);
for (const x of ["terms-accept", "sw-next", "sw-next", "sw-design-skmate", "sw-card-profile", "sw-next", "sw-card-type", "sw-kind-m3u"]) await w.click(x, 900);
await w.click("sw-f-url", 600); await w.send("Input.insertText", { text: "http://127.0.0.1:5232/k.m3u" }); await sleep(300); await w.key("Enter"); await sleep(600); await w.by(/Начать.импорт/i, 4000);
for (const x of ["sw-next", "sw-finish", "sw-done", "sw-skip"]) if ((await w.ids()).some((i) => i.startsWith(x + ":"))) await w.click(x, 1200);
await sleep(1500); console.log((await w.ids()).slice(0, 30).join(" | ")); await w.shot("podg.jpg"); w.done();
