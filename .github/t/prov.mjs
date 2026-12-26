// A provider that counts: every playlist opened by its own address is a viewing with a number of its own; the pieces carry it.
import fs from "node:fs"; import http from "node:http";
const SEG = fs.readdirSync("seg").filter((x) => x.endsWith(".ts")).length, LEN = 2;
const two = (n) => String(n).padStart(2, "0"), stamp = (t) => { const d = new Date(t); return `${d.getUTCFullYear()}${two(d.getUTCMonth() + 1)}${two(d.getUTCDate())}${two(d.getUTCHours())}${two(d.getUTCMinutes())}00 +0000`; };
export async function provider({ count = 30, slow = 0, limit = 0, raw = false, form = "key" } = {}) {
  const views = [], hits = []; let sid = 0; const o = { slow, limit, refuse: false }, openRaw = new Set();
  const srv = http.createServer((q, s) => {
    const now = Date.now(), u = new URL(q.url, "http://x"), h = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*" }, base = `http://127.0.0.1:${srv.address().port}`;
    if (q.method === "OPTIONS") { s.writeHead(204, h); return s.end(); }
    const addr = (i) => raw ? `${base}/play/K7F3A9QX21/${i}` : form === "key" ? `${base}/iptv/K7F3A9QX21/${i}/index.m3u8` : `${base}/ch${i}/index.m3u8`;
    if (u.pathname === "/pl.m3u") { s.writeHead(200, h); return s.end(`#EXTM3U url-tvg="${base}/epg.xml"\n` + Array.from({ length: count }, (_, i) => `#EXTINF:-1 tvg-id="c${i}" catchup="shift" catchup-days="5" group-title="Общие",${i === 7 ? "Канал 7 HD" : i === 8 ? "Канал 7 FHD" : "Канал " + (i + 1)}\n${addr(i)}`).join("\n")); }
    if (u.pathname === "/epg.xml") { s.writeHead(200, h); const t0 = Math.floor(now / 36e5) * 36e5 - 30 * 36e5; let x = `<?xml version="1.0"?><tv>`; for (let i = 0; i < count; i++) x += `<channel id="c${i}"><display-name>Канал ${i + 1}</display-name></channel>`; for (let i = 0; i < count; i++) for (let k = 0; k < 40; k++) x += `<programme start="${stamp(t0 + k * 36e5)}" stop="${stamp(t0 + (k + 1) * 36e5)}" channel="c${i}"><title>Передача ${k}</title><desc>Описание</desc></programme>`; return s.end(x + "</tv>"); }
    const m = /^\/(?:iptv\/\w+|play\/\w+)\/(\d+)|^\/ch(\d+)\//.exec(u.pathname);
    if (m) {
      const ch = Number(m[1] ?? m[2]), own = Number(u.searchParams.get("sid")) || 0;
      hits.push({ at: now, ch, own });
      let v = own ? views[own - 1] : null;
      if (!v) {
        const others = views.filter((x) => !x.refused && (x.open || now - x.last < 3000)); // still loading, or did a moment ago
        v = { n: ++sid, ch, at: now, last: now, beside: others.map((x) => x.n), utc: u.searchParams.get("utc") ? 1 : 0, refused: o.refuse || (o.limit > 0 && others.length >= o.limit), ua: 0 };
        views.push(v);
        if (v.refused) { s.writeHead(403, h); return s.end(); }
      }
      v.last = now;
      if (raw) { v.open = true; s.writeHead(200, { ...h, "Content-Type": "video/mp2t" }); let i = 0; const push = () => { v.last = Date.now(); s.write(fs.readFileSync(`seg/${i++ % SEG}.ts`)); }; push(); push(); const id = setInterval(push, LEN * 1000); openRaw.add(s); s.on("close", () => { clearInterval(id); v.open = false; v.last = 0; openRaw.delete(s); v.closed = Date.now(); }); return; }
      const go = () => { s.writeHead(200, { ...h, "Content-Type": "application/vnd.apple.mpegurl" });
        if (!own) return s.end(`#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,CODECS="avc1.42c01e,mp4a.40.2"\n${q.url.split("?")[0].split("/").pop()}?sid=${v.n}${v.utc ? "&utc=1" : ""}\n`);
        if (v.utc) return s.end(`#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:0\n#EXT-X-PLAYLIST-TYPE:VOD\n` + Array.from({ length: SEG }, (_, i) => `#EXTINF:2,\n${base}/seg/${v.n}/${i}.ts`).join("\n") + "\n#EXT-X-ENDLIST\n");
        const n = Math.floor(Date.now() / 2000); let t = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${Math.ceil((n - 6) / SEG)}\n`;
        for (let i = n - 6; i < n; i++) t += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\n${base}/seg/${v.n}/${i % SEG}.ts\n`; s.end(t); };
      return own || !o.slow ? go() : void setTimeout(go, o.slow);
    }
    const g = /^\/seg\/(\d+)\/(\d+)\.ts/.exec(u.pathname);
    if (g) { const v = views[Number(g[1]) - 1]; if (v) { v.last = now; v.seg = (v.seg ?? 0) + 1; } if (o.refuse) { s.writeHead(403, h); return s.end(); } s.writeHead(200, { ...h, "Content-Type": "video/mp2t" }); return s.end(fs.readFileSync(`seg/${g[2]}.ts`)); }
    s.writeHead(404, h); s.end();
  });
  await new Promise((r) => srv.listen(0, "127.0.0.1", r));
  // A viewing "beside": another one went on loading after this one had begun.
  const report = (from) => { const l = views.filter((v) => v.n > from); const wrong = l.filter((v) => v.beside.some((b) => views[b - 1].last > v.at + 50)); return { views: l.length, beside: wrong.length, refused: l.filter((v) => v.refused).length, list: l.map((v) => `${v.ch + 1}${v.utc ? "a" : ""}${v.refused ? "x" : ""}${v.seg ? "" : "-"}`).join(" ") }; };
  return { url: `http://127.0.0.1:${srv.address().port}/pl.m3u`, views, o, last: () => sid, report, cut: () => { openRaw.forEach((s) => s.destroy()); }, close: () => { srv.close(); srv.closeAllConnections?.(); } };
}
export const seed = (url, settings = {}, extra = "") => `if(!localStorage.getItem("skmate.playlists.v1")){const S=(k,v)=>localStorage.setItem(k,typeof v==="string"?v:JSON.stringify(v));${extra}
S("skmate.playlists.v1",{list:[{id:"1",name:"Test",url:"${url}"}],activeId:"1"});S("skmate.settings.v1",${JSON.stringify({ language: "ru", theme: "dark", epgShared: false, weatherOn: false, updateOnStart: false, autoUpdate: false, metadataOn: false, ...settings })});S("skmate.termsAccepted","99");S("skmate.tgWelcome",String(Date.now()));S("skmate.preview273","1");S("skmate.msx.preview","1");S("skmate.profiles.v1",{profiles:[{id:"main",name:"A"}],activeId:"main"});}`;
