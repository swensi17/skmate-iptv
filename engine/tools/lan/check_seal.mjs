// Checks the page's own crypto (engine/core/src/main/assets/lan/seal.js): published examples, the shared ones, and Node's
// crypto on random data. node engine/tools/lan/check_seal.mjs
import { readFileSync } from "node:fs";
import { createCipheriv, createHash, hkdfSync, randomBytes } from "node:crypto";
import assert from "node:assert/strict";
import vm from "node:vm";

const at = (p) => new URL(p, import.meta.url);
const box = { btoa, escape, unescape, encodeURIComponent, decodeURIComponent, Uint8Array, crypto };
vm.createContext(box);
vm.runInContext(readFileSync(at("../../core/src/main/assets/lan/seal.js"), "utf8"), box);
const S = box.SkSeal;
const hex = (b) => Buffer.from(b).toString("hex"), un = (h) => new Uint8Array(Buffer.from(h, "hex")), u8 = (t) => new Uint8Array(Buffer.from(t, "base64url"));
const same = (a, b, what) => assert.equal(hex(a), hex(b), what);

// FIPS 180-4
same(S.sha256(S.utf8("abc")), un("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"));
same(S.sha256(new Uint8Array(0)), un("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"));
// RFC 5869, test case 3: no salt, no info (its first 32 bytes)
same(S.hkdf(new Uint8Array(22).fill(11), new Uint8Array(0), 32), un("8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d"));
// The GCM specification, test cases 13, 14 and 15
same(S.sealWith(new Uint8Array(32), new Uint8Array(12), new Uint8Array(0)), un("530f8afbc74536b9a963b4f1c4cb738b"));
same(S.sealWith(new Uint8Array(32), new Uint8Array(12), new Uint8Array(16)), un("cea7403d4d606b6e074ec5d3baf39d18d0d1c8a799996bf0265b98b5d48ab919"));
same(S.sealWith(un("feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308"), un("cafebabefacedbaddecaf888"),
  un("d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b391aafd255")),
un("522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662898015adb094dac5d93471bdec1a502270e3cc6c"));

// The web app's own examples: its page and its TVs agree with ours.
for (const x of JSON.parse(readFileSync(at("../../core/src/test/resources/lan/web-examples.json"), "utf8")).examples) {
  assert.equal(S.id(x.key), x.mark, x.note);
  const raw = S.cipherKey(x.key, "skmate-lan-v1");
  assert.equal(hex(raw), x.cipherKeyHex, x.note);
  assert.equal(S.b64u(S.sealWith(raw, u8(x.body.iv), S.utf8(x.json))), x.body.data, x.note);
}

const v = JSON.parse(readFileSync(at("../../core/src/test/resources/lan/test-vectors.json"), "utf8"));
for (const x of v.send) {
  assert.equal(S.id(x.key), x.keyHeader, x.name);
  const raw = S.cipherKey(x.key, v.info.send);
  assert.equal(hex(raw), x.cipherKeyHex, x.name);
  assert.equal(S.b64u(S.sealWith(raw, u8(x.body.iv), S.utf8(x.plain))), x.body.data, x.name);
  assert.equal(S.text(S.openWith(raw, u8(x.body.iv), u8(x.body.data))), x.plain, x.name);
}
assert.equal(S.openWith(S.cipherKey(v.refuse[0].key, v.info.send), u8(v.refuse[0].body.iv), u8(v.refuse[0].body.data)), null);
assert.equal(S.openWith(S.cipherKey(v.refuse[1].key, v.info.send), u8(v.refuse[1].body.iv), u8(v.refuse[1].body.data)), null);
const taken = u8(v.file.taken);
assert.ok(hex(S.openWith(S.cipherKey(v.file.key, v.info.take), taken.subarray(0, 12), taken.subarray(12))).endsWith(hex(u8(v.file.file))));

for (let i = 0; i < 600; i++) {
  const key = randomBytes(32), iv = randomBytes(12), plain = randomBytes(i < 200 ? i : Math.floor(Math.random() * 5000));
  const c = createCipheriv("aes-256-gcm", key, iv), want = Buffer.concat([c.update(plain), c.final(), c.getAuthTag()]);
  const got = S.sealWith(new Uint8Array(key), new Uint8Array(iv), new Uint8Array(plain));
  same(got, want, `gcm ${plain.length}`);
  same(S.openWith(new Uint8Array(key), new Uint8Array(iv), got), plain);
  same(S.sha256(new Uint8Array(plain)), createHash("sha256").update(plain).digest());
  same(S.hkdf(new Uint8Array(key), new Uint8Array(iv), 32), Buffer.from(hkdfSync("sha256", key, Buffer.alloc(0), iv, 32)));
}
const big = new Uint8Array(12 << 20), t0 = performance.now();
S.sealWith(new Uint8Array(32), new Uint8Array(12), big);
console.log(`seal.js ok; 12 MB in ${Math.round(performance.now() - t0)} ms`);
