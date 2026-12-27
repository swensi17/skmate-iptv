import type { CompanionPayload } from "./desktop";
import { lanMark, lanOpen } from "./lanCrypto";
import { newKey } from "./pairCrypto";
import { sanePayload, toPayload } from "./phoneRelay";

/*
 * A playlist from a phone over the home Wi-Fi alone, on LG: the package's own service (platform/webos/service) opens a
 * page on the TV while the QR is on the screen, and the phone sends to it. No internet and no server of ours. The key
 * is made here and goes into the QR after the "#"; the service gets only its mark and hands over sealed boxes.
 *
 * The app's code comes over the air, the service only with the package: on an older package the TV answers that there is
 * no such service, and the window goes on to the QR through the internet without a word (canLan, `failed`).
 */
interface Bridge { onservicecallback: ((answer: string) => void) | null; call(uri: string, params: string): void; cancel?(): void }
type BridgeMaker = new () => Bridge;

const SERVICE = "luna://uz.skmate.iptv.service/";
/** A cold start of the service on a slow TV fits in this; a TV that says nothing at all has no such service. */
const OPEN_MS = 6_000;
/** The service closes the page when it has not heard this for 45 s. */
const ALIVE_MS = 15_000;
const LIFE_MS = 600_000;

/** This package has no service: not asked again until the app starts anew. */
let absent = false;

function makerHere(): BridgeMaker | null {
  const g = globalThis as unknown as { PalmServiceBridge?: BridgeMaker; WebOSServiceBridge?: BridgeMaker };
  return g.PalmServiceBridge ?? g.WebOSServiceBridge ?? null;
}

/** Whether the home network is worth trying: an LG TV whose package is not known to lack the service. */
export const canLan = (): boolean => !absent && makerHere() !== null && typeof crypto !== "undefined" && typeof crypto.getRandomValues === "function";
/** For tests: as after a start. */
export function forgetLan(): void { absent = false; }

export interface LanPage { url: string; address: string; pin: string; until: number }
export interface LanEvents {
  opened(page: LanPage): void;
  /** No page: this package has no service ("absent"), or the TV has no home address or no free port. */
  failed(why: "absent" | "network"): void;
  /** What the phone sent; null when it does not open or is no playlist. The page is closed by then. */
  came(p: CompanionPayload | null): void;
  /** The page is gone without a playlist: its ten minutes passed ("time"), or the network changed, or the service stopped ("lost"). */
  closed(why: "time" | "lost"): void;
}

/** Six random digits, each as likely as the others. */
function newPin(): string {
  const r = new Uint32Array(1);
  do crypto.getRandomValues(r); while ((r[0] as number) >= 4_294_000_000);
  return String((r[0] as number) % 1_000_000 + 1_000_000).slice(1);
}

/** Opens the page; the returned function closes it. No event comes after that, nor after `failed`, `came` and `closed`. */
export function openLan(on: LanEvents, maker: BridgeMaker | null = makerHere()): () => void {
  const key = newKey(), pinKey = newKey(), pin = newPin();
  let live = true, open = false;
  let main: Bridge | null = null, alive: ReturnType<typeof setInterval> | undefined;
  const ask = (method: string) => {
    if (!maker) return;
    try { const b = new maker(); b.onservicecallback = () => undefined; b.call(SERVICE + method, "{}"); } catch { /* the service is gone */ }
  };
  const stop = (tell: boolean) => {
    if (!live) return;
    live = false;
    clearTimeout(late); clearInterval(alive);
    if (tell) ask("close"); // the end of the subscription closes the page too; said twice, it is surely heard
    try { main?.cancel?.(); } catch { /* already gone */ }
  };
  const end = (f: () => void, tell = false) => { if (!live) return; stop(tell); f(); };
  const none = () => end(() => { absent = true; on.failed("absent"); });
  const late = setTimeout(none, OPEN_MS);
  const heard = (text: string) => {
    if (!live) return;
    let a: Record<string, unknown> = {};
    try { a = (JSON.parse(text) ?? {}) as Record<string, unknown>; } catch { return; }
    if (a.returnValue === false) {
      if (open) end(() => on.closed("lost"));
      else if (a.errorText === "no_address" || a.errorText === "no_port") end(() => on.failed("network"));
      else none();
    } else if (a.state === "open" && typeof a.address === "string" && typeof a.port === "number") {
      open = true;
      clearTimeout(late);
      alive = setInterval(() => ask("alive"), ALIVE_MS);
      const address = `${a.address}:${a.port}`;
      on.opened({ url: `http://${address}/#${key}`, address, pin, until: (Date.now() + LIFE_MS) / 1000 });
    } else if (a.state === "box") {
      const p = lanOpen(a.by === "pin" ? pinKey : key, String(a.iv), String(a.data));
      end(() => on.came(p && sanePayload(p) ? toPayload(p) : null));
    } else if (a.state === "closed") end(() => on.closed(a.why === "time" ? "time" : "lost"));
  };
  try {
    if (!maker) throw new Error("no bridge");
    main = new maker();
    main.onservicecallback = heard;
    main.call(`${SERVICE}open`, JSON.stringify({ subscribe: true, v: 1, token: lanMark(key), pin, pinToken: lanMark(pinKey), pinKey }));
  } catch { setTimeout(none, 0); }
  return () => stop(true);
}
