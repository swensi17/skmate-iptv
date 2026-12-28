/*
 * The phone's playlist is sealed end to end (AES-256-GCM): the TV makes a random key for each code and puts it in the QR
 * after the "#", the part of an address that is never sent to any server; the phone seals the playlist with it and
 * sends the service only bytes; the TV opens them. The six-digit code is just the mailbox's number: guessing it gets
 * nobody a key, so nobody can read or send a playlist to this TV. The same format on the Android app (javax.crypto).
 *
 * Wire: {kind: "enc", n: base64url of the 12-byte nonce, b: base64url of the sealed JSON (the 16-byte tag at its end)}.
 * The JSON is the plain payload ({kind: "m3u" | "xtream", url / server, user, password, name}); the additional data
 * is "skmate-pair-v1:" + the code, so a box made for one code opens for no other.
 */

import { gcmOpen } from "./gcm";

const ALG = "AES-GCM";
/** ASCII alone, by hand: the 2016 Samsung has no TextEncoder. */
const aad = (code: string): Uint8Array => new Uint8Array(`skmate-pair-v1:${code}`.split("").map((c) => c.charCodeAt(0)));

export function toB64u(bytes: Uint8Array): string {
  let s = "";
  for (let i = 0; i < bytes.length; i++) s += String.fromCharCode(bytes[i] as number);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function fromB64u(s: string): Uint8Array | null {
  if (!/^[A-Za-z0-9_-]*$/.test(s)) return null;
  try {
    const bin = atob(s.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (s.length % 4)) % 4));
    const out = new Uint8Array(bin.length);
    for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
    return out;
  } catch {
    return null;
  }
}

/**
 * Whether this TV can open what a phone sealed for it: random numbers for the key are enough, gcm.ts does the rest. A TV
 * with no crypto.subtle (Tizen 2.4, a page the engine does not count as secure) used to get no key, so its code was
 * asked for over HTTPS alone, and where HTTPS hangs there was never a code at all (#5407, #5780).
 */
export const canOpen = (): boolean => typeof crypto !== "undefined" && typeof crypto.getRandomValues === "function" && typeof TextDecoder !== "undefined";

/** Whether the engine itself can seal (every TV since 2017 can; the oldest light build cannot). */
export function canSeal(): boolean {
  const c = typeof crypto !== "undefined" ? crypto : undefined;
  return !!(c && c.subtle && typeof c.subtle.importKey === "function" && typeof c.getRandomValues === "function" && typeof TextEncoder !== "undefined" && typeof TextDecoder !== "undefined");
}

/** A new key: 32 random bytes, in base64url (43 characters). */
export function newKey(): string {
  const k = new Uint8Array(32);
  crypto.getRandomValues(k);
  return toB64u(k);
}

/** Letters and digits nobody mixes up when typing them (no I, O, 0, 1). */
const TYPED = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const TYPED_ROUNDS = 200_000;

/** The key a person can type: eight signs shown under the code, for a computer, which has no camera to scan the QR. */
export function newTyped(): string {
  const r = new Uint8Array(8);
  crypto.getRandomValues(r);
  let s = "";
  for (let i = 0; i < r.length; i++) s += TYPED.charAt((r[i] as number) & 31);
  return s;
}

/** Whether the engine makes a key out of the typed one: without that (webOS 3) no short key is shown, it would open nothing. */
export async function canType(): Promise<boolean> {
  try { await crypto.subtle.importKey("raw", new Uint8Array(8), "PBKDF2", false, ["deriveBits"]); return true; } catch { return false; }
}

/** The sealing key made from the typed one: PBKDF2-SHA256, slow on purpose, so the short key is not simply tried through. */
export async function typedKey(typed: string, code: string): Promise<string | null> {
  try {
    const base = await crypto.subtle.importKey("raw", new TextEncoder().encode(typed), "PBKDF2", false, ["deriveBits"]);
    return toB64u(new Uint8Array(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: aad(code), iterations: TYPED_ROUNDS }, base, 256)));
  } catch { return null; }
}

/** What the phone does (the page has its own copy of this): the JSON of [payload] sealed for [code]. Used by the tests. */
export async function seal(keyB64: string, code: string, payload: Record<string, string>): Promise<{ n: string; b: string }> {
  const key = fromB64u(keyB64);
  if (!key || key.length !== 32) throw new Error("bad key");
  const iv = new Uint8Array(12);
  crypto.getRandomValues(iv);
  const k = await crypto.subtle.importKey("raw", key, ALG, false, ["encrypt"]);
  const box = await crypto.subtle.encrypt({ name: ALG, iv, additionalData: aad(code), tagLength: 128 }, k, new TextEncoder().encode(JSON.stringify(payload)));
  return { n: toB64u(iv), b: toB64u(new Uint8Array(box)) };
}

/** The payload inside a box, or null when it is not sealed with this key for this code (any change to it, too). */
export async function openSealed(keyB64: string, code: string, n: string, b: string): Promise<Record<string, string> | null> {
  try {
    const key = fromB64u(keyB64);
    const iv = fromB64u(n);
    const box = fromB64u(b);
    if (!key || key.length !== 32 || !iv || iv.length !== 12 || !box || box.length < 17) return null;
    let plain: Uint8Array | null;
    try {
      const k = await crypto.subtle.importKey("raw", key, ALG, false, ["decrypt"]);
      plain = new Uint8Array(await crypto.subtle.decrypt({ name: ALG, iv, additionalData: aad(code), tagLength: 128 }, k, box)); // a view: the first TextDecoder takes no bare buffer
    } catch { plain = gcmOpen(key, iv, aad(code), box); } // webOS 3 has the engine's own, and it opens nothing
    if (!plain) return null;
    const obj = JSON.parse(new TextDecoder().decode(plain)) as unknown;
    if (!obj || typeof obj !== "object") return null;
    const out: Record<string, string> = {};
    for (const [name, v] of Object.entries(obj as Record<string, unknown>)) if (typeof v === "string") out[name] = v;
    return out;
  } catch {
    return null;
  }
}
