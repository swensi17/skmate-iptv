import fs from "node:fs"; import http from "node:http"; import crypto from "node:crypto";
const SEG = fs.readdirSync("seg").filter((x) => x.endsWith(".ts")).length; const T0 = Date.now();
const log = (s) => fs.appendFileSync("srv.txt", `${((Date.now() - T0) / 1000).toFixed(2)} ${new Date().toISOString().slice(11, 23)} ${s}\n`);
const ch = (n, name, url, opt = "") => `#EXTINF:-1 tvg-id="c${n}" group-title="Общие",Канал ${n} ${name}\n${opt}${url}`;
const H = "http://10.0.2.2";
const list = "#EXTM3U\n" + [
  ch(1, "Обычный", `${H}:8000/live/1.m3u8`), ch(2, "МолчитVLC", `${H}:8001/live/2.m3u8`), ch(3, "МолчитVLC2", `${H}:8001/live/3.m3u8`),
  ch(4, "Медленный", `${H}:8003/live/4.m3u8`), ch(5, "ТолькоVLC", `${H}:8004/live/5.m3u8`), ch(6, "СвоёИмя", `${H}:8005/live/6.m3u8`, "#EXTVLCOPT:http-user-agent=VLC/9.9\n"),
  ch(7, "Jednotka", "http://212.102.38.45/live/test_jednotka_25p/playlist.m3u8"), ch(8, "Dvojka", "http://212.102.38.45/live/test_dvojka_25p/playlist.m3u8"), ch(9, "Markiza", "http://212.102.38.45/live/test_markiza_25p/playlist.m3u8"),
  ch(10, "Немой", `${H}:8002/live/10.m3u8`)].join("\n") + "\n";
const list3 = "#EXTM3U\n" + [1, 2, 3].map((n) => ch(n, "Обычный", `${H}:8000/live/${n}.m3u8`)).concat([4, 5, 6].map((n) => ch(n, "Медленный", `${H}:8003/live/${n}.m3u8`))).join("\n") + "\n";
const list4 = "#EXTM3U\n" + ch(1, "Петля", `${H}:8000/live/1.m3u8`) + "\n" + ch(2, "Dvojka", "http://212.102.38.45/live/test_dvojka_25p/playlist.m3u8", "#EXTVLCOPT:http-user-agent=Mozilla/5.0\n") + "\n" + ch(3, "Петля2", `${H}:8000/live/9.m3u8`) + "\n";
const list5 = "#EXTM3U\n" + Array.from({ length: 14 }, (_, i) => ch(i + 1, i < 9 ? "Обычный" : "Небыстрый", `${H}:${i < 9 ? 8007 : 8009}/iptv/K7F3A9QX21/${i + 1}/index.m3u8`)).join("\n") + "\n";
// Counts viewings: a playlist opened by its own address is a new one, its variant and pieces carry the number.
const views = [];
function counting(port, slow) {
  http.createServer((q, s) => {
    const u = new URL(q.url, "http://x"), now = Date.now(), sid = Number(u.searchParams.get("sid")) || 0;
    if (u.pathname.startsWith("/seg/")) { const v = views[sid - 1]; if (v) { v.last = now; v.seg++; } s.writeHead(200, { "Content-Type": "video/mp2t" }); return fs.createReadStream("." + u.pathname).pipe(s); }
    const c = u.pathname.split("/")[3]; const head = () => s.writeHead(200, { "Content-Type": "application/vnd.apple.mpegurl" });
    if (!sid) { const v = { n: views.length + 1, c, at: now, last: now, seg: 0 }; views.push(v); const near = views.filter((x) => x !== v && now - x.last < 2500).map((x) => x.n); log(`count view ${v.n} channel ${c} near ${near.join(",") || "-"} [${(q.headers["user-agent"] || "").slice(0, 24)}]`);
      for (const n of near) setTimeout(() => { if (views[n - 1].last > v.at + 150) log(`count BESIDE view ${v.n} (channel ${c}) while view ${n} (channel ${views[n - 1].c}) went on ${views[n - 1].last - v.at} ms`); }, 6000);
      return void setTimeout(() => { head(); s.end(`#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360,CODECS="avc1.42c01e,mp4a.40.2"\nindex.m3u8?sid=${v.n}\n`); }, slow); }
    views[sid - 1].last = now; head(); const n = Math.floor(now / 2000); let o = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${Math.ceil((n - 6) / SEG)}\n`;
    for (let i = n - 6; i < n; i++) o += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\nhttp://${q.headers.host}/seg/${i % SEG}.ts?sid=${sid}\n`; s.end(o);
  }).listen(port, "0.0.0.0");
}
const KEY = Buffer.from("00112233445566778899aabbccddeeff", "hex"); const two = (n) => String(n).padStart(2, "0"); const stamp = (t) => { const d = new Date(t); return `${d.getUTCFullYear()}${two(d.getUTCMonth() + 1)}${two(d.getUTCDate())}${two(d.getUTCHours())}${two(d.getUTCMinutes())}00 +0000`; };
const list2 = `#EXTM3U url-tvg="${H}:8000/epg.xml" catchup="append" catchup-days="3" catchup-source="?offset=-\${offset}"\n` + ch(1, "Шифр", `${H}:8006/live/11.m3u8`, "#EXTVLCOPT:http-user-agent=HlsWinkPlayer\n") + "\n" + ch(12, "Шифр2", `${H}:8006/live/12.m3u8`, "#EXTVLCOPT:http-user-agent=HlsWinkPlayer\n") + "\n";
function epg() { let x = '<?xml version="1.0"?><tv>'; const t0 = Math.floor(Date.now() / 18e5) * 18e5 - 24 * 36e5; for (const c of ["c1", "c12"]) x += `<channel id="${c}"><display-name>${c}</display-name></channel>`; for (const c of ["c1", "c12"]) for (let k = 0; k < 80; k++) x += `<programme start="${stamp(t0 + k * 18e5)}" stop="${stamp(t0 + (k + 1) * 18e5)}" channel="${c}"><title>Передача ${k}</title></programme>`; return x + "</tv>"; }
function serve(port, wait) {
  const awake = new Set(); let id = 0;
  const srv = http.createServer((q, s) => {
    const me = ++id; const ua = (q.headers["user-agent"] || "").slice(0, 24); const p = new URL(q.url, "http://x").pathname;
    if (!p.startsWith("/seg/")) { log(`${port} #${me} ask ${q.url} [${ua}]`); }
    let done = false; s.on("close", () => { if (!done) log(`${port} #${me} closed unanswered [${ua}]`); });
    const go = () => {
      if (s.destroyed) return; done = true; awake.add(p); if (!p.startsWith("/seg/")) log(`${port} #${me} answer`);
      if (p === "/pl5.m3u") { s.writeHead(200); return s.end(list5); }
      if (p === "/pl4.m3u") { s.writeHead(200); return s.end(list4); }
      if (p === "/pl3.m3u") { s.writeHead(200); return s.end(list3); }
      if (p === "/pl2.m3u") { s.writeHead(200); return s.end(list2); }
      if (p === "/epg.xml") { s.writeHead(200); return s.end(epg()); }
      if (port === 8006) {
        if (!ua.startsWith("HlsWink")) { log(`8006 403 ${p} [${ua}]`); s.writeHead(403); return s.end(); }
        if (p === "/key") { s.writeHead(200); return s.end(KEY); }
        if (p.startsWith("/seg/")) { s.writeHead(200, { "Content-Type": "video/mp2t" }); const c = crypto.createCipheriv("aes-128-cbc", KEY, Buffer.alloc(16, 7)); return s.end(Buffer.concat([c.update(fs.readFileSync("." + p)), c.final()])); }
      }
      if (p === "/pl.m3u") { s.writeHead(200); return s.end(list); }
      if (p.startsWith("/seg/")) { s.writeHead(200, { "Content-Type": "video/mp2t" }); return fs.createReadStream("." + p).pipe(s); }
      if (!p.startsWith("/live/")) { s.writeHead(404); return s.end(); }
      s.writeHead(200, { "Content-Type": "application/vnd.apple.mpegurl" }); const n = Math.floor(Date.now() / 2000);
      let o = `#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n${port === 8006 ? `#EXT-X-KEY:METHOD=AES-128,URI="/key",IV=0x${"07".repeat(16)}\n` : ""}#EXT-X-MEDIA-SEQUENCE:${n - 6}\n#EXT-X-DISCONTINUITY-SEQUENCE:${p === "/live/9.m3u8" ? Math.ceil((n - 6) / SEG) : Math.floor((n - 6) / SEG)}\n`;
      for (let i = n - 6; i < n; i++) o += `${i % SEG === 0 ? "#EXT-X-DISCONTINUITY\n" : ""}#EXTINF:2,\nhttp://${q.headers.host}/seg/${i % SEG}.ts\n`; s.end(o);
    };
    const ms = (awake.has(p) || p.startsWith("/seg/")) && wait(ua) !== null ? 0 : wait(ua); if (ms === null) return; ms ? setTimeout(go, ms) : go();
  });
  srv.requestTimeout = 0; srv.listen(port, "0.0.0.0");
}
const vlc = (ua) => ua.startsWith("VLC/");
serve(8000, () => 0); serve(8001, (ua) => vlc(ua) ? null : 0); serve(8002, () => null);
serve(8003, () => 6500); serve(8004, (ua) => vlc(ua) ? 7000 : null); serve(8005, () => 0); serve(8006, () => 0);

