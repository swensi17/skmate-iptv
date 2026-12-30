/*
 * The recently watched channels as tiles on the Samsung home screen, over the app's icon (Smart Hub Preview). Only the
 * -wifi package has the service that hands them to the TV (platform/tizen/service/preview.js), and says so in its index.html.
 * A tile holds the channel's name, its logo and a short mark of it, never its address: that one may hold a login.
 */
import { useEffect, useRef } from "preact/hooks";
import type { Channel } from "@skmate/core";
import { clock } from "../time";
import { historyKey } from "./history";

export interface Tile { title: string; image_ratio: string; image_url: string; action_data: string; is_playable: boolean; position: number }
export const MAX_TILES = 10;
/**
 * Without a logo the TV can draw: the first of these that opens here (a provider may close one of them). The first goes
 * without https: a set of 2017 does not know the authority behind the certificates of today, and a picture that does not
 * open may take the whole row away.
 */
export const OWN_PICTURES = ["http://skmate.uz/icon.png", "https://raw.githubusercontent.com/swensi17/skmate-tv/gh-pages/icon.png"] as const;
/** Samsung's FAQ: a picture of a tile is at least so high. */
const LEAST_HEIGHT = 250;
/** Samsung asks for ten minutes between two rows; leaving the app does not wait. */
const EVERY_MS = 600_000;
const SETTLE_MS = 5_000;
/**
 * Beside a playing channel, once it has settled. The row used to wait for the viewer to leave, and a TV that puts the
 * page to sleep at once never got it: who goes from the channel straight to the home screen had no tiles at all.
 */
export const PLAYING_MS = 30_000;
const LOGO_MS = 6_000;
const SENT = "skmate.homeRow.v1";
const TAKEN = "skmate.homeTile";

interface AppControlData { key: string; value: string[] }
interface HomeTizen {
  systeminfo?: { getCapability(key: string): unknown };
  messageport?: { requestLocalMessagePort(name: string): { addMessagePortListener(heard: (data: { key: string; value: unknown }[]) => void): number; removeMessagePortListener(id: number): void } };
  application: {
    launchAppControl(control: unknown, id: string, done: () => void, failed: (e: unknown) => void): void;
    getCurrentApplication(): { appInfo?: { packageId?: string }; getRequestedAppControl?(): { appControl?: { data?: AppControlData[] } } | null };
  };
  ApplicationControl: new (operation: string, uri: null, mime: string | null, category: null, data: unknown[]) => unknown;
  ApplicationControlData: new (key: string, value: string[]) => unknown;
}
const tizenHere = (): HomeTizen | null => {
  const g = globalThis as unknown as { tizen?: HomeTizen; __SKMATE_HOME_ROW__?: boolean };
  return g.__SKMATE_HOME_ROW__ && typeof g.tizen?.application?.launchAppControl === "function" ? g.tizen : null;
};
export const hasHomeRow = (): boolean => tizenHere() !== null;
/** Samsung's FAQ: a service started on a set that has none spoils the picture that plays. */
function besideVideo(): boolean {
  try { return tizenHere()?.systeminfo?.getCapability("http://tizen.org/feature/web.service") !== false; } catch { return false; }
}

/** How long the row waits before it goes to the TV. [at]: the time of the last one, 0 for none. */
export function waitFor(some: boolean, busy: boolean, at: number, now: number): number {
  return some ? Math.max(busy ? PLAYING_MS : SETTLE_MS, Math.min(EVERY_MS, at + EVERY_MS - now)) : 0;
}

/** A channel's mark: two FNV-1a sums of its key, the second over a changed start. */
export function markOf(c: Channel): string {
  const key = historyKey(c);
  const sum = (start: number) => { let h = start; for (let i = 0; i < key.length; i++) h = Math.imul(h ^ key.charCodeAt(i), 16_777_619); return (h >>> 0).toString(36); };
  return `${sum(2_166_136_261)}-${sum(50_331_653)}`;
}

/** The nearest of the shapes the TV has. */
export function ratioOf(w: number, h: number): string {
  const r = w / h;
  return r > 1.54 ? "16by9" : r > 1.16 ? "4by3" : r > 0.82 ? "1by1" : "2by3";
}

