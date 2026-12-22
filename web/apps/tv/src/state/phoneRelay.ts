import type { CompanionPayload } from "./desktop";
import { canSeal, newKey, newTyped, openSealed, typedKey } from "./pairCrypto";

/*
 * A playlist from a phone on a TV (LG, Samsung). The Windows and Android apps open a port of their own for the phone;
 * a TV's page cannot, so the playlist goes through the SkMate service: the TV takes a six-digit code and shows a QR to
 * the phone page with it, the phone sends the playlist with the code, and the TV, waiting on a held request, takes it.
 * The playlist is sealed end to end with a key that only this TV and the scanning phone know (pairCrypto.ts): the service
 * relays bytes it cannot read. A code lives ten minutes and takes one playlist; a handed-over playlist stays two minutes for the next wait (a wait whose TV had gone must not swallow it); the service keeps nothing on disk (skmate_pair.py on nutrok).
 */
const BASE = "https://nutrokstore.xyz/skmate/tv/pair";
/** The page the phone opens (web/apps/tv/public/add, served with the site). */
export const PHONE_PAGE = "https://skmate.uz/add/";

/** [key]: the code's own key for sealing the playlist end to end (pairCrypto.ts); only a TV that can seal has one. [typed]: the short one for a computer. */
export interface RelayCode { code: string; secret: string; until: number; key?: string; typed?: string }

async function post<T>(path: string, body: unknown, signal?: AbortSignal): Promise<{ status: number; json: T | null }> {
  const r = await fetch(`${BASE}/${path}`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body), signal });
  let json: T | null = null;
  try { json = (await r.json()) as T; } catch { /* not JSON */ }
  return { status: r.status, json };
}

export async function relayCode(): Promise<RelayCode> {
  const r = await post<RelayCode>("new", {});
  if (r.status !== 200 || !r.json?.code || !r.json.secret) throw new Error(`pair ${r.status}`);
  return { ...r.json, until: lifeEnd(r.json.until, Date.now() / 1000) };
}

/** A code lives ten minutes at most: on a TV whose clock is off, the end is counted by the TV's own clock from now. */
const LIFE_S = 600;
export const lifeEnd = (until: number, now: number): number => (until - now > 60 && until - now <= 2 * LIFE_S ? until : now + LIFE_S);

/*
 * The phone code is kept while it lives: the window opened again (or after the app restarts) shows the same code and
 * QR, so a phone already on the page still reaches this TV. A code with less than LIVE_MIN_S left, a used one and
 * "New code" take a fresh one.
 */
const CACHE_KEY = "skmate.pair.phone";
const LIVE_MIN_S = 45;

/** The phone code still alive enough to show, if any. */
export function cachedCode(now = Date.now()): RelayCode | null {
  try {
    const c = JSON.parse(localStorage.getItem(CACHE_KEY) ?? "null") as RelayCode | null;
    // A TV that can seal takes no kept code without a key (one from an older build): it would be sent in the clear.
    return c && /^\d{6}$/.test(c.code) && typeof c.secret === "string" && c.until - now / 1000 > LIVE_MIN_S && (!canSeal() || (typeof c.key === "string" && typeof c.typed === "string")) ? c : null;
  } catch {
    return null;
  }
}

/** The code to show: the kept one while it lives, else a new one (kept in its turn). */
export async function phoneCode(fresh = false): Promise<RelayCode> {
  const kept = fresh ? null : cachedCode();
  if (kept) return kept;
  const c = await relayCode();
  if (canSeal()) { c.key = newKey(); c.typed = newTyped(); }
  try { localStorage.setItem(CACHE_KEY, JSON.stringify(c)); } catch { /* this session only */ }
  return c;
}

/** Forgets the kept code (it was used, it ran out, or the viewer asked for a new one). */
export function dropPhoneCode(): void {
  try { localStorage.removeItem(CACHE_KEY); } catch { /* nothing kept */ }
}