counting(8007, 100); counting(8009, 3000);

// The player engine's archive. The mode is read from a file at every request: ok | off | cut | bad.
http.createServer((q, s) => {
  const mode = fs.existsSync("engmode") ? fs.readFileSync("engmode", "utf8").trim() : "ok", name = q.url.split("/").pop();
  log(`engine ask ${name} mode ${mode} range ${q.headers.range || "-"}`);
  if (mode === "off" || !fs.existsSync("eng/" + name)) { s.writeHead(404); return s.end(); }
  const all = Buffer.from(fs.readFileSync("eng/" + name)); if (mode === "bad") all.fill(7, all.length - 3000000, all.length - 2000000);
  const from = Number((/bytes=(\d+)-/.exec(q.headers.range || "") || [])[1] || 0);
  if (from >= all.length) { s.writeHead(416); return s.end(); }
  s.writeHead(from ? 206 : 200, { "Content-Length": all.length - from, "Accept-Ranges": "bytes", ...(from ? { "Content-Range": `bytes ${from}-${all.length - 1}/${all.length}` } : {}) });
  if (mode === "cut") { s.write(all.subarray(from, from + 3000000)); return void setTimeout(() => { s.destroy(); log("engine cut"); }, 9000); }
  // A trickle until the mode changes: the file comes at the moment the test wants.
  if (mode === "slow") { let at = from; const t = setInterval(() => { if (s.destroyed) return clearInterval(t); const now = fs.readFileSync("engmode", "utf8").trim(); if (now !== "slow") { clearInterval(t); return s.end(all.subarray(at)); } s.write(all.subarray(at, at + 20000)); at += 20000; }, 1000); return; }
  s.end(all.subarray(from)); s.on("finish", () => log("engine sent"));
}).listen(8010, "0.0.0.0");
