// A provider of its own: a playlist, a guide, live HLS that slides, an archive by utc=.
import fs from "node:fs"; import http from "node:http";
const SEG = fs.existsSync("seg") ? fs.readdirSync("seg").filter((x) => x.endsWith(".ts")).length : 0;
const two = (n) => String(n).padStart(2, "0"); const stamp = (t) => { const d = new Date(t); return `${d.getUTCFullYear()}${two(d.getUTCMonth() + 1)}${two(d.getUTCDate())}${two(d.getUTCHours())}${two(d.getUTCMinutes())}00 +0000`; };
const SHOWS = ["Новости", "Живая природа", "Кино вечера", "Большой футбол", "Мультфильмы", "Погода и дороги"];
const LONG = !!process.env.LONG;
export async function provider(count) {
  const seen = [];
  const srv = http.createServer((q, s) => {
    const u = new URL(q.url, "http://x"); const h = { "Access-Control-Allow-Origin": "*" }; const base = `http://127.0.0.1:${srv.address().port}`;
    if (u.pathname === "/pl.m3u") { s.writeHead(200, h); return s.end(`#EXTM3U url-tvg="${base}/epg.xml"\n` + Array.from({ length: count }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" tvg-logo="${base}/logo/${i}.svg" ${i % 3 === 0 ? 'catchup="shift" catchup-days="5" ' : ""}group-title="${["Общие", "Спорт", "Кино", "Детские"][Math.floor(i / 12) % 4]}",Канал ${i + 1}${i % 5 === 0 ? " HD" : ""}\n${base}/live/${i}.m3u8`).join("\n")); }
    if (u.pathname === "/epg.xml") { s.writeHead(200, h); const t0 = Math.floor(Date.now() / 36e5) * 36e5 - 30 * 36e5; const n = Math.min(count, 60); let x = "<?xml version=\"1.0\"?><tv>"; for (let i = 0; i < n; i++) x += `<channel id="c${i}"><display-name>Канал ${i + 1}</display-name></channel>`; for (let i = 0; i < n; i++) for (let k = 0; k < 54; k++) x += `<programme start="${stamp(t0 + k * 36e5)}" stop="${stamp(t0 + (k + 1) * 36e5)}" channel="c${i}"><title>${SHOWS[(k + i) % 6]}${LONG ? ", очень длинное название передачи, которое не помещается в одну строку ни в карточке, ни в полосе канала" : ""}</title><desc>Рассказ о передаче ${SHOWS[(k + i) % 6]}. ${"Второе предложение описания. ".repeat(LONG ? 60 : 1)}</desc></programme>`; return s.end(x + "</tv>"); }
    if (u.pathname.startsWith("/logo/")) { s.writeHead(200, { ...h, "Content-Type": "image/svg+xml" }); return s.end(`<svg xmlns="http://www.w3.org/2000/svg" width="80" height="60"><rect width="80" height="60" rx="8" fill="hsl(${(Number(u.pathname.match(/\d+/)) * 47) % 360},60%,45%)"/></svg>`); }
    if (u.pathname.startsWith("/live/")) {
      seen.push(q.url); s.writeHead(200, { ...h, "Content-Type": "application/vnd.apple.mpegurl" }); const past = u.searchParams.get("utc");
      if (past) return s.end("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n" + Array.from({ length: SEG }, (_, i) => `#EXTINF:2,\n${base}/seg/${i}.ts`).join("\n") + "\n#EXT-X-ENDLIST\n");
      const n = Math.floor(Date.now() / 2000); let o = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${Math.floor((n - 6) / SEG)}\n`;
      for (let i = n - 6; i < n; i++) o += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\n${base}/seg/${i % SEG}.ts\n`; return s.end(o);
    }
    if (u.pathname.startsWith("/seg/")) { s.writeHead(200, { ...h, "Content-Type": "video/mp2t" }); return fs.createReadStream("." + u.pathname).pipe(s); }
    s.writeHead(404, h); s.end();
  });
  await new Promise((r) => srv.listen(0, "127.0.0.1", r));
  return { url: `http://127.0.0.1:${srv.address().port}/pl.m3u`, seen, close: () => { srv.close(); srv.closeAllConnections?.(); } };
}
export const seed = (url, settings = {}, extra = "") => `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));${extra}
S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${url}"},{id:"2",name:"Второй",url:"${url}?2"}],activeId:"1"});S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, ...settings })});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}`;
