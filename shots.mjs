import { chromium, webkit, devices } from 'playwright';
import http from 'http'; import fs from 'fs'; import path from 'path';
const D='web/apps/tv/dist', T={'.js':'text/javascript','.css':'text/css','.html':'text/html','.svg':'image/svg+xml','.json':'application/json','.woff2':'font/woff2','.png':'image/png'};
let m='#EXTM3U\n';for(let i=1;i<=80;i++)m+=`#EXTINF:-1 tvg-id="c${i}" group-title="${i%4==0?'Кино':i%4==1?'Спорт':'Эфирные'}",${i%4==1?'Матч ТВ '+i:'Канал '+i}\nhttp://live.example/${i}.m3u8\n`;
const file=(u)=>{let p=decodeURIComponent(new URL(u,'http://x').pathname);if(p==='/')p='/index.html';const f=path.join(D,p);return fs.existsSync(f)&&fs.statSync(f).isFile()?f:null};
let slow=0;
http.createServer(async(q,r)=>{if(q.url.startsWith('/list')){await new Promise(z=>setTimeout(z,slow));r.setHeader('access-control-allow-origin','*');return r.end(m)}const f=file(q.url);if(!f){r.statusCode=404;return r.end()}r.setHeader('content-type',T[path.extname(f)]||'application/octet-stream');fs.createReadStream(f).pipe(r)}).listen(8090);
fs.mkdirSync('out',{recursive:true});const log=(...a)=>{const s=a.map(x=>typeof x==='string'?x:JSON.stringify(x)).join(' ');console.log(s);fs.appendFileSync('out/log.txt',s+'\n')};
const seed=(listUrl)=>`if(!localStorage.getItem('skmate.profiles.v1')&&!sessionStorage.getItem('seeded')&&!location.hash&&!/plain=1/.test(location.search)){sessionStorage.setItem('seeded','1');localStorage.setItem('skmate.termsAccepted','1');localStorage.setItem('skmate.tgWelcome',String(Date.now()));localStorage.setItem('skmate.profiles.v1',JSON.stringify({profiles:[{id:'main',name:'Я',avatar:1}],activeId:'main'}));localStorage.setItem('skmate.playlists.v1',JSON.stringify({list:[{id:'t1',name:'Тест',url:'${listUrl}'}],activeId:'t1'}))}`;
const LIST='http://localhost:8090/list.m3u';
const closeChat=async p=>{for(const b of await p.$$('[data-modal] button')){const t=await b.innerText().catch(()=>'');if(/Понял|OK|Got|Хорошо/.test(t)){await b.click().catch(()=>{});await p.waitForTimeout(500)}}};
const step=async(n,f)=>{try{await f()}catch(e){log('FAIL',n,String(e).slice(0,300))}};
const cb=await chromium.launch();
for(const [w,h] of [[1280,634],[1366,625],[1920,900],[1100,900]]) await step('pc'+w,async()=>{
  const c=await cb.newContext({viewport:{width:w,height:h},locale:'ru-RU'});await c.addInitScript(seed(LIST));const p=await c.newPage();p.on('pageerror',e=>log('pageerror',String(e)));
  await p.goto('http://localhost:8090/');await p.waitForSelector('.lrow',{timeout:20000});await p.waitForTimeout(3500);await closeChat(p);
  log('pc',w,h,await p.evaluate(()=>{const r=document.getElementById('app').getBoundingClientRect();return{l:r.left|0,t:r.top|0,r:innerWidth-r.right|0,b:innerHeight-r.bottom|0,layout:document.documentElement.dataset.layout}}));
  const s=n=>p.screenshot({path:`out/pc${w}-${n}.png`});await s('home');
  for(const id of ['guide','kino','search','sport','settings']){const o=await p.$(`[data-focus="nav-${id}"]`);if(!o){log('no',id);continue}await p.evaluate(i=>document.querySelector(`[data-focus="nav-${i}"]`).click(),id);await p.waitForTimeout(1300);await s(id)}
  await p.keyboard.press('Escape');await p.evaluate(()=>document.querySelector('[data-focus="nav-live"]').click());await p.waitForTimeout(800);await p.click('.lrow');await p.waitForTimeout(1200);await p.keyboard.press('ArrowUp');await p.waitForTimeout(700);await s('player');await c.close();
});
// phones: WebKit (Safari's engine) and Chromium with the notch's insets
const wb=await webkit.launch();
for(const [name,br,vp] of [['wk-port',wb,[393,660]],['wk-land',wb,[734,343]],['cr-port',cb,[393,760]],['cr-land',cb,[852,345]]]) await step(name,async()=>{
  slow=0;const c=await br.newContext({...devices['iPhone 15'],viewport:{width:vp[0],height:vp[1]},locale:'ru-RU'});await c.addInitScript(seed(LIST));const p=await c.newPage();p.on('pageerror',e=>log('pageerror',name,String(e)));
  if(br===cb){const s=await c.newCDPSession(p);await s.send('Emulation.setSafeAreaInsetsOverride',{insets:name==='cr-land'?{left:59,right:59,bottom:21,top:0}:{top:0,bottom:34,left:0,right:0}})}
  const s=n=>p.screenshot({path:`out/${name}-${n}.png`});
  await p.goto('http://localhost:8090/');await p.waitForSelector('.lrow',{timeout:20000});await p.waitForTimeout(3500);await closeChat(p);await s('home');
  log(name,await p.evaluate(()=>{const n=document.querySelector('nav.tb-rail').getBoundingClientRect(),m=document.querySelector('main.content').getBoundingClientRect();return{nav:[n.left,n.top,n.right,n.bottom],main:[m.left,m.top,m.right,m.bottom],items:[...document.querySelectorAll('.tb-rail-item')].map(x=>x.innerText)}}));
  const inp='.home-tools .in-search input';await p.tap(inp);await p.waitForTimeout(700);log(name,'tap search ->',await p.evaluate(()=>document.activeElement.dataset.focus));
  await p.keyboard.type('Матч');await p.waitForTimeout(900);log(name,'rows',await p.evaluate(()=>[...document.querySelectorAll('.lrow-name')].slice(0,3).map(x=>x.innerText)));await s('typed');
  // the browser sends no mouse events after the touch
  await p.evaluate(i=>{document.activeElement.blur();const e=document.querySelector(i),r=e.getBoundingClientRect();const mk=t=>{const ev=new Event(t,{bubbles:true,cancelable:true});const o=[{clientX:r.x+20,clientY:r.y+20,identifier:1,target:e}];Object.defineProperty(ev,'touches',{value:t==='touchend'?[]:o});Object.defineProperty(ev,'changedTouches',{value:o});e.dispatchEvent(ev)};mk('touchstart');mk('touchend')},inp);log(name,'touch only ->',await p.evaluate(()=>document.activeElement.dataset.focus));
  await p.evaluate(()=>document.activeElement.blur());
  await p.tap('[data-focus="nav-settings"]');await p.waitForTimeout(1000);await s('more');await p.tap('[data-focus="sheet-to-sport"]');await p.waitForTimeout(1200);log(name,'sport:',await p.evaluate(()=>[!!document.querySelector('.screen.sp'),document.querySelector('.tb-rail-item.active')?.innerText,!!document.querySelector('.st-sheet')]));await s('sport');
  await p.tap('[data-focus="nav-guide"]');await p.waitForTimeout(1000);await s('guide');await p.tap('[data-focus="nav-kino"]');await p.waitForTimeout(1500);await s('kino');await p.tap('[data-focus="nav-search"]');await p.waitForTimeout(800);await p.tap('.sr .in-search input');await p.waitForTimeout(400);log(name,'search page ->',await p.evaluate(()=>document.activeElement.dataset.focus));await s('search');
  await c.close();
});
// https: a refused channel moves the site to http with its data; a browser that upgrades it back does not circle
for(const up of [false,true]) await step('https'+up,async()=>{
  const c=await wb.newContext({...devices['iPhone 15'],locale:'ru-RU'});await c.addInitScript(seed('https://list.example/l.m3u'));const seen=[];
  await c.route('**/*',async r=>{const u=r.request().url();const x=new URL(u);
    if(x.hostname==='skmate.uz'){if(r.request().isNavigationRequest()){seen.push(u.slice(0,60));if(up&&x.protocol==='http:'){return r.fulfill({status:200,contentType:'text/html',body:`<script>location.replace('https://skmate.uz'+location.pathname+location.search+location.hash)</script>`})}}const f=file(u);return f?r.fulfill({status:200,contentType:T[path.extname(f)]||'application/octet-stream',body:fs.readFileSync(f)}):r.fulfill({status:404,body:''})}
    if(x.hostname==='list.example')return r.fulfill({status:200,headers:{'access-control-allow-origin':'*'},body:m});
    return r.abort()});
  const p=await c.newPage();await p.goto('https://skmate.uz/');await p.waitForSelector('.lrow',{timeout:20000});await p.waitForTimeout(3500);await closeChat(p);await p.tap('.lrow');await p.waitForTimeout(25000);
  log('https up='+up,seen,p.url().slice(0,60),await p.evaluate(()=>[document.querySelectorAll('.lrow').length,localStorage.getItem('skmate.plain'),document.body.innerText.slice(0,120)]));await p.screenshot({path:`out/https-${up}.png`});await c.close();
});
await step('form',async()=>{slow=0;const c=await wb.newContext({...devices['iPhone 15'],locale:'ru-RU'});const p=await c.newPage();await p.addInitScript(()=>{localStorage.setItem('skmate.termsAccepted','1');localStorage.setItem('skmate.tgWelcome',String(Date.now()));localStorage.setItem('skmate.profiles.v1',JSON.stringify({profiles:[{id:'main',name:'Я',avatar:1}],activeId:'main'}))});await p.goto('http://localhost:8090/');await p.waitForTimeout(3000);await p.tap('main button');await p.waitForTimeout(1500);await p.screenshot({path:'out/form.png'});const i=await p.$('input.in-field-input');log('form field',!!i);if(i){await i.tap();await p.waitForTimeout(500);await p.keyboard.type('abc');log('form typed ->',await p.evaluate(()=>document.activeElement.value))}await c.close()});
await step('late',async()=>{slow=0;const c=await wb.newContext({...devices['iPhone 15'],locale:'ru-RU'});await c.addInitScript(seed(LIST).replace("localStorage.setItem('skmate.tgWelcome',String(Date.now()));",''));const p=await c.newPage();await p.goto('http://localhost:8090/');await p.waitForSelector('.lrow',{timeout:20000});await p.evaluate(()=>document.querySelector('.tgw #x'));const dl=await p.$('.tgw');log('note came first',!!dl);if(dl)return;await p.tap('.home-tools .in-search input');await p.keyboard.type('Матч');await p.waitForTimeout(6000);log('note while typing ->',await p.evaluate(()=>[document.activeElement.dataset.focus,document.activeElement.value,!!document.querySelector('.tgw')]));await p.evaluate(()=>document.activeElement.blur());await p.waitForTimeout(5000);log('note after',await p.evaluate(()=>!!document.querySelector('.tgw')));await c.close()});
await cb.close();await wb.close();process.exit(0);
