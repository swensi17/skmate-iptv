// node tmp-perf.mjs <stand.ts…>: шаг и новая страница, процессор в 6 раз медленнее
import fs from "node:fs"; import os from "node:os"; import path from "node:path"; import { spawn } from "node:child_process"; import { build } from "vite";
const sleep=(ms)=>new Promise(r=>setTimeout(r,ms)); const med=(l)=>{const s=[...l].sort((a,b)=>a-b);return s[s.length>>1]};
const res={};
for(const arg of process.argv.slice(2)){ const [label,entry]=arg.split("=");
const [made]=await build({configFile:false,logLevel:"error",root:process.cwd(),build:{write:false,minify:false,lib:{entry:path.resolve(entry),formats:["iife"],name:"SkStand"}}});
const dir=fs.mkdtempSync(path.join(os.tmpdir(),"skperf-"));
fs.writeFileSync(path.join(dir,"p.html"),`<!DOCTYPE html><meta charset="utf-8"><body style="margin:0;background:#246"><script>${made.output[0].code.replace(/<\/script/g,"<\\/script")}</script>`);
const chrome=spawn(process.env.CHROME,["--headless=new","--no-sandbox","--remote-debugging-port=0",`--user-data-dir=${dir}/u`,"--no-first-run",`file://${dir}/p.html`],{stdio:"ignore"});
let port;for(let i=0;i<200&&!port;i++){await sleep(100);try{port=fs.readFileSync(path.join(dir,"u/DevToolsActivePort"),"utf8").split("\n")[0]}catch{}}
let tab;while(!tab){tab=(await(await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t=>t.type==="page");await sleep(100)}
const ws=new WebSocket(tab.webSocketDebuggerUrl);await new Promise(r=>{ws.onopen=r});let id=0;const w=new Map(),trace=[];let done=false;
ws.onmessage=(m)=>{const d=JSON.parse(m.data);if(d.method==="Tracing.dataCollected")trace.push(...d.params.value);if(d.method==="Tracing.tracingComplete")done=true;w.get(d.id)?.(d.result??d);w.delete(d.id)};
const send=(method,params={})=>new Promise(r=>{w.set(++id,r);ws.send(JSON.stringify({id,method,params}))});
const ev=async(e)=>{const r=await send("Runtime.evaluate",{expression:e,awaitPromise:true,returnByValue:true});if(r.exceptionDetails)throw new Error(JSON.stringify(r.exceptionDetails).slice(0,400));return r.result?.value};
await send("Emulation.setDeviceMetricsOverride",{width:1920,height:1080,deviceScaleFactor:1,mobile:false});await sleep(500);
await ev(`stand.start("ru",1,{picture:"full",side:"left",lines:16},false,5000)`);await sleep(500);
await send("Emulation.setCPUThrottlingRate",{rate:6});await sleep(1500);
const press=(k)=>ev(`new Promise(function(r){requestAnimationFrame(function(){setTimeout(function(){var t=performance.now();stand.tap("${k}");var j=performance.now()-t;requestAnimationFrame(function(){setTimeout(function(){r([j,performance.now()-t])},0)})},3)})})`);
const go=async(k,n,gap)=>{const a=[];for(let i=0;i<n;i++){a.push(await press(k));await sleep(gap)}return "js "+med(a.map(x=>x[0])).toFixed(1)+" всего "+med(a.map(x=>x[1])).toFixed(1)};
const out={step:await go("down",14,300),page:await go("chDown",20,700),fast:await go("chDown",25,60)};
if(process.env.TRACE){await send("Tracing.start",{categories:"devtools.timeline,disabled-by-default-devtools.timeline",transferMode:"ReportEvents"});for(let i=0;i<6;i++){await press("chDown");await sleep(700)}await send("Tracing.end");while(!done)await sleep(100);const sum={};trace.filter(e=>e.ph==="X"&&e.dur&&/^(FunctionCall|EvaluateScript|UpdateLayoutTree|Layout|PrePaint|Paint|Layerize|Commit|UpdateLayer|CompositeLayers|ParseHTML|Decode Image|Draw LazyPixelRef|HitTest)$/.test(e.name)).forEach(e=>{sum[e.name]=(sum[e.name]||0)+e.dur/6000});out.trace=Object.entries(sum).sort((a,b)=>b[1]-a[1]).map(([k,v])=>k+" "+v.toFixed(1)).join(", ")}
console.log(label,JSON.stringify(out,null,1));ws.close();chrome.kill();await sleep(400);try{fs.rmSync(dir,{recursive:true,force:true})}catch{}}
process.exit(0);
