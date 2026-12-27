// export lab({dist, ua, set, cpu, channels, guide, profile, seedExtra}) -> cdp handle + server counters
import fs from "node:fs"; import http from "node:http"; import { open, sleep } from "./cdp.mjs"; export { sleep };
export const UA = { tizen4: "Mozilla/5.0 (SMART-TV; LINUX; Tizen 4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/4.0 TV Safari/538.1", tizen24: "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebkit/538.1 (KHTML, like Gecko) SamsungBrowser/1.1 TV Safari/538.1", webos6: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/79.0.3945.79 Safari/537.36 WebAppManager", webos7: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/87.0.4280.88 Safari/537.36 WebAppManager", webos25: "Mozilla/5.0 (Web0S; Linux/SmartTV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.6099.270 Safari/537.36 WebAppManager", browser: "" };
const D = ".github/t/";
const f = (t) => new Date(t).toISOString().replace(/[-:T]/g, "").slice(0, 14) + " +0000";
const PORT = 8791 + parseInt(process.env.PART || "0");
export async function lab(o = {}) {
  const n = { pl: 0, g: 0, live: [] }, N = o.channels ?? 300, delay = o.delay ?? 300;
  let guide = ""; if (o.guide !== false) { const t0 = Math.floor(Date.now() / 36e5) * 36e5; guide = "<tv>"; const G = Math.min(N, o.guideChannels ?? 60);
    for (let i = 0; i < G; i++) guide += `<channel id="c${i}"><display-name>Канал номер ${i} HD</display-name></channel>`;
    for (let i = 0; i < G; i++) for (let h = -72; h < 24; h++) guide += `<programme start="${f(t0 + h * 36e5)}" stop="${f(t0 + (h + 1) * 36e5)}" channel="c${i}"><title>${i % 3 ? "Передача" : "Фильм"} ${i}-${h}</title>${o.noDesc ? "" : `<desc>${o.desc ?? `Описание передачи ${i}-${h}, о чём она и кто в ней снимался. Подробности дальше.`}</desc>`}</programme>`; guide += "</tv>"; }
  const be = http.createServer((q, s) => { const h = { "Access-Control-Allow-Origin": "*" }, p = q.url.split("?")[0];
    if (o.pair && p.includes("/tv/pair/")) return o.pair(q, s, p);
    if (p === "/pl.m3u") { n.pl++; s.writeHead(200, h); return s.end((typeof o.playlist === "function" ? o.playlist() : o.playlist) ?? `#EXTM3U url-tvg="http://127.0.0.1:${PORT}/g.xml"\n` + Array.from({ length: N }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" group-title="Группа ${i % 8}" catchup="shift" tvg-rec="3",Канал номер ${i} HD\nhttp://127.0.0.1:${PORT}/live/${i}`).join("\n")); }
    if (p === "/g.xml") { n.g++; s.writeHead(200, h); return s.end(guide); }
    if (p.startsWith("/live/")) { if (o.dead?.(q.url)) { n.live.push([Date.now(), "404 " + q.url]); s.writeHead(404, h); return s.end(); } n.live.push([Date.now(), q.url]); return setTimeout(() => { const F = D + (/utc=/.test(q.url) ? "long.webm" : "live.webm"), st = fs.statSync(F), m = /bytes=(\d+)-(\d*)/.exec(q.headers.range ?? ""); const a = m ? +m[1] : 0, b = m && m[2] ? +m[2] : st.size - 1;
      s.writeHead(m ? 206 : 200, { ...h, "Content-Type": "video/webm", "Cache-Control": "no-store", "Accept-Ranges": "bytes", "Content-Length": b - a + 1, ...(m ? { "Content-Range": `bytes ${a}-${b}/${st.size}` } : {}) }); fs.createReadStream(F, { start: a, end: b }).pipe(s); }, delay); }
    s.writeHead(404, h); s.end(); });
  await new Promise((r) => be.listen(PORT, "127.0.0.1", r));
  const seed = `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));
S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"http://127.0.0.1:${PORT}/pl.m3u"}],activeId:"1"});S("skmate.settings.v1",Object.assign({language:"ru",theme:"dark",epgShared:false,weatherOn:false,updateOnStart:false,metadataOn:false},${JSON.stringify(o.set ?? {})}));for(const k of ["skmate.columns272","skmate.preview273","skmate.dwell276","skmate.snow281","skmate.oldMotion275"])S(k,"1");S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}${o.seed ?? ""}`;
  const a = await open({ dist: o.dist, ua: UA[o.ua ?? "tizen4"], seed, query: o.query, width: o.width, height: o.height, args: o.args ? o.args : o.net ? [] : ["--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1"], ...(o.profile ? { profile: o.profile } : {}), port: 8700, before: async (send) => { if (o.cpu > 1) await send("Emulation.setCPUThrottlingRate", { rate: o.cpu }); } });
  const focus = () => a.ev(`(()=>{const e=document.activeElement;return e?(e.dataset.focus||e.className||e.tagName)+" | "+(e.innerText||"").replace(/\\s+/g," ").slice(0,70):""})()`);
  const press = async (k, ms = 300) => { await a.key(k); await sleep(ms); };
  return { ...a, n, focus, press, close: async () => { await a.close(); be.close(); be.closeAllConnections?.(); } };
}
