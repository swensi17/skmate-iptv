// phone.mjs <m3u|take|restore> <адрес с ключом> <снимки> [файл]: Chrome как телефон
import { spawn } from 'node:child_process'; import fs from 'node:fs'; import path from 'node:path';
const [mode, url, shot, file] = process.argv.slice(2), wait = ms => new Promise(r => setTimeout(r, ms));
const c = spawn('google-chrome', ['--headless=new', '--no-sandbox', '--disable-gpu', '--no-proxy-server', '--remote-debugging-port=9333', '--user-data-dir=/tmp/ph' + Date.now(), '--window-size=390,844', 'about:blank'], { stdio: 'ignore' });
let t; for (let i = 0; i < 40 && !t; i++) { await wait(500); try { t = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); } catch { /* ещё не поднялся */ } }
const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r);
let n = 0; const p = new Map(); ws.onmessage = e => { const m = JSON.parse(e.data); p.get(m.id)?.(m.result ?? m); };
const cmd = (method, params = {}) => new Promise(r => { p.set(++n, r); ws.send(JSON.stringify({ id: n, method, params })); });
const js = async x => { const r = await cmd('Runtime.evaluate', { expression: x, returnByValue: true, awaitPromise: true }); return r.result?.value ?? JSON.stringify(r); };
const png = async f => fs.writeFileSync(f, Buffer.from((await cmd('Page.captureScreenshot')).data, 'base64'));
await cmd('Page.navigate', { url }); await wait(3000); await png(shot + '-form.png');
const sent = `for(let i=0;i<120&&document.getElementById('done').hidden&&(i<8||document.getElementById('status').textContent==='Отправка…');i++)await w(250);return JSON.stringify({bar:location.href.includes('#')?'ключ остался':'чисто',done:!document.getElementById('done').hidden,status:document.getElementById('status').textContent})`;
const w = 'const w=ms=>new Promise(r=>setTimeout(r,ms));'; let out, good;
if (mode === 'm3u') {
  out = await js(`(async()=>{${w}document.querySelector('.tab[data-k=m3u]').click();const f=document.querySelector('form[data-k=m3u]');f.elements.name.value='Тест QR';f.elements.server.value='http://10.0.2.2:8000/pl.m3u?token=parol1';f.requestSubmit();${sent}})()`);
} else if (mode === 'restore') {
  const { root } = await cmd('DOM.getDocument'), { nodeId } = await cmd('DOM.querySelector', { nodeId: root.nodeId, selector: 'input[type=file]' });
  await cmd('DOM.setFileInputFiles', { nodeId, files: [path.resolve(file)] });
  out = await js(`(async()=>{${w}document.querySelector('form.send').requestSubmit();${sent}})()`);
} else {
  out = await js(`(async()=>{${w}let b;const o=URL.createObjectURL;URL.createObjectURL=x=>{b=x;return o.call(URL,x)};document.getElementById('take').click();for(let i=0;i<120&&!b;i++)await w(250);if(!b)return 'нет файла: '+document.getElementById('status').textContent;const a=new Uint8Array(await b.arrayBuffer());let s='';for(const x of a)s+=String.fromCharCode(x);return btoa(s)})()`);
  if (/^[A-Za-z0-9+/]+=*$/.test(out)) { fs.writeFileSync(file, Buffer.from(out, 'base64')); out = 'файл ' + fs.statSync(file).size; good = true; }
}
good ??= out.includes('"done":true') && out.includes('чисто');
console.log('  телефон: ' + out); await png(shot + '-after.png'); c.kill(); process.exit(good ? 0 : 1);
