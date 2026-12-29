import { unpackText } from "@skmate/epg";
import type { CompanionPayload } from "./desktop";
import { canOpen, canType, fromB64u, newKey, newTyped, openSealed, typedKey } from "./pairCrypto";
import { FIRST_WAY, refreshWays, rememberWay, type Way, waysNow } from "./ways";

/*
 * A playlist from a phone on a TV (LG, Samsung). The Windows and Android apps open a port of their own for the phone;
 * a TV's page cannot, so the playlist goes through the SkMate service: the TV takes a six-digit code and shows a QR to
 * the phone page with it, the phone sends the playlist with the code, and the TV, waiting on a held request, takes it.
 * The playlist is sealed end to end with a key that only this TV and the scanning phone know (pairCrypto.ts): the service
 * relays bytes it cannot read. A code lives ten minutes and takes one playlist; a handed-over playlist stays two minutes for the next wait (a wait whose TV had gone must not swallow it); the service keeps nothing on disk (skmate_pair.py on nutrok).
 */
/** The page the phone opens (web/apps/tv/public/add, served with the site). */
export const PHONE_PAGE = "https://skmate.uz/add/";

/** [key]: the code's own key for sealing the playlist end to end (pairCrypto.ts); only a TV that can seal has one. [typed]: the short one for a computer. */
export interface RelayCode {
  code: string; secret: string; until: number; key?: string; typed?: string;
  /** Taken over plain HTTP, since HTTPS gave no answer here: only for what is sealed with [key], and never with the short key. */
  plain?: boolean;
  /** The server that gave it (ways.ts): the wait goes there, and the phone learns its number from the QR. None in a code kept by an older build: the first. */
  way?: string; base?: string;
}

/** The link in the QR; "f=1": this app takes a playlist's file too. The key goes after the "#": a browser never sends that part to a server, so only the phone that scans this gets it. */
export const phoneLink = (c: RelayCode): string => `${PHONE_PAGE}?${c.code ? `c=${c.code}&` : ""}s=${c.way ?? FIRST_WAY.id}${c.key ? `${c.code ? "&f=1" : ""}#k=${c.key}` : ""}`;

/** A QR with no code of any server, for a broker alone (mqttDrop.ts): server 0 is none of ways.json's. */
export const spareCode = (): RelayCode => ({ code: "", secret: "", until: Date.now() / 1000 + LIFE_S, key: newKey(), way: "0" });

/** The service answers a new code at once and holds a wait for 25 s: a network that drops the request says nothing at all (#4419). */
const ANSWER_MS = 7_000;
const HOLD_MS = 45_000;

/** One request; no whole answer within [ms] is a failure, also where the engine has no AbortController (webOS 3-5). */
function post<T>(base: string, path: string, body: unknown, ms: number, signal?: AbortSignal, plain = false): Promise<{ status: number; json: T | null }> {
  const ctl = typeof AbortController === "function" ? new AbortController() : null;
  return new Promise((ok, no) => {
    const end = () => { clearTimeout(timer); signal?.removeEventListener("abort", stop); };
    const stop = () => { end(); ctl?.abort(); no(new Error("no answer")); };
    const timer = setTimeout(stop, ms);
    if (signal?.aborted) { stop(); return; }
    signal?.addEventListener("abort", stop);
    void (async () => {
      const r = await fetch(`${plain ? "http" : "https"}://${base}/${path}`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body), signal: ctl?.signal });
      let json: T | null = null;
      try { json = (await r.json()) as T; } catch { /* not JSON */ }
      return { status: r.status, json };
    })().then((r) => { end(); ok(r); }, (e) => { end(); no(e); });
  });
}

const pause = (ms: number) => new Promise<void>((done) => { setTimeout(done, ms); });

/** HTTPS silent for this long: plain HTTP is asked beside it, and the first answer counts. */
const HEAD_START_MS = 2_500;
/** A server silent for this long: the next one is asked beside it. One that refuses gives way at once. */
const NEXT_WAY_MS = 1_500;

/** A new code from [way], over plain HTTP too when [both] and HTTPS leaves it without an answer (see [RelayCode.plain]). */
function askWay(way: Way, both: boolean, signal?: AbortSignal): Promise<RelayCode> {
  const ask = async (plain: boolean): Promise<RelayCode> => {
    const r = await post<RelayCode>(way.base, "new", {}, ANSWER_MS, signal, plain);
    if (r.status !== 200 || !r.json?.code || !r.json.secret) throw new Error(`pair ${r.status}`);
    return { code: r.json.code, secret: r.json.secret, until: lifeEnd(r.json.until, Date.now() / 1000), way: way.id, base: way.base, ...(plain ? { plain } : {}) };
  };
  return new Promise<RelayCode>((ok, no) => {
    let left = both ? 2 : 1, plainAsked = !both;
    const lost = (e: unknown) => { if (--left === 0) no(e); };
    const askPlain = () => { if (plainAsked) return; plainAsked = true; clearTimeout(late); ask(true).then(ok, lost); };
    const late = both ? setTimeout(askPlain, HEAD_START_MS) : undefined;
    ask(false).then((c) => { plainAsked = true; clearTimeout(late); ok(c); }, (e) => { askPlain(); lost(e); });
  });
}

