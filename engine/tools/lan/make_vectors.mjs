// Writes the examples both apps test the phone's QR with, by Node's own crypto: neither app's code makes them.
// node engine/tools/lan/make_vectors.mjs > engine/core/src/test/resources/lan/test-vectors.json
import { createCipheriv, createHash, hkdfSync } from "node:crypto";

const u = (b) => Buffer.from(b).toString("base64url");
const derive = (key, info, size) => Buffer.from(hkdfSync("sha256", Buffer.from(key, "base64url"), Buffer.alloc(0), Buffer.from(info), size));
const seal = (raw, iv, plain) => {
  const c = createCipheriv("aes-256-gcm", raw, iv);
  return Buffer.concat([c.update(plain), c.final(), c.getAuthTag()]);
};
const frame = (header, file) => {
  const h = Buffer.from(JSON.stringify(header)), n = Buffer.alloc(4);
  n.writeUInt32BE(h.length);
  return Buffer.concat([n, h, file]);
};
const bytes = (n, step) => Buffer.from(Array.from({ length: n }, (_, i) => (i * step + 3) & 255));

const LAN = "skmate-lan-v1", TV = "skmate-lan-v1 tv", MAIL = "skmate-mail-v1", TOPIC = "skmate-mail-v1 topic", ACK = "skmate-mail-v1 tv";
const key = u(bytes(32, 7)), other = u(bytes(32, 11)), iv = bytes(12, 5);
const m3u = { kind: "m3u", url: "http://tv.example/list.m3u?a=1&b=2", name: "Дом" };
const xtream = { kind: "xtream", server: "http://tv.example:8080", user: "ivan", password: "п@роль \"1\"", name: "" };

const send = (name, k, payload, nonce) => {
  const plain = JSON.stringify(payload);
  return { name, key: k, keyHeader: u(createHash("sha256").update("skmate-lan-v1:" + k).digest().subarray(0, 16)),
    cipherKeyHex: derive(k, LAN, 32).toString("hex"), plain, body: { v: 1, iv: u(nonce), data: u(seal(derive(k, LAN, 32), nonce, Buffer.from(plain))) } };
};
const good = send("m3u", key, m3u, iv);
const flipped = Buffer.from(good.body.data, "base64url");
flipped[3] ^= 1;
const file = Buffer.from("#EXTM3U\n#EXTINF:-1,Канал 1\nhttp://tv.example/1.ts\n");
const header = { kind: "m3u", name: "Файл", fileName: "list.m3u" };

console.log(JSON.stringify({
  about: "The key is 32 bytes, in the QR after # as base64url. The header is made of that text, HKDF-SHA-256 of the bytes, empty salt. AES-256-GCM, 12-byte iv, no additional data, the 16-byte tag at the end. base64url without =.",
  info: { send: LAN, take: TV, mail: MAIL, mailTopic: TOPIC, mailAnswer: ACK },
  send: [good, send("xtream", key, xtream, bytes(12, 9)), send("long name", other, { ...m3u, name: "Ж".repeat(60) }, bytes(12, 13))],
  refuse: [
    { name: "sealed with another key", key: other, body: good.body },
    { name: "one bit changed", key, body: { ...good.body, data: u(flipped) } },
    { name: "cut short", key, body: { ...good.body, data: good.body.data.slice(0, 30) } },
    { name: "iv of another length", key, body: { ...good.body, iv: u(bytes(11, 5)) } },
    { name: "another version", key, body: { ...good.body, v: 2 } },
  ],
  file: { about: "application/octet-stream: iv, then the sealed [4 bytes of the header's length, big-endian][header JSON][file]",
    key, header, file: u(file), body: u(Buffer.concat([iv, seal(derive(key, LAN, 32), iv, frame(header, file))])),
    taken: u(Buffer.concat([iv, seal(derive(key, TV, 32), iv, frame({ fileName: "owntv-backup.own" }, file))])) },
  mail: { about: "Through an MQTT broker: the phone publishes to <topic>/tv, the TV answers in <topic>/phone. QR: https://skmate.uz/add/?s=<id>#m=<key>",
    key, topic: "skmate/" + u(derive(key, TOPIC, 16)), plain: good.plain,
    message: { v: 1, iv: u(iv), data: u(seal(derive(key, MAIL, 32), iv, Buffer.from(good.plain))) },
    answerPlain: '{"ok":true}', answer: { v: 1, iv: u(iv), data: u(seal(derive(key, ACK, 32), iv, Buffer.from('{"ok":true}'))) } },
}, null, 2));
