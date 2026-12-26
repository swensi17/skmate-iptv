// three "servers" on one HTTPS port, told apart by name: nutrokstore.xyz (code server 1), codes.example (2), skmate.uz (ways.json and /add/)
import fs from "node:fs"; import https from "node:https"; import path from "node:path"; import { execSync } from "node:child_process";
const T = { ".html": "text/html", ".js": "text/javascript", ".png": "image/png", ".json": "application/json", ".svg": "image/svg+xml" };
const C = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "content-type", "Access-Control-Allow-Methods": "GET, POST, OPTIONS" };
export const LIST = [{ id: "1", base: "nutrokstore.xyz/skmate/tv/pair" }, { id: "2", base: "codes.example/pair" }];
export const RULES = (port) => `MAP nutrokstore.xyz 127.0.0.1:${port} , MAP codes.example 127.0.0.1:${port} , MAP skmate.uz 127.0.0.1:${port} , MAP * ~NOTFOUND , EXCLUDE 127.0.0.1`;
export async function codes(port, site, up) { // up: { one, two, site } true = answers
  if (!fs.existsSync("k.pem")) execSync('openssl req -x509 -newkey rsa:2048 -nodes -keyout k.pem -out c.pem -days 9 -subj /CN=codes -addext "subjectAltName=DNS:nutrokstore.xyz,DNS:codes.example,DNS:skmate.uz" 2>/dev/null');
  const log = [], live = { one: new Map(), two: new Map() }; let n = 0;
  const srv = https.createServer({ key: fs.readFileSync("k.pem"), cert: fs.readFileSync("c.pem"), minVersion: "TLSv1" }, (q, s) => {
    const host = String(q.headers.host).split(":")[0], p = q.url.split("?")[0], who = host === "nutrokstore.xyz" ? "one" : host === "codes.example" ? "two" : "site";
    log.push(`${who} ${q.method} ${p}${up[who] ? "" : " (silent)"}`);
    if (!up[who]) return; // the request is swallowed
    if (q.method === "OPTIONS") { s.writeHead(204, C); return s.end(); }
    const say = (code, o) => { s.writeHead(code, { ...C, "Content-Type": "application/json" }); s.end(JSON.stringify(o)); };
    if (who === "site") { if (p === "/ways.json") return say(200, LIST); const f = path.join(site, p.endsWith("/") ? p + "index.html" : p); if (!fs.existsSync(f)) return say(404, {}); s.writeHead(200, { ...C, "Content-Type": T[path.extname(f)] ?? "application/octet-stream" }); return s.end(fs.readFileSync(f)); }
    let b = ""; q.on("data", (d) => { b += d; }); q.on("end", () => { const o = JSON.parse(b || "{}"), m = live[who];
      if (p.endsWith("/new")) { const code = String((who === "one" ? 111000 : 222000) + ++n); m.set(code, { secret: "s" + n }); return say(200, { code, secret: "s" + n, until: Date.now() / 1000 + 600 }); }
      const c = m.get(o.code);
      if (p.endsWith("/wait")) { if (!c || c.secret !== o.secret) return say(403, {}); if (c.payload) return say(200, { payload: c.payload }); c.wait = s; const t = setTimeout(() => { if (c.wait === s) { c.wait = null; say(200, { payload: null }); } }, 20000); s.on("close", () => clearTimeout(t)); return; }
      if (p.endsWith("/send")) { if (!c || c.payload) return say(404, {}); c.payload = o.payload; if (c.wait) { const w = c.wait; c.wait = null; w.writeHead(200, { ...C, "Content-Type": "application/json" }); w.end(JSON.stringify({ payload: c.payload })); } return say(200, { ok: true }); }
      say(404, {}); }); });
  srv.on("tlsClientError", () => undefined);
  await new Promise((r) => srv.listen(port, "127.0.0.1", r));
  return { log, live, close: () => { srv.close(); srv.closeAllConnections?.(); } };
}
