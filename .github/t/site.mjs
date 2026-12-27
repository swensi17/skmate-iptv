// Сайт со страницей Lite: site/; файл cut рядом рвёт скачивание на середине. Запросы с заголовками в site.txt
import http from "node:http"; import fs from "node:fs";
http.createServer((q, s) => {
  fs.appendFileSync("site.txt", `${q.method} ${q.url} ${JSON.stringify(q.headers)}\n`);
  let b; try { b = fs.readFileSync("site" + q.url); } catch { s.writeHead(404); return s.end(); }
  s.writeHead(200, { "Content-Length": b.length });
  if (fs.existsSync("cut") && q.url.endsWith(".js")) { s.write(b.subarray(0, b.length >> 1)); return setTimeout(() => s.destroy(), 300); }
  s.end(b);
}).listen(8001);
