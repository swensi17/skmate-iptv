import type { CompanionPayload } from "./desktop";
import { markOf } from "./lanCrypto";
import { newKey, openSealed } from "./pairCrypto";
import { sanePayload, toPayload } from "./phoneRelay";
import { brokersNow, refreshWays } from "./ways";

/*
 * The spare way through the internet: an MQTT broker of our own, for a phone or a TV whose provider closes the code
 * server. None is set up yet: with no { "id", "mqtt" } entry in ways.json (ways.ts) nothing here runs. No public broker
 * belongs there: ntfy.sh refuses pages of other sites, HiveMQ's and EMQX's are for trials only. Only a sealed box
 * travels (pairCrypto.ts), and only with the key from the QR, never with typed digits. The mailbox's name and the TV's
 * answer are made from the key on both sides, so one QR serves the code server and the broker. The phone's half is in
 * public/add/index.html.
 *
 *   topic   skmate/<mark of the key>        the phone's box {"v":1,"n":nonce,"b":sealed}, additional data: the topic
 *   topic/r                                 the TV's "taken", a second mark: a broker's own answer says nothing of the TV
 *
 * MQTT 3.1.1 over wss, as little of it as this needs.
 */
const LIST_MS = 3_000;
/** The brokers of the site's list, asked for now or kept from the last time. */
const brokersSoon = (): Promise<string[]> => Promise.race([refreshWays(), new Promise((ok) => { setTimeout(ok, LIST_MS); })]).then(brokersNow);

export const dropTopic = (key: string): string => `skmate/${markOf("skmate-drop-v1:", key)}`;
export const dropAnswer = (key: string): string => markOf("skmate-drop-ok-v1:", key);

const ascii = (s: string): number[] => s.split("").map((c) => c.charCodeAt(0));
const str = (s: string): number[] => [s.length >> 8, s.length & 255, ...ascii(s)];
function packet(head: number, body: number[]): Uint8Array {
  const size: number[] = [];
  let n = body.length;
  do { size.push((n & 127) | (n > 127 ? 128 : 0)); n >>= 7; } while (n > 0);
  return new Uint8Array([head, ...size, ...body]);
}
/** Every text here is ASCII. The broker gives up a silent line after a minute and a half. */
export const mqtt = {
  connect: (id: string) => packet(0x10, [...str("MQTT"), 4, 2, 0, 60, ...str(id)]),
  subscribe: (topic: string) => packet(0x82, [0, 1, ...str(topic), 1]),
  publish: (topic: string, text: string) => packet(0x30, [...str(topic), ...ascii(text)]),
  ack: (hi: number, lo: number) => new Uint8Array([0x40, 2, hi, lo]),
  ping: () => new Uint8Array([0xc0, 0]),
};
const MAX_PACKET = 32_768;

/** Cuts a stream of bytes into packets, wherever the frames end; false for a packet longer than any of ours. */
export function mqttReader(on: (head: number, body: Uint8Array) => void): (chunk: Uint8Array) => boolean {
  let rest = new Uint8Array(0);
  return (chunk) => {
    const all = new Uint8Array(rest.length + chunk.length);
    all.set(rest); all.set(chunk, rest.length);
    let at = 0;
    for (;;) {
      let size = 0, i = at + 1, shift = 0, byte = 128;
      while (byte & 128 && i < all.length && shift < 28) { byte = all[i++] as number; size += (byte & 127) * Math.pow(2, shift); shift += 7; }
      if (size > MAX_PACKET || (byte & 128 && shift >= 28)) return false;
      if (byte & 128 || i + size > all.length) break;
      on(all[at] as number, all.subarray(i, i + size));
      at = i + size;
    }
    rest = all.slice(at);
    return true;
  };
}

const PING_MS = 40_000;
const FIRST_MS = 12_000;

/**
 * Waits at every broker for a box sealed with [key]. [ready]: at least one took the subscription. What does not open
 * is somebody else's noise and is passed over. The returned function ends it; [came] ends it by itself.
 */
export function openDrop(key: string, on: { ready(): void; came(p: CompanionPayload): void }, brokers: () => Promise<readonly string[]> = brokersSoon): () => void {
  const topic = dropTopic(key), shut: Array<() => void> = [];
  let live = true;
  const stop = () => { live = false; shut.forEach((f) => f()); };
  const join = (at: string, wait: number) => {
    if (!live) return;
    let ws: WebSocket, ping: ReturnType<typeof setInterval> | undefined, over = false, held = false;
    const end = () => { if (over) return; over = true; clearInterval(ping); clearTimeout(silent); try { ws.close(); } catch { /* never opened */ } };
    const lost = () => { if (over) return; end(); if (live) { const next = held ? 3_000 : Math.min(wait * 2, 30_000); const id = setTimeout(() => join(at, next), wait); shut.push(() => clearTimeout(id)); } };
    const silent = setTimeout(lost, FIRST_MS);
    try { ws = new WebSocket(`wss://${at}`, "mqtt"); } catch { clearTimeout(silent); return; }
    ws.binaryType = "arraybuffer";
    shut.push(end);
    const read = mqttReader((head, body) => {
      if (over) return;
      const kind = head >> 4;
      if (kind === 2) { if (body[1] !== 0) lost(); else ws.send(mqtt.subscribe(topic)); } // connected, or refused
      else if (kind === 9) { // the subscription, or its refusal
        if ((body[2] ?? 128) > 2) { lost(); return; }
        held = true;
        clearTimeout(silent);
        ping = setInterval(() => { try { ws.send(mqtt.ping()); } catch { lost(); } }, PING_MS);
        on.ready();
      } else if (kind === 3) {
        let i = 2 + (((body[0] as number) << 8) | (body[1] as number));
        const name = String.fromCharCode(...Array.from(body.subarray(2, i)));
        if ((head >> 1) & 3) { ws.send(mqtt.ack(body[i] as number, body[i + 1] as number)); i += 2; }
        if (name !== topic) return;
        void take(body.subarray(i)).then((p) => {
          if (!p || !live) return;
          try { ws.send(mqtt.publish(`${topic}/r`, dropAnswer(key))); } catch { /* the playlist is here all the same */ }
          stop();
          on.came(p);
        });
      }
    });
    ws.onopen = () => ws.send(mqtt.connect(`sk${newKey().replace(/[^A-Za-z0-9]/g, "").slice(0, 16)}`));
    ws.onmessage = (e) => { if (!read(new Uint8Array(e.data as ArrayBuffer))) lost(); };
    ws.onclose = ws.onerror = lost;
  };
  const take = async (bytes: Uint8Array): Promise<CompanionPayload | null> => {
    try {
      const o = JSON.parse(String.fromCharCode(...Array.from(bytes))) as { v?: unknown; n?: unknown; b?: unknown };
      if (o.v !== 1 || typeof o.n !== "string" || typeof o.b !== "string") return null;
      const p = await openSealed(key, topic, o.n, o.b);
      return p && sanePayload(p) ? toPayload(p) : null;
    } catch { return null; }
  };
  void brokers().then((list) => list.forEach((at) => join(at, 3_000)));
  return stop;
}