/** The TV loads the picture itself: only from the web, and only PNG or JPG. */
export const drawable = (logo: string | null | undefined): logo is string => !!logo && /^https?:\/\//i.test(logo) && !/\.(svg|webp|gif|avif|ico)(\?|#|$)/i.test(logo);

export function tilesOf(list: readonly Channel[], shape: (logo: string) => string | null, own: string = OWN_PICTURES[0]): Tile[] {
  return list.slice(0, MAX_TILES).map((c, i) => {
    const ratio = drawable(c.logo) ? shape(c.logo) : null;
    return { title: c.name, image_ratio: ratio ?? "1by1", image_url: ratio ? c.logo as string : own, action_data: JSON.stringify({ channel: markOf(c) }), is_playable: true, position: i };
  });
}

/** The mark inside what a chosen tile brings, or null: the TV wraps the tile's own data as {"values": "..."} under PAYLOAD. */
export function chosen(data: readonly AppControlData[] | undefined): string | null {
  for (const d of data ?? []) {
    if (d.key !== "PAYLOAD") continue;
    try {
      let v = JSON.parse(d.value[0] ?? "") as { values?: unknown; channel?: unknown };
      if (typeof v.values === "string") v = JSON.parse(v.values) as typeof v;
      if (typeof v.channel === "string" && v.channel.length < 40) return v.channel;
    } catch { /* not ours */ }
  }
  return null;
}
function requested(): string | null {
  try { return chosen(tizenHere()?.application.getCurrentApplication().getRequestedAppControl?.()?.appControl?.data); } catch { return null; }
}

/** A reload of the page (after the TV's sleep, another profile) still hears the request of its start: taken once only. */
function firstRequest(): string | null {
  const mark = requested();
  try {
    if (mark && sessionStorage.getItem(TAKEN) === mark) return null;
    if (mark) sessionStorage.setItem(TAKEN, mark);
  } catch { /* taken again after a reload */ }
  return mark;
}

const shapes = new Map<string, string | null>();
function measure(url: string): Promise<void> {
  if (shapes.has(url)) return Promise.resolve();
  return new Promise((done) => {
    const img = new Image();
    const end = (r: string | null) => { clearTimeout(id); img.onload = img.onerror = null; shapes.set(url, r); done(); };
    const id = setTimeout(() => end(null), LOGO_MS);
    img.onload = () => end(img.naturalWidth > 0 && img.naturalHeight >= LEAST_HEIGHT ? ratioOf(img.naturalWidth, img.naturalHeight) : null);
    img.onerror = () => end(null);
    img.src = url;
  });
}

let handedAt = 0;
function hand(json: string): void {
  const t = tizenHere();
  if (!t) return;
  handedAt = Date.now();
  try {
    const own = t.application.getCurrentApplication().appInfo?.packageId || "SkMateIPTV";
    const data = new t.ApplicationControlData("skmate-row", [json]);
    t.application.launchAppControl(new t.ApplicationControl("http://tizen.org/appcontrol/operation/pick", null, "image/jpeg", null, [data]), `${own}.Preview`,
      () => { try { localStorage.setItem(SENT, JSON.stringify({ at: Date.now(), json })); } catch { /* sent again next time */ } answer = `… ${clock(handedAt)}`; setTimeout(hear, ANSWER_MS); },
      (e) => { answer = nameOf(e); });
  } catch (e) { answer = nameOf(e); /* the TV has no such row */ }
}

