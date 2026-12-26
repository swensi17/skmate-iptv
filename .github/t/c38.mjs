// builds c38/t.html: pairCrypto before and after the fix, in ES5, with a box sealed here
import fs from "node:fs"; import { createRequire } from "node:module"; import { execSync } from "node:child_process";
const ts = createRequire(process.cwd() + "/web/package.json")("typescript"), dir = "web/apps/tv/src/state/";
const es5 = (t) => ts.transpileModule(t, { compilerOptions: { target: "ES5", module: "CommonJS" } }).outputText;
const now = fs.readFileSync(dir + "pairCrypto.ts", "utf8"), gcm = fs.readFileSync(dir + "gcm.ts", "utf8"), was = execSync("git show 508e4ebb1fbfcf2c574bb14b3b9e7242fd07f7ea:" + dir + "pairCrypto.ts").toString();
const key = Buffer.alloc(32, 7), iv = Buffer.alloc(12, 3), k = await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["encrypt"]);
const box = Buffer.from(await crypto.subtle.encrypt({ name: "AES-GCM", iv, additionalData: new TextEncoder().encode("skmate-pair-v1:123456"), tagLength: 128 }, k, new TextEncoder().encode(JSON.stringify({ kind: "m3u", url: "http://srv.example/плейлист.m3u" }))));
fs.copyFileSync(fs.readdirSync("b/dist-old/assets").filter((f) => /^polyfills/.test(f)).map((f) => "b/dist-old/assets/" + f)[0], "c38/poly.js");
const mod = (n, t) => `M["${n}"]=function(exports,require){${es5(t)}};`;
fs.writeFileSync("c38/t.html", `<meta charset=utf-8><script>(function(){var x=new XMLHttpRequest();x.open("POST","/r",false);x.send("at page open")})();window.onerror=function(m,f,l){var x=new XMLHttpRequest();x.open("POST","/r");x.send("PAGE ERROR "+m+" "+f+":"+l)}</script><script src="poly.js"></script><script>
var M={};${mod("./gcm", gcm)}${mod("now", now)}${mod("was", was)}function req(n){var e={};M[n](e,req);return e}
var out={polyRepeat:!/native/.test(String("".repeat)),ua:(/Chrome\\/[0-9.]+/.exec(navigator.userAgent)||[""])[0]},A=[${JSON.stringify(key.toString("base64url"))},"123456",${JSON.stringify(iv.toString("base64url"))},${JSON.stringify(box.toString("base64url"))}];
function send(){var x=new XMLHttpRequest();x.open("POST","/r");x.send(JSON.stringify(out))}
function say(m){var x=new XMLHttpRequest();x.open("POST","/r",false);x.send("at "+m)}say("scripts ran");
function step(n,f){return function(){say(n);return Promise.resolve().then(f).then(function(v){out[n]=v},function(e){out[n]="ERR "+(e&&(e.name+" "+e.message))})}}
var N=req("now"),W=req("was"),raw=N.fromB64u(A[0]);
step("canSeal",function(){return N.canSeal()})()
.then(step("engineOpens",function(){return crypto.subtle.importKey("raw",raw,"AES-GCM",false,["decrypt"]).then(function(k){return crypto.subtle.decrypt({name:"AES-GCM",iv:N.fromB64u(A[2]),additionalData:new TextEncoder().encode("skmate-pair-v1:123456"),tagLength:128},k,N.fromB64u(A[3]))}).then(function(b){return b.byteLength})}))
.then(step("decodeBuffer",function(){return new TextDecoder().decode(new Uint8Array([65]).buffer)}))
.then(step("before",function(){return W.openSealed(A[0],A[1],A[2],A[3])}))
.then(step("after",function(){return N.openSealed(A[0],A[1],A[2],A[3])}))
.then(step("jsAlone",function(){var t=N.fromB64u(A[3]);return req("./gcm").gcmOpen(raw,N.fromB64u(A[2]),new TextEncoder().encode("skmate-pair-v1:123456"),t)!==null}))
.then(step("canType",function(){return N.canType()})).then(send,send);
</script>`);
