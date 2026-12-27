// phone.mjs <адрес с ключом> <файл снимка>: Chrome как телефон, заполняет и отправляет форму
import { spawn } from 'node:child_process'; import fs from 'node:fs';
const [url, shot] = process.argv.slice(2), wait = ms => new Promise(r => setTimeout(r, ms));
const c = spawn('google-chrome', ['--headless=new', '--no-sandbox', '--disable-gpu', '--no-proxy-server', '--remote-debugging-port=9333', '--user-data-dir=/tmp/ph' + Date.now(), '--window-size=390,844', 'about:blank'], { stdio: 'ignore' });
let t; for (let i = 0; i < 40 && !t; i++) { await wait(500); try { t = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); } catch { /* ещё не поднялся */ } }
const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r);
let n = 0; const p = new Map(); ws.onmessage = e => { const m = JSON.parse(e.data); p.get(m.id)?.(m.result ?? m); };
const cmd = (method, params = {}) => new Promise(r => { p.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })); });
const js = async x => (await cmd('Runtime.evaluate', { expression: x, returnByValue: true, awaitPromise: true })).result?.value;
await cmd('Page.navigate', { url }); await wait(3000);
const png = async f => fs.writeFileSync(f, Buffer.from((await cmd('Page.captureScreenshot')).data, 'base64'));
await png(shot + '-form.png');
const out = await js(`(async()=>{const w=ms=>new Promise(r=>setTimeout(r,ms)),f=document.querySelector('form[data-k=xtream]');if(!f)return 'нет формы: '+document.body.innerText.slice(0,200);
 const open=!document.getElementById('main').hidden,bar=location.href;f.elements.name.value='Тест QR';f.elements.server.value='http://10.0.2.2:8000';f.elements.user.value='ivan';f.elements.password.value='parol1';f.requestSubmit();
 for(let i=0;i<40&&document.getElementById('done').hidden;i++)await w(250);return JSON.stringify({open,bar,done:!document.getElementById('done').hidden,status:document.getElementById('status').textContent})})()`);
console.log(out); await png(shot + '-sent.png'); c.kill(); process.exit(out?.includes('"done":true') ? 0 : 1);
