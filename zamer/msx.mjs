// node msx.mjs <папка сайта> <браузер> <подпись>: первый запуск с обрывами файлов мастера
import http from "node:http"; import fs from "node:fs"; import path from "node:path"; import {spawn} from "node:child_process"; import os from "node:os";
const [dir,bin,name]=process.argv.slice(2); let left=0, hits=0, how=""; const sleep=(ms)=>new Promise((r)=>setTimeout(r,ms));
const T={js:"application/javascript",css:"text/css",html:"text/html; charset=utf-8",json:"application/json",png:"image/png",jpg:"image/jpeg",woff2:"font/woff2",ttf:"font/ttf"};
const srv=http.createServer((q,r)=>{let p=new URL(q.url,"http://x").pathname; if(p.endsWith("/"))p+="index.html";
 if(/(Wizard|SyncDialog)[-\w]*\.(js|chunk)/.test(p)){hits++; if(left>0){left--; if(how==="cut"){q.socket.destroy();return;} r.writeHead(503,{"cache-control":"no-store"});r.end();return;}}
 const f=path.join(dir,p); if(!fs.existsSync(f)||fs.statSync(f).isDirectory()){r.writeHead(404);r.end();return;}
 r.writeHead(200,{"content-type":T[f.split(".").pop()]||"application/octet-stream","cache-control":"max-age=600"}); fs.createReadStream(f).pipe(r);}).listen(0,"127.0.0.1");
await sleep(200); const port=srv.address().port;
async function run(fails,mode,wait){ left=fails; how=mode; hits=0; const dbg=9300+Math.floor(Math.random()*600); const prof=fs.mkdtempSync(path.join(os.tmpdir(),"p-"));
 const c=spawn(bin,["--headless","--no-sandbox","--disable-gpu","--disable-dev-shm-usage",`--user-data-dir=${prof}`,`--remote-debugging-port=${dbg}`,"--window-size=1920,1080","about:blank"],{stdio:"ignore"});
 try{ let t; for(let i=0;i<60&&!t;i++){await sleep(250); try{t=(await (await fetch(`http://127.0.0.1:${dbg}/json`)).json()).find((x)=>x.type==="page");}catch{}} if(!t)return "браузер не запустился";
  const ws=new WebSocket(t.webSocketDebuggerUrl); await new Promise((r,j)=>{ws.onopen=r;ws.onerror=j;}); let id=0; const w=new Map(), errs=[];
  ws.onmessage=(e)=>{const m=JSON.parse(e.data); if(m.id)w.get(m.id)?.(m.result??m); else if(m.method==="Runtime.exceptionThrown")errs.push(m.params.exceptionDetails.exception?.description?.split("\n").slice(0,2).join(" ")??m.params.exceptionDetails.text);};
  const send=(method,params={})=>new Promise((r)=>{w.set(++id,r);ws.send(JSON.stringify({id,method,params}));});
  await send("Runtime.enable"); await send("Page.enable"); await send("Page.navigate",{url:`http://127.0.0.1:${port}/?msx=1&layout=tv`});
  const look=async()=>{const r=await send("Runtime.evaluate",{expression:`JSON.stringify({lost:!!document.querySelector('.view-lost'),wiz:/Добро пожаловать|Welcome/.test(document.body?document.body.textContent:''),txt:(document.body&&document.body.innerText||'').slice(0,90),legacy:!window.__vite_is_modern_browser})`,returnByValue:true}); return JSON.parse(r.result?.value??"{}");};
  let s={}; const t0=Date.now(); while(Date.now()-t0<wait){await sleep(500); s=await look(); if(s.wiz)break; if(s.lost&&Date.now()-t0>wait/2)break;}
  const out={итог:s.lost?"НЕ ЗАГРУЗИЛСЯ":s.wiz?"мастер":"пусто",мс:Date.now()-t0,запросов:hits,сборка:s.legacy?"старая":"новая",ошибки:errs.slice(0,3)};
  if(s.lost){left=0; await send("Runtime.evaluate",{expression:"(()=>{const b=[...document.querySelectorAll('button,[role=button]')].find((x)=>/Принять|Accept/.test(x.textContent)); if(b)b.click();})()"}); await sleep(600); await send("Runtime.evaluate",{expression:"document.querySelector('.view-lost')&&document.getElementById('view-again')&&document.getElementById('view-again').focus()"}); await send("Runtime.evaluate",{expression:"document.querySelector('.view-lost button,.view-lost [role=button],#view-again')?1:0"}); await send("Input.dispatchKeyEvent",{type:"keyDown",key:"Enter",code:"Enter",windowsVirtualKeyCode:13,text:"\r"}); await send("Input.dispatchKeyEvent",{type:"keyUp",key:"Enter",code:"Enter",windowsVirtualKeyCode:13}); await sleep(6000); const a=await look(); out.повторить=a.lost?"всё ещё ошибка":a.wiz?"открылся":"пусто";}
  if(fails===0){ // остальные экраны грузятся сами через 6 с, каждый через 1,5 с
   await sleep(24000); const r=await send("Runtime.evaluate",{expression:"JSON.stringify(Object.keys(localStorage).concat(Object.keys(sessionStorage)).map(k=>localStorage[k]||sessionStorage[k]).join(' ').split('screen not loaded').length-1)+' не загружено, файлов экранов '+performance.getEntriesByType('resource').filter(x=>/(View|Sheet|Details|Player|Screen|Picks|Wait)[-\\w]*\\.(js|chunk)/.test(x.name)).length",returnByValue:true}); out.экраны=r.result?.value; out.ошибки=errs.slice(0,4);}
  if(process.env.SHOT){const p=await send("Page.captureScreenshot"); if(p.data)fs.writeFileSync(`${process.env.SHOT}-${fails}.png`,Buffer.from(p.data,"base64"));}
  ws.close(); return JSON.stringify(out);
 }catch(e){return "сбой стенда: "+e.message;}finally{c.kill("SIGKILL");}}
for(const [n,m] of [[0,"503"],[1,"503"],[3,"503"],[3,"cut"]]) console.log(`::notice title=${name} ошибок ${n} ${m}::${await run(n,m,16000)}`);
process.exit(0);