/** What the TV said to the last row, for the settings: the time it took it, its own error word, or … for one it has not answered. */
let answer = "";
const ANSWER_MS = 4_000;
const nameOf = (e: unknown): string => String((e as { name?: string } | null)?.name ?? "Error").slice(0, 60);
export const homeRowAnswer = (): string => answer;
export function answerOf(text: string): string {
  const [, at, said] = /^(\d+) (.+)$/.exec(text.trim()) ?? [];
  const ok = /^ok(?: (\d+))?$/.exec(said ?? "");
  // With the number of tiles: a row of none is taken too, and nothing is on the screen.
  return !at || !said ? "" : ok ? `OK ${clock(Number(at))}${ok[1] ? ` · ${ok[1]}` : ""}` : `${said} ${clock(Number(at))}`;
}
/** A row with something in it. */
export const hasTiles = (json: string): boolean => json.includes('"image_url"');
/** An answer to the row handed over last; an older one says nothing of it. */
function take(text: string): void { if (Number.parseInt(text, 10) >= handedAt) answer = answerOf(text) || answer; }
/** The service leaves it in the app's own folder. */
function hear(): void {
  try {
    const fs = (globalThis as unknown as { tizen: { filesystem: { resolve(at: string, ok: (f: { readAsText(ok: (s: string) => void, no: () => void): void }) => void, no: () => void, mode: string): void } } }).tizen.filesystem;
    fs.resolve("wgt-private/skmate-row-answer.txt", (f) => f.readAsText(take, () => undefined), () => undefined, "r");
  } catch { /* the line stays as it was */ }
}
const sent = (): { at: number; json: string } => { try { const v = JSON.parse(localStorage.getItem(SENT) ?? "") as { at: number; json: string }; return v && typeof v.json === "string" ? v : { at: 0, json: "" }; } catch { return { at: 0, json: "" }; } };

/** The service says it by a message as well: where it may write differs from one Tizen to another. */
export const PORT = "skmate-row";
function listen(): () => void {
  try {
    const port = tizenHere()?.messageport?.requestLocalMessagePort(PORT);
    const id = port?.addMessagePortListener((data) => { for (const d of data) if (d.key === "answer") take(String(d.value)); });
    return () => { try { if (id !== undefined) port?.removeMessagePortListener(id); } catch { /* gone with the page */ } };
  } catch { return () => undefined; }
}

/**
 * Keeps the row up to date. [list] is null while it is not known yet, and empty when nothing may be shown there.
 * [open] hears the mark of a chosen tile, at the start and while the app runs.
 */
export function useHomeRow(list: readonly Channel[] | null, busy: boolean, name: string, open: (mark: string) => void): void {
  const now = useRef<string | null>(null);
  const given = useRef(false); // in this run of the app
  const opens = useRef(open);
  opens.current = open;
  useEffect(() => {
    if (!hasHomeRow()) return;
    hear();
    const deaf = listen();
    const first = firstRequest();
    if (first) opens.current(first);
    const again = () => { const m = requested(); if (m) { try { sessionStorage.setItem(TAKEN, m); } catch { /* as above */ } opens.current(m); } };
    const left = () => { const was = sent().json; if (document.hidden && now.current !== null && now.current !== was && (hasTiles(now.current) || hasTiles(was))) { given.current = true; hand(now.current); } else if (!document.hidden) hear(); };
    window.addEventListener("appcontrol", again);
    window.addEventListener("pagehide", left);
    document.addEventListener("visibilitychange", left);
    return () => { deaf(); window.removeEventListener("appcontrol", again); window.removeEventListener("pagehide", left); document.removeEventListener("visibilitychange", left); };
  }, []);
  useEffect(() => {
    if (!list || !hasHomeRow()) return;
    let live = true, id: ReturnType<typeof setTimeout> | undefined;
    const some = list.slice(0, MAX_TILES);
    const row = () => JSON.stringify({ sections: some.length ? [{ title: name, position: 1, tiles: tilesOf(some, (u) => shapes.get(u) ?? null, OWN_PICTURES.find((u) => shapes.get(u)) ?? OWN_PICTURES[0]) }] : [] });
    if (!some.length) now.current = row();
    void Promise.all([...OWN_PICTURES.map(measure), ...some.map((c) => (drawable(c.logo) ? measure(c.logo) : undefined))]).then(() => {
      if (!live) return;
      now.current = row();
      if (busy && !besideVideo()) return; // then it goes out on leaving
      const last = sent();
      // The same row goes out once more in each run: the TV may have lost it, or never have taken it.
      if (last.json === now.current && given.current) return;
      // Nothing to show and nothing shown before: an empty row at the first start only shut the door on the real one, as
      // the TV drops whatever comes within ten minutes of the last.
      if (!some.length && !hasTiles(last.json)) return;
      id = setTimeout(() => { if (now.current) { given.current = true; hand(now.current); } }, waitFor(some.length > 0, busy, last.at, Date.now()));
    });
    return () => { live = false; clearTimeout(id); };
  }, [list, busy, name]);
}
