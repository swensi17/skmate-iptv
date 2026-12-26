// A provider of its own: a playlist, a guide, live HLS that slides, an archive by utc=.
import fs from "node:fs"; import http from "node:http"; import zlib from "node:zlib";
const SEG = fs.existsSync("seg") ? fs.readdirSync("seg").filter((x) => x.endsWith(".ts")).length : 0;
const two = (n) => String(n).padStart(2, "0"); const stamp = (t) => { const d = new Date(t); return `${d.getUTCFullYear()}${two(d.getUTCMonth() + 1)}${two(d.getUTCDate())}${two(d.getUTCHours())}${two(d.getUTCMinutes())}00 +0000`; };
const SHOWS = ["Новости", "Живая природа", "Кино вечера", "Большой футбол", "Мультфильмы", "Погода и дороги"];
const T0 = Date.now(); // LINE: прямой эфир без склеек
const LONG = !!process.env.LONG;
// Для замера памяти: логотипы настоящего размера и телегид на много каналов
const PNG = process.env.LOGO === "png", GUIDE = Number(process.env.GUIDE || 60);
const crc = (b) => zlib.crc32(b) >>> 0; const part = (k, d) => { const l = Buffer.alloc(4), c = Buffer.alloc(4), x = Buffer.concat([Buffer.from(k), d]); l.writeUInt32BE(d.length); c.writeUInt32BE(crc(x)); return Buffer.concat([l, x, c]); };
const png = (n, w = 400, h = 300) => { const r = Buffer.alloc((w * 3 + 1) * h); for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) { const o = y * (w * 3 + 1) + 1 + x * 3; r[o] = (n * 47 + x) & 255; r[o + 1] = (n * 91 + y) & 255; r[o + 2] = (n * 13) & 255; } const i = Buffer.alloc(13); i.writeUInt32BE(w, 0); i.writeUInt32BE(h, 4); i[8] = 8; i[9] = 2; return Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), part("IHDR", i), part("IDAT", zlib.deflateSync(r)), part("IEND", Buffer.alloc(0))]); };
export async function provider(count, without = "") {
  const seen = [], conns = []; let live = 0; const TS = /ts/.test(without); // ts: канал это один бесконечный поток, conns: открытия и закрытия
  const srv = http.createServer((q, s) => {
    const u = new URL(q.url, "http://x"); const h = { "Access-Control-Allow-Origin": "*" }; const base = `http://127.0.0.1:${srv.address().port}`;
    if (u.pathname === "/pl.m3u") { s.writeHead(200, h); return s.end(`#EXTM3U url-tvg="${base}/epg.xml"\n` + Array.from({ length: count }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" tvg-logo="${base}/logo/${i}.svg" ${i % 3 === 0 ? 'catchup="shift" catchup-days="5" ' : ""}group-title="${["Общие", "Спорт", "Кино", "Детские"][Math.floor(i / 12) % 4]}",Канал ${i + 1}${i % 5 === 0 ? " HD" : ""}\n${base}/live/${i}.${TS ? "ts" : "m3u8"}`).join("\n")); }
    if (u.pathname === "/epg.xml") { s.writeHead(200, h); const old = /past/.test(without) ? 90 : 0, t0 = Math.floor(Date.now() / 36e5) * 36e5 - (30 + old) * 36e5; const n = without === "guide" ? 0 : Math.min(count, GUIDE); let x = "<?xml version=\"1.0\"?><tv>"; for (let i = 0; i < n; i++) x += `<channel id="c${i}"><display-name>Канал ${i + 1}</display-name></channel>`; for (let i = 0; i < n; i++) for (let k = /short/.test(without) ? 29 : 0; k < (/short/.test(without) ? 35 : 54 + old); k++) x += `<programme start="${stamp(t0 + k * 36e5)}" stop="${stamp(t0 + (k + 1) * 36e5)}" channel="c${i}"><title>${SHOWS[(k + i) % 6]}${LONG ? ", очень длинное название передачи, которое не помещается в одну строку ни в карточке, ни в полосе канала" : ""}</title><desc>Рассказ о передаче ${SHOWS[(k + i) % 6]}. ${"Второе предложение описания. ".repeat(LONG ? 60 : 1)}</desc></programme>`; return s.end(x + "</tv>"); }
    if (without === "logo" && u.pathname.startsWith("/logo/")) { s.writeHead(404, h); return s.end(); }
    if (PNG && u.pathname.startsWith("/logo/")) { s.writeHead(200, { ...h, "Content-Type": "image/png" }); return s.end(png(Number(u.pathname.match(/\d+/)), ...(/small/.test(without) ? [80, 60] : []))); }
    if (u.pathname.startsWith("/logo/")) { s.writeHead(200, { ...h, "Content-Type": "image/svg+xml" }); return s.end(`<svg xmlns="http://www.w3.org/2000/svg" width="80" height="60"><rect width="80" height="60" rx="8" fill="hsl(${(Number(u.pathname.match(/\d+/)) * 47) % 360},60%,45%)"/></svg>`); }
    if (TS && u.pathname.startsWith("/live/")) {
      if (q.method === "HEAD") { s.writeHead(200, { ...h, "Content-Type": "video/mp2t" }); return s.end(); }
      seen.push(q.url); conns.push({ t: Date.now(), w: "+", n: ++live, u: q.url }); s.writeHead(200, { ...h, "Content-Type": "video/mp2t" });
      let i = 0, over = false; const next = () => { if (!over) s.write(fs.readFileSync(`seg/${i++ % SEG}.ts`)); }; next(); next(); next(); const t = setInterval(next, 2000);
      s.on("close", () => { if (over) return; over = true; clearInterval(t); conns.push({ t: Date.now(), w: "-", n: --live, u: q.url }); }); return;
    }
    if (u.pathname.startsWith("/live/")) {
      seen.push(q.url); s.writeHead(200, { ...h, "Content-Type": "application/vnd.apple.mpegurl" }); const past = u.searchParams.get("utc");
      if (past) return s.end("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n" + Array.from({ length: SEG }, (_, i) => `#EXTINF:2,\n${base}/seg/${i}.ts`).join("\n") + "\n#EXT-X-ENDLIST\n");
      const n = process.env.LINE ? Math.floor((Date.now() - T0) / 2000) + 6 : Math.floor(Date.now() / 2000); let o = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${Math.floor((n - 6) / SEG)}\n`;
      for (let i = n - 6; i < n; i++) o += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\n${base}/seg/${i % SEG}.ts\n`; return s.end(o);
    }
    if (u.pathname.startsWith("/seg/")) { s.writeHead(200, { ...h, "Content-Type": "video/mp2t" }); return fs.createReadStream("." + u.pathname).pipe(s); }
    s.writeHead(404, h); s.end();
  });
  await new Promise((r) => srv.listen(0, "127.0.0.1", r));
  return { url: `http://127.0.0.1:${srv.address().port}/pl.m3u`, seen, conns, now: () => live, close: () => { srv.close(); srv.closeAllConnections?.(); } };
}
export const seed = (url, settings = {}, extra = "") => `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));${extra}
S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${url}"},{id:"2",name:"Второй",url:"${url}?2"}],activeId:"1"});S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, ...settings })});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}`;
