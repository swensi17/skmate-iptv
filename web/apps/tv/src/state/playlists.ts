import type { PlaylistKind } from "@skmate/core";

/** [kind]: what the viewer said is in it; absent: told by its entries. */
export interface PlaylistEntry { id: string; name: string; url: string; kind?: PlaylistKind }

import { scoped } from "./scope";

const KEY = "skmate.playlists.v1";

/** A readable name from a link: the host, or the last path segment when it says more. */
export function nameFromUrl(url: string): string {
  if (isStalker(url)) return `Stalker · ${nameFromUrl(url.slice("stalker:".length).split("#")[0] as string)}`;
  try {
    const u = new URL(url);
    const last = u.pathname.split("/").filter(Boolean).pop() ?? "";
    const base = last.replace(/\.[a-z0-9]{2,4}$/i, "");
    return base.length > 2 && !/^(playlist|get|index)$/i.test(base) ? `${u.hostname} / ${base}` : u.hostname;
  } catch {
    return url;
  }
}

/** [base], or "[base] 2", "3"… while a playlist already has that name. */
export function freeName(base: string, list: ReadonlyArray<{ name: string }>): string {
  const taken = (n: string) => list.some((p) => p.name.trim().toLowerCase() === n.toLowerCase());
  let name = base;
  for (let i = 2; taken(name); i++) name = `${base} ${i}`;
  return name;
}

/** A provider's own "portal::[key:…]http…" address: a closed format of one service, not a playlist (#5802). The viewer is told so. */
export const isVportal = (input: string): boolean => /^\s*portal::/i.test(input);

/** Accepts only http(s) links; everything else is not a playlist the TV can fetch. */
export function normalizeUrl(input: string): string | null {
  const s = input.trim();
  if (s === "") return null;
  const withScheme = /^[a-z][a-z0-9+.-]*:\/\//i.test(s) ? s : `http://${s}`;
  try {
    const u = new URL(withScheme);
    return u.protocol === "http:" || u.protocol === "https:" ? u.toString() : null;
  } catch {
    return null;
  }
}

/**
 * An Xtream Codes login as the provider's own M3U link (`get.php`, `m3u_plus` with groups, logos and guide ids,
 * HLS streams the TV plays natively). Null when the server is not an http(s) address or a field is empty.
 * The server may be given with its port and with any page of the panel: only the address and the port are kept.
 */
export function xtreamUrl(server: string, username: string, password: string): string | null {
  const base = normalizeUrl(server);
  if (!base || username.trim() === "" || password.trim() === "") return null;
  const u = new URL(base);
  const q = `username=${encodeURIComponent(username.trim())}&password=${encodeURIComponent(password.trim())}`;
  return `${u.protocol}//${u.host}/get.php?${q}&type=m3u_plus&output=m3u8`;
}

/** `AA:BB:CC:DD:EE:FF` from any spelling, as Android takes it; null unless 12 letters or digits (some panels issue "MACs" past F). */
export function canonicalMac(raw: string): string | null {
  const body = raw.trim().replace(/[:\-. ]/g, "");
  if (body.length !== 12 || !/^[0-9a-z]+$/i.test(body)) return null;
  return (body.toUpperCase().match(/../g) as string[]).join(":");
}

/**
 * A Stalker / Ministra portal and its MAC, saved as `stalker:<portal>#mac=<MAC>`. The Windows app turns it into a
 * playlist (desktop/stalker.cjs). Null when the portal is not an http(s) address; [canonicalMac] checks the MAC.
 */
export function stalkerSource(portal: string, mac: string): string | null {
  const url = normalizeUrl(portal);
  const m = canonicalMac(mac);
  return url && m ? `stalker:${url}#mac=${m}` : null;
}

export const isStalker = (url: string): boolean => url.startsWith("stalker:");

/** The guide an Xtream server serves for the same login (`xmltv.php`), or null when [url] is no Xtream link. */
export function xtreamGuide(url: string): string | null {
  try {
    const u = new URL(url);
    if (!/\/get\.php$/i.test(u.pathname)) return null;
    const user = u.searchParams.get("username");
    const pass = u.searchParams.get("password");
    if (!user || !pass) return null;
    return `${u.protocol}//${u.host}/xmltv.php?username=${encodeURIComponent(user)}&password=${encodeURIComponent(pass)}`;
  } catch {
    return null;
  }
}

/**
 * The highest id a playlist ever had here. Hidden categories, film progress and other settings are kept by the id: given
 * again after a removal, it handed them to the next playlist.
 */
const SEQ_KEY = "skmate.playlistSeq.v1";
function lastId(): number { try { return Number(localStorage.getItem(scoped(SEQ_KEY))) || 0; } catch { return 0; } }

/**
 * One file whatever mark its link was copied with: Dropbox writes a new `st` into every copied link and `dl` only says
 * how to open it, so one list was added twice and each channel stood in "All playlists" two times.
 */
