import type { Channel } from "@skmate/core";
import { GuideData } from "./store";
import { syncGuides, type EpgSource, type SourceOutcome, type Stage, type SyncOptions } from "./sync";
import { briefText } from "./briefs";
import type { Programme } from "./xmltv";

/*
 * The guide read on a thread of its own. Unpacking, reading and matching tens of megabytes used to share the TV's one
 * thread with the remote, the list and hls.js: cut in slices, but minutes of work on a weak set. Here a worker runs the
 * very same syncGuides; the page only passes the download's pieces to it and writes the rows it sends back.
 *
 * The network and the store stay with the page: a worker made from a blob has no address of its own, and a TV may
 * refuse it the requests and the database it allows the app. Everything is asked for in turn (the worker waits for each
 * answer), so a slow store holds the download back instead of rows piling up in memory.
 */

/** One end of a worker, or a stand-in for one in the tests. */
export interface Port {
  postMessage(message: unknown, transfer?: Transferable[]): void;
  onmessage: ((e: { data: unknown }) => void) | null;
}
export interface WorkerLike extends Port { onerror: ((e: unknown) => void) | null; terminate(): void }

/** The worker could not be started, or died on the way: the guide can still be read on the page's own thread. */
export class WorkerLost extends Error { constructor(why: string) { super(`guide worker: ${why}`); this.name = "WorkerLost"; } }

interface Start {
  t: "start"; sources: EpgSource[]; channels: Channel[]; past: number[] | null; now: number;
  aheadMs?: number | undefined; pastMs?: number | undefined; shortPastMs?: number | undefined; descFrom: number; descUntil: number;
  /** Only short descriptions are kept: cut before they are sent. */
  brief: boolean;
}
type Links = [Array<[string, string]>, Array<[string, string]>];
interface Calls {
  open(url: string): { id: number; ok: boolean; status: number };
  pull(id: number): Uint8Array | null;
  close(id: number): void;
  rows(flat: Array<string | number | undefined>): void;
  linked(l: Links): void;
  source(l: Links): void;
}
type Answer = { t: "answer"; n: number; v?: unknown; error?: string; cancelled: boolean };
type Up = { t: "ready" } | { t: "call"; n: number; fn: keyof Calls; arg: unknown } | { t: "progress"; source: number; stage: Stage }
  | { t: "done"; links: Links; outcomes: SourceOutcome[] } | { t: "fail"; error: string };

/** Programmes sent to the page at once. */
const BATCH = 400;
const FIELDS = 5;
const READY_MS = 6000;

/** The worker's side: waits for the page's order and runs [syncGuides] with everything outside asked of the page. */
export function serveGuideWorker(port: Port): void {
  let count = 0;
  let cancelled = false;
  const waiting = new Map<number, (a: Answer) => void>();
  const call = <K extends keyof Calls>(fn: K, arg: Parameters<Calls[K]>[0]): Promise<ReturnType<Calls[K]>> => new Promise((ok, no) => {
    const n = ++count;
    waiting.set(n, (a) => { cancelled = a.cancelled; if (a.error !== undefined) no(new Error(a.error)); else ok(a.v as ReturnType<Calls[K]>); });
    port.postMessage({ t: "call", n, fn, arg } satisfies Up);
  });
  const run = async (o: Start) => {
    let batch: Array<string | number | undefined> = [];
    const flush = async () => { if (batch.length === 0) return; const b = batch; batch = []; await call("rows", b); };
    const links = (d: GuideData): Links => [Array.from(d.links), Array.from(d.logos)];
    const past = o.past ? new Map(o.channels.map((c, i) => [c.id, (o.past as number[])[i] as number])) : null;
    const { data, outcomes } = await syncGuides({
      sources: o.sources, channels: o.channels, now: o.now, isCancelled: () => cancelled,
      ...(o.aheadMs !== undefined ? { aheadMs: o.aheadMs } : {}), ...(o.pastMs !== undefined ? { pastMs: o.pastMs } : {}),
      ...(o.shortPastMs !== undefined ? { shortPastMs: o.shortPastMs } : {}), ...(past ? { pastFor: (c: Channel) => past.get(c.id) ?? 0 } : {}),
      open: async (url) => {
        const r = await call("open", url);
        const reader = {
          read: async () => { const value = await call("pull", r.id); return value ? { done: false, value } : { done: true, value: undefined }; },
          cancel: () => call("close", r.id),
        };
        return { ok: r.ok, status: r.status, body: { getReader: () => reader } } as unknown as Response;
      },
      sink: {
        add: (id, p) => { batch.push(id, p.start, p.stop, p.title, p.desc && p.stop > o.descFrom && p.start < o.descUntil ? (o.brief ? briefText(p.desc, p.start, o.now) : p.desc) : undefined); },
        get full() { return batch.length >= BATCH * FIELDS; },
        flush,
      },
      onProgress: (source, stage) => port.postMessage({ t: "progress", source: o.sources.indexOf(source), stage } satisfies Up),
      onLinked: async (d) => { await flush(); await call("linked", links(d)); },
      onSource: async (d) => { await flush(); await call("source", links(d)); },
    });
    await flush();
    port.postMessage({ t: "done", links: links(data), outcomes } satisfies Up);
  };
  port.onmessage = (e) => {
    const m = e.data as Start | Answer;
    if (m.t === "answer") { const f = waiting.get(m.n); waiting.delete(m.n); f?.(m); return; }
    run(m).catch((err: unknown) => port.postMessage({ t: "fail", error: String((err as Error)?.message ?? err) } satisfies Up));
  };
  port.postMessage({ t: "ready" } satisfies Up);
}