/** What came to the code as the service keeps it ({kind, ...}); null when nothing came this time; "gone" when the code is over. */
export async function relayWaitRaw(c: RelayCode, signal?: AbortSignal): Promise<Record<string, string> | null | "gone"> {
  const r = await post<{ payload?: Record<string, string> | null }>("wait", { code: c.code, secret: c.secret }, signal);
  if (r.status === 403) return "gone";
  if (r.status !== 200) throw new Error(`pair ${r.status}`);
  const p = r.json?.payload;
  if (!p) return Date.now() / 1000 > c.until ? "gone" : null;
  return p;
}

const CTRL = /[\u0000-\u001f\u007f]/;
const BAD_URL = /[\u0000-\u001f\u007f\s<>"\\]/;
const MAX_URL = 2048;
const MAX_LOGIN = 128;

/** A web address a playlist can really be: http(s), a host, no spaces, control characters, brackets or quotes. Loose on purpose. */
export function saneUrl(v: unknown): boolean {
  if (typeof v !== "string" || v === "" || v.length > MAX_URL || BAD_URL.test(v) || !/^https?:\/\//i.test(v)) return false;
  try { return new URL(v).hostname !== ""; } catch { return false; }
}

/**
 * What the TV lets in even though the service has checked it too (this app is the last door): a playlist is a web address,
 * or a server with a login and a password of a sane length, and nothing else is put on the screen or in the list.
 */
export function sanePayload(p: Record<string, string>): boolean {
  if (p.kind === "m3u") return saneUrl(p.url);
  if (p.kind !== "xtream") return false;
  const user = p.user ?? "", pass = p.password ?? "";
  return saneUrl(p.server) && user !== "" && pass !== "" && user.length <= MAX_LOGIN && pass.length <= MAX_LOGIN && !CTRL.test(user) && !CTRL.test(pass);
}

/** What the phone sent, as the companion's payload (a playlist; anything else is not for this screen and waits on). */
export async function relayWait(c: RelayCode, signal?: AbortSignal): Promise<CompanionPayload | null | "gone"> {
  let p = await relayWaitRaw(c, signal);
  if (p === null || p === "gone") return p;
  if (c.key) {
    // A code with a key takes only what was sealed with it: a plain payload (from someone who guessed the number) or a
    // box that does not open is not a playlist of this TV's owner; the code is over, and a new one is made.
    if (p.kind !== "enc") return "gone";
    let opened = await openSealed(c.key, c.code, p.n ?? "", p.b ?? "");
    // Typed on a computer: sealed with the short key instead of the QR's.
    const short = !opened && c.typed ? await typedKey(c.typed, c.code) : null;
    if (short) opened = await openSealed(short, c.code, p.n ?? "", p.b ?? "");
    if (!opened || (opened.kind !== "m3u" && opened.kind !== "xtream")) return "gone";
    p = opened;
  } else if (p.kind === "enc") {
    return "gone";   // sealed, but this code has no key to open it
  }
  if (p.kind !== "m3u" && p.kind !== "xtream") return null;
  // Not a playlist after all: the code is over (the service gives a sent payload again, so waiting on would hear it again).
  return sanePayload(p) ? toPayload(p) : "gone";
}

/**
 * Sends to another device's code (the sync of two TVs): "ok", "unknown" (no such code, or it was used), "busy" (too
 * many wrong codes lately, try later) or "bad".
 */
export async function relaySend(code: string, payload: Record<string, string>): Promise<"ok" | "unknown" | "busy" | "bad"> {
  const r = await post<{ ok?: boolean; error?: string }>("send", { code, payload });
  if (r.status === 200 && r.json?.ok) return "ok";
  return r.status === 404 ? "unknown" : r.status === 429 ? "busy" : "bad";
}

/** The service's payload as the companion's (the same handler adds it). */
export function toPayload(p: Record<string, string>): CompanionPayload {
  const base: CompanionPayload = { type: "m3u", name: p.name ?? "", server: "", playlistContent: "", playlistFileName: "", user: "", pass: "", portalUrl: "", mac: "" };
  return p.kind === "xtream"
    ? { ...base, type: "xtream", server: p.server ?? "", user: p.user ?? "", pass: p.password ?? "" }
    : { ...base, type: "m3u", server: p.url ?? "" };
}