export function sameLink(a: string, b: string): boolean {
  if (a === b) return true;
  const of = (url: string): string | null => {
    const m = /^https?:\/\/(?:www\.)?dropbox\.com(\/[^?#]*)(\?[^#]*)?/i.exec(url);
    return m && `${m[1]}?${(m[2] ?? "").slice(1).split("&").filter((x) => x && !/^(st|dl|raw)=/.test(x)).sort().join("&")}`;
  };
  const one = of(a);
  return one !== null && one === of(b);
}

/** Adds a playlist; the same link twice is one playlist, which takes the newer link. */
const withKind = (p: PlaylistEntry, kind: PlaylistKind): PlaylistEntry => { const { kind: _, ...rest } = p; return kind === "auto" ? rest : { ...rest, kind }; };
export function addPlaylist(list: readonly PlaylistEntry[], url: string, name?: string, kind?: PlaylistKind): PlaylistEntry[] {
  const had = list.find((p) => p.url === url) ?? list.find((p) => sameLink(p.url, url));
  if (had) return list.map((p) => (p !== had ? p : kind ? withKind({ ...p, url }, kind) : { ...p, url }));
  const id = String(Math.max(lastId(), ...list.map((p) => Number(p.id) || 0)) + 1);
  return [...list, withKind({ id, name: name?.trim() || nameFromUrl(url), url }, kind ?? "auto")];
}

/** A playlist with a new name and link; null when the link is already another playlist's. The id (and so the cache and the active mark) stays. */
export function updatePlaylist(list: readonly PlaylistEntry[], id: string, name: string, url: string, kind?: PlaylistKind): PlaylistEntry[] | null {
  if (list.some((p) => p.id !== id && p.url === url)) return null;
  return list.map((p) => (p.id === id ? withKind({ ...p, name: name.trim() || nameFromUrl(url), url }, kind ?? p.kind ?? "auto") : p));
}

export function removePlaylist(list: readonly PlaylistEntry[], id: string): PlaylistEntry[] {
  const n = Number(id) || 0;
  try { if (n > lastId()) localStorage.setItem(scoped(SEQ_KEY), String(n)); } catch { /* the ids left still count */ }
  return list.filter((p) => p.id !== id);
}

/** The id of "All playlists": every added playlist read together, offered once there are two. Not a stored entry. */
export const ALL_PLAYLISTS = "*all";

/**
 * Channels of several playlists in one list: each keeps its place, its id marked with the playlist so no two collide.
 * What an earlier playlist already has, with the same address, name and group, is not shown again; repeats inside one
 * playlist are its own business. The long keys are made only once an address is met again.
 */
export function joinPlaylists<T extends { id: string; url?: string; name?: string; group?: string }>(parts: ReadonlyArray<{ playlist: string; channels: readonly T[] }>): T[] {
  const out: T[] = [], urls = new Set<string>(), keys = new Set<string>();
  const key = (c: T) => `${c.url}\n${c.name}\n${c.group ?? ""}`;
  let keyed = 0; // how many of [out] have their key in [keys]
  parts.forEach((part, i) => {
    const before = out.length;
    for (const c of part.channels) {
      if (i > 0 && c.url && urls.has(c.url)) {
        for (; keyed < before; keyed++) keys.add(key(out[keyed] as T));
        if (keys.has(key(c))) continue;
      }
      out.push({ ...c, id: `${c.id}@${part.playlist}` });
    }
    if (i < parts.length - 1) for (let k = before; k < out.length; k++) { const u = (out[k] as T).url; if (u) urls.add(u); }
  });
  return out;
}

/** A library: a playlist the viewer said has only films and series in it. An account's own sections are not one. */
export const isLibrary = (p: PlaylistEntry): boolean => p.kind === "movies" && !isStalker(p.url) && !xtreamGuide(p.url);

/** The playlists of channels and those of films and series (state/films.ts). With no channels at all they are opened as any other. */
export function splitLists(list: readonly PlaylistEntry[]): { live: PlaylistEntry[]; films: PlaylistEntry[] } {
  const films = list.filter(isLibrary);
  return films.length === list.length ? { live: [...list], films: [] } : { live: list.filter((p) => films.indexOf(p) < 0), films };
}

/** After a removal the active playlist stays, or falls to the first one that is left; never to one of films. */
export function nextActive(list: readonly PlaylistEntry[], activeId: string | null): string | null {
  const { live } = splitLists(list);
  if (activeId === ALL_PLAYLISTS && live.length > 1) return activeId;
  return live.some((p) => p.id === activeId) ? activeId : live[0]?.id ?? null;
}

export interface PlaylistStore { list: PlaylistEntry[]; activeId: string | null }

export function loadStore(): PlaylistStore {
  try {
    const raw = JSON.parse(localStorage.getItem(scoped(KEY)) ?? "null") as Partial<PlaylistStore> | null;
    const list = Array.isArray(raw?.list) ? raw.list.filter((p) => p && typeof p.url === "string") : [];
    return { list, activeId: nextActive(list, raw?.activeId ?? null) };
  } catch {
    return { list: [], activeId: null };
  }
}

export function saveStore(s: PlaylistStore): void {
  try { localStorage.setItem(scoped(KEY), JSON.stringify(s)); } catch { /* the list just does not persist */ }
}

/** A link passed as `?playlist=…` in the address: how a launcher or a developer opens the app on a given playlist. */
export function playlistFromSearch(search: string): string | null {
  const m = /[?&]playlist=([^&]+)/.exec(search);
  if (!m) return null;
  try { return normalizeUrl(decodeURIComponent(m[1] as string)); } catch { return null; }
}