type Reader = { next(): Promise<Uint8Array | null>; close(): void };

/** The response's pieces in turn, the next one already being read while the worker is busy with this one. */
function readerOf(res: Response): Reader {
  const body = res.body;
  if (!body) {
    let whole: Promise<Uint8Array | null> | null = res.arrayBuffer().then((b) => new Uint8Array(b));
    whole.catch(() => undefined);
    return { next: () => { const w = whole ?? Promise.resolve(null); whole = null; return w; }, close: () => undefined };
  }
  const reader = body.getReader();
  const read = () => { const p = reader.read().then((r) => (r.done ? null : r.value ?? new Uint8Array(0))); p.catch(() => undefined); return p; };
  let ahead: Promise<Uint8Array | null> | null = read();
  return {
    next: async () => { const v = await (ahead ?? Promise.resolve(null)); ahead = v ? read() : null; return v; },
    close: () => { reader.cancel().catch(() => undefined); },
  };
}

/**
 * [syncGuides] on [worker], which is ended when it is through. Needs a sink (the rows go straight to the store). Rejects
 * with [WorkerLost] when the worker does not start or dies; any other rejection is one the plain call would give too.
 */
export function syncGuidesOn(worker: WorkerLike, o: SyncOptions & { sink: NonNullable<SyncOptions["sink"]> }, desc: { from: number; until: number; brief?: boolean } = { from: -Infinity, until: Infinity }): Promise<{ data: GuideData; outcomes: SourceOutcome[] }> {
  const data = new GuideData(new Map(), new Map(), o.now);
  const readers = new Map<number, Reader>();
  let ids = 0;
  /** The same maps throughout, as the plain call has them: a first guide shown meanwhile reads the newest links. */
  const take = (l: Links) => {
    data.links.clear();
    for (const [k, v] of l[0]) data.links.set(k, v);
    for (const [k, v] of l[1]) data.logos.set(k, v);
  };
  const calls: { [K in keyof Calls]: (arg: Parameters<Calls[K]>[0]) => Promise<ReturnType<Calls[K]>> } = {
    open: async (url) => { const res = await o.open(url); const id = ++ids; if (res.ok) readers.set(id, readerOf(res)); return { id, ok: res.ok, status: res.status }; },
    pull: async (id) => (await readers.get(id)?.next()) ?? null,
    close: async (id) => { readers.get(id)?.close(); readers.delete(id); },
    rows: async (flat) => {
      for (let i = 0; i < flat.length; i += FIELDS) {
        const p: Programme = { start: flat[i + 1] as number, stop: flat[i + 2] as number, title: flat[i + 3] as string, desc: flat[i + 4] as string | undefined };
        o.sink.add(flat[i] as string, p);
      }
      if (o.sink.full) await o.sink.flush();
    },
    linked: async (l) => { take(l); await o.onLinked?.(data); },
    source: async (l) => { take(l); await o.onSource?.(data); },
  };
  return new Promise<{ data: GuideData; outcomes: SourceOutcome[] }>((resolve, reject) => {
    let over = false;
    const end = (f: () => void) => {
      if (over) return;
      over = true;
      clearTimeout(late);
      readers.forEach((r) => r.close());
      worker.onmessage = null;
      try { worker.terminate(); } catch { /* gone already */ }
      f();
    };
    const late = setTimeout(() => end(() => reject(new WorkerLost("did not start"))), READY_MS);
    worker.onerror = (e) => end(() => reject(new WorkerLost(String((e as { message?: string } | null)?.message || "error"))));
    const answer = async (n: number, fn: keyof Calls, arg: unknown) => {
      const a: Answer = { t: "answer", n, cancelled: false };
      try { a.v = await (calls[fn] as (x: unknown) => Promise<unknown>)(arg); } catch (e) {
        // A store that refuses ends the whole reading, with its own error (its name says what it was); a download only its source.
        if (fn === "rows" || fn === "linked" || fn === "source") { end(() => reject(e)); return; }
        a.error = e instanceof Error ? e.message : String(e);
      }
      if (over) return;
      a.cancelled = o.isCancelled?.() ?? false;
      const v = a.v;
      if (v instanceof Uint8Array) {
        // Handed over, not copied; a piece that is a part of a larger buffer is cut out first.
        const piece = v.byteLength === v.buffer.byteLength ? v : v.slice();
        worker.postMessage({ ...a, v: piece }, [piece.buffer as ArrayBuffer]);
      } else worker.postMessage(a);
    };
    worker.onmessage = (e) => {
      const m = e.data as Up;
      switch (m.t) {
        case "ready": {
          clearTimeout(late);
          // Only what matching looks at: the rest of a channel (its address, a login in it) stays with the page.
          const slim = o.channels.map((c) => ({ id: c.id, name: c.name, tvgId: c.tvgId, tvgName: c.tvgName }) as Channel);
          worker.postMessage({
            t: "start", sources: o.sources.map((s) => ({ id: s.id, name: s.name, url: s.url })), channels: slim, past: o.pastFor ? o.channels.map(o.pastFor) : null,
            now: o.now, aheadMs: o.aheadMs, pastMs: o.pastMs, shortPastMs: o.shortPastMs, descFrom: desc.from, descUntil: desc.until, brief: desc.brief === true,
          } satisfies Start);
          break;
        }
        case "call": void answer(m.n, m.fn, m.arg); break;
        case "progress": { const s = o.sources[m.source]; if (s) o.onProgress?.(s, m.stage); break; }
        case "done": take(m.links); end(() => resolve({ data, outcomes: m.outcomes })); break;
        case "fail": end(() => reject(new WorkerLost(m.error))); break;
      }
    };
  });
}
