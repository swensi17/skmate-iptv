import type { PlayerEngine } from "./engine";

/*
 * Which player opened a stream last time. A channel the TV's own decoder refuses waited the whole open timeout on it
 * before hls.js or mpegts.js got their turn, at every zap; remembered, that player goes first and the channel opens at
 * once (other IPTV players keep the working engine per channel too). Kept by the stream's address without its query
 * (tokens change, the stream does not), for the newest few hundred streams.
 */
const KEY = "skmate.engineFor.v1";
const MAX = 400;

interface StorageLike { getItem(k: string): string | null; setItem(k: string, v: string): void }

/** The stream's lasting part: scheme, host and path, no query or fragment. */
export function streamKey(url: string): string {
  const cut = url.search(/[?#]/);
  return (cut >= 0 ? url.slice(0, cut) : url).toLowerCase();
}

export class EngineMemory {
  constructor(private readonly storage: () => StorageLike | null) {}

  private read(): Record<string, string> {
    try { const v = JSON.parse(this.storage()?.getItem(KEY) ?? "null") as unknown; return v && typeof v === "object" ? (v as Record<string, string>) : {}; } catch { return {}; }
  }

  get(url: string): string | null { return this.read()[streamKey(url)] ?? null; }

  remember(url: string, engineId: string): void {
    const all = this.read();
    const k = streamKey(url);
    if (all[k] === engineId) return;
    delete all[k];
    all[k] = engineId; // newest last
    const keys = Object.keys(all);
    for (let i = 0; i < keys.length - MAX; i++) delete all[keys[i] as string];
    try { this.storage()?.setItem(KEY, JSON.stringify(all)); } catch { /* full: remembered for this run only */ }
  }

  /** [engines] with the one that opened [url] last time first; the others keep their order. */
  order<T extends PlayerEngine>(engines: readonly T[], url: string): T[] {
    const id = this.get(url);
    const at = id ? engines.findIndex((e) => e.id === id) : -1;
    return at <= 0 ? [...engines] : [engines[at] as T, ...engines.filter((_, i) => i !== at)];
  }
}

export const engineMemory = new EngineMemory(() => (typeof localStorage !== "undefined" ? localStorage : null));
