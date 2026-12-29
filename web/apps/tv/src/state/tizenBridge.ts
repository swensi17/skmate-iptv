/*
 * Samsung's way to the service inside its -wifi package (platform/tizen/service): the same calls and answers as over LG's
 * bus, so that lanPair.ts does not know which TV it is on. The app launches the service with a port and two random marks
 * inside the launch request, then asks it over 127.0.0.1 with its own mark and believes only answers with the service's.
 */
import { newKey } from "./pairCrypto";

export interface Bridge { onservicecallback: ((answer: string) => void) | null; call(uri: string, params: string): void; cancel?(): void }
export type BridgeMaker = new () => Bridge;

interface TizenLaunch {
  application: {
    launchAppControl(control: unknown, id: string, done: () => void, failed: (e: { name?: string }) => void): void;
    getCurrentApplication(): { appInfo?: { packageId?: string } };
  };
  ApplicationControl: new (operation: string, uri: null, mime: null, category: null, data: unknown[]) => unknown;
  ApplicationControlData: new (key: string, value: string[]) => unknown;
}
interface Told { state: string; why?: string; address?: string; port?: number; seen?: boolean; box?: { by: string; iv: string; data: string } }

/** The first questions come often: the service is starting. */
const START_MS = 400;
const TICK_MS = 1_000;
const ANSWER_MS = 3_000;
/** No answer with the right mark by then: the port may be another's, the launch is repeated with a new one. */
const AGAIN_MS = [5_000, 11_000];
/** So many questions in a row without an answer from a service that did answer: it is gone. */
const GONE = 4;

const tizenHere = (): TizenLaunch | null => {
  const t = (globalThis as unknown as { tizen?: Partial<TizenLaunch> }).tizen;
  return typeof t?.application?.launchAppControl === "function" && t.ApplicationControl && t.ApplicationControlData ? t as TizenLaunch : null;
};
/** The number of the TV's Tizen, 0 when it does not say. */
const tizenVersion = (): number => Number(/Tizen[ /](\d+)/i.exec(typeof navigator === "undefined" ? "" : navigator.userAgent ?? "")?.[1] ?? 0);

/** Tizen 2.4 runs no service, and no package can give it one. */
export const tizenBridge = (): BridgeMaker | null => (tizenHere() && !(tizenVersion() > 0 && tizenVersion() < 3) ? TizenBridge : null);

class TizenBridge implements Bridge {
  onservicecallback: ((answer: string) => void) | null = null;
  private live = false;
  private port = 0;
  private app = "";
  private service = "";
  private params: Record<string, unknown> = {};
  private asking: XMLHttpRequest | null = null;
  private next: ReturnType<typeof setTimeout> | undefined;
  private again: ReturnType<typeof setTimeout>[] = [];
  private met = false;
  private missed = 0;
  private open = false;
  private seen = false;

  /** Only "open" does something: its questions say the app is alive, and `cancel` closes the page. */
  call(uri: string, params: string): void {
    if (!/\/open$/.test(uri)) return;
    this.params = JSON.parse(params) as Record<string, unknown>;
    this.live = true;
    this.launch();
    this.again = AGAIN_MS.map((ms) => setTimeout(() => { if (this.live && !this.met) this.launch(); }, ms));
  }

  cancel(): void {
    if (!this.live) return;
    this.quiet();
    if (this.met) this.send({ ask: "close" }, () => undefined);
  }

  private quiet(): void {
    this.live = false;
    clearTimeout(this.next);
    for (const t of this.again) clearTimeout(t);
    const x = this.asking;
    this.asking = null;
    try { x?.abort(); } catch { /* already over */ }
  }

  private say(o: Record<string, unknown>): void { this.onservicecallback?.(JSON.stringify(o)); }
  private fail(why: string): void { this.quiet(); this.say({ returnValue: false, errorText: why }); }

  private launch(): void {
    const t = tizenHere();
    if (!t) { this.fail("no launch"); return; }
    clearTimeout(this.next);
    try { this.asking?.abort(); } catch { /* already over */ }
    this.asking = null;
    const r = new Uint16Array(1);
    crypto.getRandomValues(r);
    this.port = 20_000 + (r[0] as number) % 40_000;
    this.app = newKey();
    this.service = newKey();
    const no = (e: { name?: string } | undefined) => {
      if (!this.live || this.met) return;
      // NotFoundError: the package has no such service. SecurityError: it has not even the right to launch one.
      this.fail(/^(NotFound|Security)Error$/.test(String(e?.name)) ? "service does not exist" : "launch failed");
    };
    try {
      const own = t.application.getCurrentApplication().appInfo?.packageId || "SkMateIPTV";
      const data = new t.ApplicationControlData("skmate-qr", [JSON.stringify({ v: 1, port: this.port, app: this.app, service: this.service })]);
      t.application.launchAppControl(new t.ApplicationControl("http://tizen.org/appcontrol/operation/default", null, null, null, [data]), `${own}.Service`, () => undefined, no);
    } catch (e) { const err = e as { name?: string }; setTimeout(() => no(err), 0); return; }
    this.later(START_MS);
  }

  private later(ms: number): void { clearTimeout(this.next); this.next = setTimeout(() => this.ask(), ms); }

  /** One question; [then] hears the service's state, or null when nobody with its mark answered. */
  private send(body: Record<string, unknown>, then: (s: Told | null) => void): XMLHttpRequest | null {
    let said = false;
    const tell = (s: Told | null) => { if (!said) { said = true; then(s); } };
    try {
      const x = new XMLHttpRequest();
      const mark = this.service;
      x.open("POST", `http://127.0.0.1:${this.port}/qr`, true);
      x.timeout = ANSWER_MS;
      x.setRequestHeader("Content-Type", "text/plain"); // no question beforehand (preflight): it could not carry the mark
      x.onload = () => {
        let a = null as { v?: number; mark?: string; state?: Told } | null;
        try { a = JSON.parse(x.responseText) as typeof a; } catch { /* not the service */ }
        tell(x.status === 200 && a?.v === 1 && a.mark === mark && a.state ? a.state : null);
      };
      x.onerror = x.ontimeout = () => tell(null);
      x.send(JSON.stringify({ ...body, mark: this.app }));
      return x;
    } catch { setTimeout(() => tell(null), 0); return null; }
  }

  private ask(): void {
    const { token, pin, pinToken, pinKey } = this.params;
    let mine: XMLHttpRequest | null = null;
    mine = this.asking = this.send({ ask: "open", token, pin, pinToken, pinKey }, (s) => {
      if (!this.live || this.asking !== mine) return;
      this.asking = null;
      this.heard(s);
    });
  }

  private heard(s: Told | null): void {
    if (!s) {
      if (this.met && ++this.missed >= GONE) this.fail("gone");
      else this.later(this.met ? TICK_MS : START_MS);
      return;
    }
    this.met = true;
    this.missed = 0;
    if (s.state === "error") { this.fail(s.why ?? ""); return; }
    if (s.state === "open" && !this.open) { this.open = true; this.say({ returnValue: true, state: "open", address: s.address, port: s.port }); }
    if (this.live && s.seen && !this.seen) { this.seen = true; this.say({ state: "seen" }); }
    if (this.live && s.box) { this.say({ state: "box", ...s.box }); return; }
    if (this.live && s.state === "closed") { this.say({ state: "closed", why: s.why }); return; }
    if (this.live) this.later(this.open ? TICK_MS : START_MS);
  }
}
