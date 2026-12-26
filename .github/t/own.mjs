// Дизайн с настоящим плейлистом: списки, логотипы, программа и канал в эфире.
import { open, sleep } from "./cdp.mjs"; import { seed } from "./tv.mjs"; import fs from "node:fs";
fs.mkdirSync("out", { recursive: true });
const palette = Number(process.argv[2] || 4), URL1 = "https://nutrokstore.xyz/skmate/playlist.m3u8";
const a = await open({ dist: "web/apps/tv/dist", args: ["--disable-web-security"], seed: seed(URL1, { design: "drm", epgShared: true }, `S("skmate.drm.v1",{palette:${palette}});`) });
const text = (c) => a.ev(`[].slice.call(document.querySelectorAll(${JSON.stringify(c)})).filter(e=>e.offsetParent!==null).map(e=>e.textContent).join("|")`);
const key = async (...k) => { for (const x of k) { if (typeof x === "number") for (const type of ["rawKeyDown", "keyUp"]) await a.send("Input.dispatchKeyEvent", { type, key: "Unidentified", windowsVirtualKeyCode: x }); else await a.key(x); await sleep(200); } };
let bad = 0; const n = (x) => `out/p${palette}-${x}.jpg`;
for (let i = 0; i < 60 && !/· \d{3,}/.test(await text(".d-title")); i++) await sleep(1000);
const title = await text(".d-title"); console.log("список:", title); if (!/· \d{3,}/.test(title)) bad++;
await sleep(45000); await a.shot(n("1-list")); console.log("строки:", (await text(".d-row")).slice(0, 900));
console.log("логотипов на странице:", await a.ev(`[].filter.call(document.querySelectorAll(".d-logo.art"),e=>e.offsetParent).length`));
if (!(await a.ev(`JSON.parse(localStorage.getItem("skmate.drm.v1")||"{}").palette===${palette}`))) { bad++; console.log("тема не включилась"); }
console.log("фон:", await a.ev(`getComputedStyle(document.querySelector(".drm .d-title")).color`));
await key("PageDown"); await sleep(4000); await a.shot(n("2-page"));
await key(403); await sleep(4000); await a.shot(n("3-programme")); await key("Escape"); await sleep(500);
await key(406); await sleep(1500); await a.shot(n("4-categories")); console.log("категории:", (await text(".d-row")).slice(0, 700));
await key("Enter"); await sleep(1500);
let plays = false;
for (let i = 0; i < 5 && !plays; i++) { await key("ArrowDown", "Enter"); await sleep(9000); plays = await a.ev(`(function(){var v=document.querySelector("video");return !!v&&v.videoWidth>0&&v.currentTime>0})()`); await key("Enter"); await sleep(1500); }
console.log("канал играет:", plays); await a.shot(n("5-over")); await key(458); await sleep(5000); await a.shot(n("6-guide"));
if (a.errors.length) { bad++; console.log("ошибки", a.errors.slice(0, 3)); }
await a.close(); process.exit(bad ? 1 : 0);