/**
 * A new code from the first server that gives one (ways.ts): each is asked a moment after the one before it, and those the
 * list from skmate.uz adds meanwhile join in. [mayPlain]: what comes to the code is sealed, so plain HTTP will do too.
 */
export async function relayCode(mayPlain = false, signal?: AbortSignal): Promise<RelayCode> {
  const both = mayPlain && !(typeof location !== "undefined" && location.protocol === "https:");
  const round = () => new Promise<RelayCode>((ok, no) => {
    const cut = typeof AbortController === "function" ? new AbortController() : null;
    const seen = new Set<string>();
    const queue: Way[] = [];
    let running = 0, due = false, listed = false, over = false, last: unknown = new Error("no answer");
    let timer: ReturnType<typeof setTimeout> | undefined;
    const end = (f: () => void) => { if (over) return; over = true; clearTimeout(timer); signal?.removeEventListener("abort", stop); f(); cut?.abort(); };
    const stop = () => end(() => no(new Error("closed")));
    const add = () => { for (const w of waysNow(mayPlain)) if (!seen.has(w.base)) { seen.add(w.base); queue.push(w); } };
    const next = () => {
      clearTimeout(timer);
      if (over) return;
      const way = queue.shift();
      due = !way; // the next one's turn has come, and there is none yet
      if (!way) { if (running === 0 && listed) end(() => no(last)); return; }
      running++;
      askWay(way, both, cut?.signal).then((c) => end(() => { rememberWay(way); ok(c); }), (e) => { running--; last = e; next(); });
      timer = setTimeout(next, NEXT_WAY_MS);
    };
    signal?.addEventListener("abort", stop);
    add();
    next();
    void refreshWays().then(() => { listed = true; add(); if (due) next(); });
  });
  if (signal?.aborted) throw new Error("closed");
  try { return await round(); } catch { await pause(1500); }
  if (signal?.aborted) throw new Error("closed");
  return round();
}

/** [ask] until it answers: a network that came and went does not take the code off the screen, only [tries] misses in a row do. */
export async function patiently<T>(ask: () => Promise<T>, live: () => boolean, tries = 4): Promise<T> {
  for (let n = 1; ; n++) {
    try { return await ask(); } catch (e) {
      if (!live() || n >= tries) throw e;
      await pause(n * 2000);
      if (!live()) throw e;
    }
  }
}

/** [ask] until a code comes: again 2, 4 and then every 8 s after a miss, which [missed] tells the screen. Null once the window is closed. */
export async function untilCode<T>(ask: () => Promise<T>, live: () => boolean, missed: () => void): Promise<T | null> {
  for (let wait = 2_000; ; wait = Math.min(wait * 2, 8_000)) {
    try { return await ask(); } catch { if (!live()) return null; missed(); }
    await pause(wait);
    if (!live()) return null;
  }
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
    // A TV that can open a box takes no kept code without a key (one from an older build): it would be sent in the clear.
    return c && /^\d{6}$/.test(c.code) && typeof c.secret === "string" && c.until - now / 1000 > LIVE_MIN_S && (!canOpen() || (typeof c.key === "string" && (typeof c.typed === "string" || c.plain === true))) ? c : null;
  } catch {
    return null;
  }
}

/** The code to show: the kept one while it lives, else a new one (kept in its turn). */
export async function phoneCode(fresh = false, signal?: AbortSignal): Promise<RelayCode> {
  const kept = fresh ? null : cachedCode();
  if (kept) return kept;
  // Plain HTTP only for a sealed playlist, and without the short key: that one is not for a line others can listen to.
  const c = await relayCode(canOpen(), signal);
  if (canOpen()) { c.key = newKey(); if (!c.plain) c.typed = (await canType()) ? newTyped() : ""; }
  try { localStorage.setItem(CACHE_KEY, JSON.stringify(c)); } catch { /* this session only */ }
  return c;
}

/** Forgets the kept code (it was used, it ran out, or the viewer asked for a new one). */
export function dropPhoneCode(): void {
  try { localStorage.removeItem(CACHE_KEY); } catch { /* nothing kept */ }
}

