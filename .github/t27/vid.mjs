import { open, sleep } from "./cdp.mjs"; import { provider, seed } from "../t/tv.mjs";
// vid.mjs <dist> <tag>: every look is still chosen after Back and a restart.
// A start: sessionStorage is empty, as when the TV opens the app. A plain reload (an update) keeps the place on purpose (state/place.ts).
let bad = 0; const TV = await provider(300); const a = await open({ dist: process.argv[2], seed: seed(TV.url, { liveOpensIn: "list" }) });
await sleep(4500); await a.send("Emulation.setFocusEmulationEnabled", { enabled: true });
const start = async () => { await a.ev("sessionStorage.clear()"); await a.reload(); await sleep(3800); };
const kept = () => a.ev(`(()=>{const s=JSON.parse(localStorage.getItem("skmate.settings.v1"));return [s.liveOpensIn,s.threeColumns,s.channelView].join()})()`);
const seen = () => a.ev(`document.querySelector(".gd")&&document.querySelector(".gd").offsetWidth?"grid":(document.querySelector(".look-tool.on")||{dataset:{}}).dataset.focus`);
for (const l of ["tiles", "columns", "grid", "list", "grid"]) {
  await a.ev(`document.querySelector('[data-focus="look-${l}"]').click()`); await sleep(900); const s1 = await seen(), want = l === "grid" ? "grid" : `look-${l}`;
  await a.key("Escape"); await sleep(700); const back = await seen(), k = await kept();
  await a.reload(); await sleep(3800); const same = await seen(); if (same !== back) bad++; await start(); const end = await seen(); if (end !== want || s1 !== want) bad++; console.log("CHECK", process.argv[3], end === want ? "PASS" : "FAIL", l, "| shown", s1, "| after Back", back, "| kept", k, "| after reload", same, "| after start", end);
}
// After Back from the grid a press on the look already shown chooses it.
await a.key("Escape"); await sleep(700); const was = (await seen()); await a.ev(`document.querySelector('[data-focus="${was}"]').click()`); await sleep(700);
await start(); const end = await seen(); if (end !== was || was === "grid") bad++; console.log("CHECK", process.argv[3], end === was ? "PASS" : "FAIL", "the shown look pressed:", was, "| after start", end);
await a.close(); TV.close(); process.exit(bad ? 1 : 0);
