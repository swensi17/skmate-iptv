#!/bin/bash
# Пакет для стенда: оболочка принимает и подпись автора, и пробную; внутри сборка под номером 1, версия 2.7.0. Сайт с 2.9.35 в /tmp/d/site35.
set -e; K=/tmp/ota.pem; openssl genpkey -algorithm ed25519 -out $K; SKMATE_OTA_KEY=$K node scripts/package-tv.mjs > /tmp/p.log 2>&1 || { tail -20 /tmp/p.log; exit 1; }
ls -la release; cp -r release/webos /tmp/d/pkg; PUB=$(openssl pkey -in $K -pubout -outform DER | tail -c 32 | base64)
PUB=$PUB node -e '
const fs=require("fs"),f="/tmp/d/pkg/shell.js";let s=fs.readFileSync(f,"utf8");const a=/nacl\.sign\.detached\.verify\(utf8\(signed\.payload\), b64\(signed\.sig\), b64\(key \|\| PUBLIC_KEY\)\)/;if(!a.test(s)){console.log(s.slice(s.indexOf("detached")-200,s.indexOf("detached")+300));throw new Error("проверка подписи не найдена")}
s=s.replace(a,m=>`(${m} || ${m.replace("key || PUBLIC_KEY",JSON.stringify(process.env.PUB))})`);fs.writeFileSync(f,s);
const h="/tmp/d/pkg/index.html";let t=fs.readFileSync(h,"utf8"),n=0;t=t.replace(/(__SKMATE_EMBEDDED(?:_OLD)?__=\{"version":)"[^"]+","build":\d+/g,(m,p)=>{n++;return p+"\"2.7.0\",\"build\":1"});if(n!==2)throw new Error("вшитых "+n);fs.writeFileSync(h,t)'
mkdir -p /tmp/d/site35/old; cp -r apps/tv/dist/. /tmp/d/site35/; cp -r apps/tv/dist-old/. /tmp/d/site35/old/
node -e 'const fs=require("fs");for(const n of ["update.json","update-old.json"]){const m=JSON.parse(JSON.parse(fs.readFileSync("/tmp/d/site35/"+n)).payload);console.log("==МАНИФЕСТ",n,m.version,m.build,m.path,"\n"+m.notes)}'
