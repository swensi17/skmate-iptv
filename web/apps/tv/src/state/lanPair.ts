import type { CompanionPayload } from "./desktop";
import { lanMark, lanOpen } from "./lanCrypto";
import { newKey } from "./pairCrypto";
import { sanePayload, toPayload } from "./phoneRelay";
import { type Bridge, type BridgeMaker, tizenBridge } from "./tizenBridge";

/*
 * A playlist from a phone over the home Wi-Fi alone: the package's own service (LG: platform/webos/service, over its bus;
 * Samsung: platform/tizen/service in the -wifi package, tizenBridge.ts) opens a page on the TV while the QR is on the screen,
 * and the phone sends to it. No internet and no server of ours. The key is made here and goes into the QR after the "#";
 * the service gets only its mark and hands over sealed boxes.
 *
 * The app's code comes over the air, the service only with the package: on an older package the TV answers that there is
 * no such service, and the window goes on to the QR through the internet and names the package that has it on LG (lanPackage).
 * A TV that says nothing is only slow: the internet's QR comes meanwhile (`slow`), and the next window asks again.
 */

const SERVICE = "luna://uz.skmate.iptv.service/";
/** Silent for this long: the viewer gets the other QR, the service is still waited for. */
const SLOW_MS = 4_000;
/** A cold start of the service on a slow TV fits in this. */
const OPEN_MS = 20_000;
/** The service closes the page when it has not heard this for 45 s. */
const ALIVE_MS = 15_000;
const LIFE_MS = 600_000;

/** The TV said that this package has no service: not asked again until the app starts anew. */
let absent = false;
/** How a TV says so: LG "Service does not exist: ...", an older service without "open" "Unknown method ...". */
const NONE = /not exist|not found|unknown (service|method)|no such/i;

function makerHere(): BridgeMaker | null {
  const g = globalThis as unknown as { PalmServiceBridge?: BridgeMaker; WebOSServiceBridge?: BridgeMaker };
  return g.PalmServiceBridge ?? g.WebOSServiceBridge ?? tizenBridge();
}

/** Whether the home network is worth trying: an LG or Samsung TV whose package is not known to lack the service. */
export const canLan = (): boolean => !absent && makerHere() !== null && typeof crypto !== "undefined" && typeof crypto.getRandomValues === "function";
/**
 * The package to install once for the QR of the home network; null unless the TV said that this one has no service. On
 * Samsung nothing is advised yet: the package with the service is with the testers (platform/tizen/qr.mjs).
 */
export const lanPackage = (): string | null => (!absent || !makerHere() || makerHere() === tizenBridge() ? null : "SkMate-IPTV-webos");
/** For tests: as after a start. */
export function forgetLan(): void { absent = false; }

export interface LanPage { url: string; address: string; pin: string; until: number }
export interface LanEvents {
  opened(page: LanPage): void;
  /** The service is silent so far. It is still waited for: `opened` or `failed` comes later. */
  slow?(): void;
  /** The phone has opened the page. */
  seen?(): void;
  /**
   * No page: this package has no service ("absent"), the TV has no home address or no free port ("network"), or the
   * service did not start this time ("later").
   */
  failed(why: "absent" | "network" | "later"): void;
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
    clearTimeout(slow); clearTimeout(late); clearInterval(alive);
    if (tell) ask("close"); // the end of the subscription closes the page too; said twice, it is surely heard
    try { main?.cancel?.(); } catch { /* already gone */ }
  };
  const end = (f: () => void, tell = false) => { if (!live) return; stop(tell); f(); };
  const slow = setTimeout(() => { if (live && !open) on.slow?.(); }, SLOW_MS);
  const late = setTimeout(() => end(() => on.failed("later"), true), OPEN_MS);
  const heard = (text: string) => {
    if (!live) return;
    let a: Record<string, unknown> = {};
    try { a = (JSON.parse(text) ?? {}) as Record<string, unknown>; } catch { return; }
    if (a.returnValue === false) {
      if (open) end(() => on.closed("lost"));
      else if (a.errorText === "no_address" || a.errorText === "no_port") end(() => on.failed("network"));
      else if (NONE.test(String(a.errorText))) end(() => { absent = true; on.failed("absent"); });
      else end(() => on.failed("later"));
    } else if (a.state === "open" && typeof a.address === "string" && typeof a.port === "number") {
      open = true;
      clearTimeout(slow); clearTimeout(late);
      alive = setInterval(() => ask("alive"), ALIVE_MS);
      const address = `${a.address}:${a.port}`;
      on.opened({ url: `http://${address}/#${key}`, address, pin, until: (Date.now() + LIFE_MS) / 1000 });
    } else if (a.state === "seen") on.seen?.();
    else if (a.state === "box") {
      const p = lanOpen(a.by === "pin" ? pinKey : key, String(a.iv), String(a.data));
      end(() => on.came(p && sanePayload(p) ? toPayload(p) : null));
    } else if (a.state === "closed") end(() => on.closed(a.why === "time" ? "time" : "lost"));
  };
  try {
    if (!maker) throw new Error("no bridge");
    main = new maker();
    main.onservicecallback = heard;
    main.call(`${SERVICE}open`, JSON.stringify({ subscribe: true, v: 1, token: lanMark(key), pin, pinToken: lanMark(pinKey), pinKey }));
  } catch { setTimeout(() => end(() => on.failed("later")), 0); }
  return () => stop(true);
}