/** What came to the code as the service keeps it ({kind, ...}); null when nothing came this time; "gone" when the code is over. */
export async function relayWaitRaw(c: RelayCode, signal?: AbortSignal): Promise<Record<string, string> | null | "gone"> {
  const r = await post<{ payload?: Record<string, string> | null }>(c.base ?? FIRST_WAY.base, "wait", { code: c.code, secret: c.secret }, HOLD_MS, signal, c.plain === true && !!c.key);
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

/** A playlist's file is not larger than this, unpacked (the page has the same limit). */
const MAX_FILE = 20 * 1024 * 1024;

/** The playlist inside a file's box (public/add): {kind: "file", file, name, text} or gz, its raw deflate; null for anything else. */
export async function filePayload(p: Record<string, string>): Promise<CompanionPayload | null> {
  if (p.kind !== "file") return null;
  let text = p.text ?? "";
  if (p.gz) {
    const packed = fromB64u(p.gz);
    try { text = packed && packed.length > 0 ? await unpackText(packed) : ""; } catch { return null; }
  }
  if (text.length > MAX_FILE || !(/^\s*#EXTM3U/i.test(text.slice(0, 1000)) || text.indexOf("#EXTINF") >= 0)) return null;
  const clean = (s: string | undefined, most: number) => (s ?? "").replace(/[\u0000-\u001f\u007f]/g, "").trim().slice(0, most);
  return { ...toPayload({ kind: "m3u", name: clean(p.name, 60) }), playlistContent: text, playlistFileName: clean(p.file, 120) || "playlist.m3u" };
}

/** What the phone sent, as the companion's payload (a playlist; anything else is not for this screen and waits on). */
export async function relayWait(c: RelayCode, signal?: AbortSignal): Promise<CompanionPayload | null | "gone"> {
  let p = await relayWaitRaw(c, signal);
  if (p === null || p === "gone") return p;
  if (c.key) {
    // A file comes in the box of a backup, the one the service lets be large.
    let n = p.n ?? "", b = p.b ?? "", file = false;
    if (p.kind === "backup") {
      try {
        const box = JSON.parse(p.text ?? "") as { sealed?: unknown; n?: unknown; b?: unknown };
        if (box.sealed === 1 && typeof box.n === "string" && typeof box.b === "string") { n = box.n; b = box.b; file = true; }
      } catch { /* a backup of another TV */ }
    }
    // A code with a key takes only what was sealed with it: a plain payload (from someone who guessed the number) or a
    // box that does not open is not a playlist of this TV's owner; the code is over, and a new one is made.
    if (p.kind !== "enc" && !file) return "gone";
    let opened = await openSealed(c.key, c.code, n, b);
    // Typed on a computer: sealed with the short key instead of the QR's.
    const short = !opened && c.typed ? await typedKey(c.typed, c.code) : null;
    if (short) opened = await openSealed(short, c.code, n, b);
    if (file) return (opened && await filePayload(opened)) ?? "gone";
    if (!opened || (opened.kind !== "m3u" && opened.kind !== "xtream")) return "gone";
    p = opened;
  } else if (p.kind === "enc") {
    return "gone";   // sealed, but this code has no key to open it
  }
  if (p.kind !== "m3u" && p.kind !== "xtream") return null;
  // Not a playlist after all: the code is over (the service gives a sent payload again, so waiting on would hear it again).
  return sanePayload(p) ? toPayload(p) : "gone";
}

type Sent = "ok" | "unknown" | "busy" | "bad";
const SEND_MS = 30_000;
/** A send is larger than a question: the next server is tried beside a silent one a little later. */
const NEXT_SEND_MS = 4_000;

/**
 * Sends to another device's code (the sync of two TVs): "ok", "unknown" (no such code, or it was used), "busy" (too
 * many wrong codes lately, try later) or "bad". Six typed digits do not say which server gave them, so each is asked:
 * "unknown" only when every one of them says so.
 */
export async function relaySend(code: string, payload: Record<string, string>): Promise<Sent> {
  await Promise.race([refreshWays(), pause(NEXT_WAY_MS)]);
  const one = async (way: Way): Promise<Sent> => {
    const r = await post<{ ok?: boolean; error?: string }>(way.base, "send", { code, payload }, SEND_MS);
    if (r.status === 200 && r.json?.ok) return "ok";
    return r.status === 404 ? "unknown" : r.status === 429 ? "busy" : "bad";
  };
  return new Promise((done) => {
    const queue = waysNow(false), said: Sent[] = [];
    const count = queue.length;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const heard = (r: Sent) => {
      said.push(r);
      if (r === "ok" || said.length === count) { clearTimeout(timer); done((["ok", "busy", "bad"] as const).filter((x) => said.indexOf(x) >= 0)[0] ?? "unknown"); return; }
      next();
    };
    const next = () => {
      clearTimeout(timer);
      if (said.indexOf("ok") >= 0) return;
      const way = queue.shift();
      if (!way) return;
      one(way).then(heard, () => heard("bad"));
      timer = setTimeout(next, NEXT_SEND_MS);
    };
    next();
  });
}

/** The service's payload as the companion's (the same handler adds it). */
export function toPayload(p: Record<string, string>): CompanionPayload {
  const base: CompanionPayload = { type: "m3u", name: p.name ?? "", server: "", playlistContent: "", playlistFileName: "", user: "", pass: "", portalUrl: "", mac: "" };
  return p.kind === "xtream"
    ? { ...base, type: "xtream", server: p.server ?? "", user: p.user ?? "", pass: p.password ?? "" }
    : { ...base, type: "m3u", server: p.url ?? "" };
}
