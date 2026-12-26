import fs from "node:fs"; import http from "node:http";
const SEG = fs.readdirSync("seg").filter((x) => x.endsWith(".ts")).length; const T0 = Date.now();
const log = (s) => fs.appendFileSync("srv.txt", `${((Date.now() - T0) / 1000).toFixed(2)} ${new Date().toISOString().slice(11, 23)} ${s}\n`);
const ch = (n, name, url, opt = "") => `#EXTINF:-1 tvg-id="c${n}" group-title="Общие",Канал ${n} ${name}\n${opt}${url}`;
const H = "http://10.0.2.2";
const list = "#EXTM3U\n" + [
  ch(1, "Обычный", `${H}:8000/live/1.m3u8`), ch(2, "МолчитVLC", `${H}:8001/live/2.m3u8`), ch(3, "МолчитVLC2", `${H}:8001/live/3.m3u8`),
  ch(4, "Медленный", `${H}:8003/live/4.m3u8`), ch(5, "ТолькоVLC", `${H}:8004/live/5.m3u8`), ch(6, "СвоёИмя", `${H}:8005/live/6.m3u8`, "#EXTVLCOPT:http-user-agent=VLC/9.9\n"),
  ch(7, "Jednotka", "http://212.102.38.45/live/test_jednotka_25p/playlist.m3u8"), ch(8, "Dvojka", "http://212.102.38.45/live/test_dvojka_25p/playlist.m3u8"), ch(9, "Markiza", "http://212.102.38.45/live/test_markiza_25p/playlist.m3u8"),
  ch(10, "Немой", `${H}:8002/live/10.m3u8`)].join("\n") + "\n";
function serve(port, wait) {
  const awake = new Set(); let id = 0;
  const srv = http.createServer((q, s) => {
    const me = ++id; const ua = (q.headers["user-agent"] || "").slice(0, 24); const p = new URL(q.url, "http://x").pathname;
    if (!p.startsWith("/seg/")) { log(`${port} #${me} ask ${p} [${ua}]`); }
    let done = false; s.on("close", () => { if (!done) log(`${port} #${me} closed unanswered [${ua}]`); });
    const go = () => {
      if (s.destroyed) return; done = true; awake.add(p); if (!p.startsWith("/seg/")) log(`${port} #${me} answer`);
      if (p === "/pl.m3u") { s.writeHead(200); return s.end(list); }
      if (p.startsWith("/seg/")) { s.writeHead(200, { "Content-Type": "video/mp2t" }); return fs.createReadStream("." + p).pipe(s); }
      if (!p.startsWith("/live/")) { s.writeHead(404); return s.end(); }
      s.writeHead(200, { "Content-Type": "application/vnd.apple.mpegurl" }); const n = Math.floor(Date.now() / 2000);
      let o = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${Math.floor((n - 6) / SEG)}\n`;
      for (let i = n - 6; i < n; i++) o += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\nhttp://${q.headers.host}/seg/${i % SEG}.ts\n`; s.end(o);
    };
    const ms = awake.has(p) && wait(ua) !== null ? 0 : wait(ua); if (ms === null) return; ms ? setTimeout(go, ms) : go();
  });
  srv.requestTimeout = 0; srv.listen(port, "0.0.0.0");
}
const vlc = (ua) => ua.startsWith("VLC/");
serve(8000, () => 0); serve(8001, (ua) => vlc(ua) ? null : 0); serve(8002, () => null);
serve(8003, () => 6500); serve(8004, (ua) => vlc(ua) ? 7000 : null); serve(8005, () => 0);
