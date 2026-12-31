#!/bin/bash
# ota.sh <папка web> <метка>: пакет для телевизора с пробным ключом и три обновления к нему в /tmp/d/pkg-<метка>.
set -e; cd "$1"; O=/tmp/d/pkg-$2; mkdir -p $O; K=/tmp/ota.pem; [ -f $K ] || openssl genpkey -algorithm ed25519 -out $K
SKMATE_OTA_KEY=$K node scripts/package-tv.mjs > /tmp/p.log 2>&1 || { tail -5 /tmp/p.log; exit 1; }
cp -r release/webos $O/app; PUB=$(openssl pkey -in $K -pubout -outform DER | tail -c 32 | base64)
sed -i "s#wH/bZZAXVNmtBjdxZbse/jcicgr9Djc071sEZDLOCyY=#$PUB#" $O/app/shell.js; grep -q "$PUB" $O/app/shell.js
K=$K O=$O node --input-type=module -e '
import fs from "node:fs"; import { createHash, createPrivateKey, sign } from "node:crypto";
const O = process.env.O, key = createPrivateKey(fs.readFileSync(process.env.K)), B = "1798111222333";
for (const n of [1, 2, 3]) for (const [d, up, sub] of [["dist", "update.json", "assets/"], ["dist-old", "update-old.json", "old/assets/"]]) {
  const m = JSON.parse(JSON.parse(fs.readFileSync("apps/tv/dist/" + up, "utf8")).payload), nb = String(+B + n), to = `${O}/ota${n}/${sub}`; fs.mkdirSync(to, { recursive: true }); if (String(m.build) !== B) throw new Error("номер " + m.build); m.build = +nb; let hit = 0, all = 0;
  for (const f of Object.keys(m.files)) { let b = fs.readFileSync(`apps/tv/${d}/assets/${f}`); if (/\.(js|chunk)$/.test(f) && b.includes(B)) { b = Buffer.from(b.toString("utf8").split(B).join(nb)); hit++; } fs.writeFileSync(to + f, b); m.files[f] = { size: b.length, sha256: createHash("sha256").update(b).digest("hex") }; all += b.length; }
  const payload = JSON.stringify(m); fs.writeFileSync(`${O}/ota${n}/${up}`, JSON.stringify({ payload, sig: sign(null, Buffer.from(payload), key).toString("base64") })); if (!hit) throw new Error("нет номера в " + d); console.log("== сборка", d, nb, (all / 1048576).toFixed(1) + " МБ"); }'
