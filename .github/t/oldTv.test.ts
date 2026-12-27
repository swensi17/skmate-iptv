// 2.9.23 on the TV, the site already new: its QR, the new page, and the box opened by 2.9.23's own code.
import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
import { newKey, openSealed } from "./pairCrypto";
import { phoneLink } from "./phoneRelay";
import { parseWays } from "./ways";
it("reads the site's list and opens what the new page sends to its QR", async () => {
  expect(parseWays(JSON.parse(readFileSync("apps/tv/public/ways.json", "utf8")))).toHaveLength(1);
  const key = newKey(), link = new URL(phoneLink({ code: "123456", secret: "s", until: 0, key }));
  const els = new Map<string, any>(), el = (id: string) => els.get(id) ?? els.set(id, { value: "", hidden: id === "code", textContent: "", classList: { add() {}, remove() {}, toggle() {} }, addEventListener() {}, setAttribute() {}, focus() {}, click() {}, parentNode: { classList: { toggle() {} } } }).get(id);
  const sent: any[] = [];
  class NoBroker { constructor() { throw new Error("a broker was asked"); } }
  const fetch = (u: string, i?: any) => { if (/^\.\./.test(u)) return Promise.resolve({ json: async () => JSON.parse(readFileSync(`apps/tv/public/${u.slice(3)}`, "utf8")) }); sent.push([u, JSON.parse(i.body)]); return Promise.resolve({ status: 200 }); };
  const document = { getElementById: el, querySelectorAll: () => [], documentElement: {}, body: { classList: { add() {}, remove() {} } } };
  new Function("window", "document", "navigator", "location", "fetch", "matchMedia", "WebSocket", /<script>([\s\S]*)<\/script>/.exec(readFileSync("apps/tv/public/add/index.html", "utf8"))![1]!)({ crypto: globalThis.crypto, TextEncoder, WebSocket: NoBroker }, document, { language: "ru", onLine: true }, { search: link.search, hash: link.hash }, fetch, () => ({ matches: true }), NoBroker);
  el("server").value = "http://srv.tv"; el("user").value = "u"; el("pass").value = "p"; el("go").onclick();
  for (let i = 0; i < 50 && !sent.length; i++) await new Promise((ok) => setTimeout(ok, 20));
  expect(sent[0][0]).toBe("https://nutrokstore.xyz/skmate/tv/pair/send");
  expect(await openSealed(key, "123456", sent[0][1].payload.n, sent[0][1].payload.b)).toMatchObject({ kind: "xtream", server: "http://srv.tv", password: "p" });
});
it("passes over a broker in the list, and keeps its server", () => {
  expect(parseWays([{ id: "1", base: "nutrokstore.xyz/skmate/tv/pair" }, { id: "m1", mqtt: "b.example:8884/mqtt" }])).toEqual([{ id: "1", base: "nutrokstore.xyz/skmate/tv/pair" }]);
});
