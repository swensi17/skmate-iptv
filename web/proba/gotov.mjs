// node gotov.mjs <vyl> <ключ>: X (подписана, но ничего не рисует) и Z (чужая подпись) из B.
import fs from "node:fs"; import path from "node:path"; import { createHash, createPrivateKey, generateKeyPairSync, sign } from "node:crypto";
const [vyl, pem] = process.argv.slice(2), key = createPrivateKey(fs.readFileSync(pem)), alien = generateKeyPairSync("ed25519").privateKey;
for (const [x, k] of [["X", key], ["Z", alien]]) { fs.cpSync(path.join(vyl, "B"), path.join(vyl, x), { recursive: true });
  for (const f of ["update.json", "update-old.json"]) { const F = path.join(vyl, x, f), m = JSON.parse(JSON.parse(fs.readFileSync(F, "utf8")).payload);
    if (x === "X") { const b = Buffer.from('System.register([],function(){return{execute:function(){}}});'); fs.writeFileSync(path.join(vyl, x, m.path, m.entry), b); m.files[m.entry] = { size: b.length, sha256: createHash("sha256").update(b).digest("hex") }; m.build += 1; m.version = "2.9.34"; }
    const payload = JSON.stringify(m); fs.writeFileSync(F, JSON.stringify({ payload, sig: sign(null, Buffer.from(payload), k).toString("base64") })); } }
