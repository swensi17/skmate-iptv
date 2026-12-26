import { clearCaches } from "./backup";
import { bigDropAll } from "./fetchPlaylist";
import { note } from "./journal";
import { askRoom, dropGuideStore } from "./updateRoom";
import { forgetBefore, keepBuilds, OLD_LINE, openOta, otaTx, readOta } from "./otaStore";
import { shellSources, shellStateKey } from "./shellUpdates";

/*
 * The app fetches the new build itself when the package's shell could not. The shell is the one part of the app that an
 * update does not reach (a TV keeps the one it was installed with), and its older ones wait for ever, or five minutes
 * a file, on a connection that opens and then goes silent: the small update.json came, the files of a few hundred
 * kilobytes never did, and every try ended with "not installed" (webOS 26, #4636). Here a silent connection gives way
 * to the next address in seconds, a full store is cleared, and what stood in the way is said.
 *
 * The files go where the shell looks for them, under the same rules: the manifest signed by the author's key, each
 * file checked by its size and SHA-256; then the build is written down as the shell's next one to start.
 */

/** Why a build could not be installed: no answer, no room, files that came broken, or it came and did not start. */
export type InstallFault = "net" | "space" | "check" | "start" | "slow";
export class InstallError extends Error { constructor(readonly fault: InstallFault, detail: string) { super(detail); this.name = "InstallError"; } }

interface Manifest { version: string; build: number; minShell?: number; line?: string; path: string; files: Record<string, { size: number; sha256: string }> }
interface Shell { SHELL: number; opened(signed: unknown, nacl: unknown): Manifest | null; sha256(b: ArrayBuffer): string }

const shellNow = (): { shell: Shell; nacl: unknown } | null => {
  const w = window as unknown as { __skmateShell?: Partial<Shell>; nacl?: unknown };
  const s = w.__skmateShell;
  return s && s.opened && s.sha256 && w.nacl && typeof indexedDB !== "undefined" ? { shell: s as Shell, nacl: w.nacl } : null;
};
/** The shell says how to check a build (every one that takes signed updates does). */
export const canInstall = (): boolean => shellNow() !== null;

/** A connection silent for this long gives way to the next address. */
const SILENT_MS = 20_000;
/** Rounds over all the addresses for one file. */
const ROUNDS = 3;

/** [url] whole, given up after [silentMs] without a byte; [got] hears how much is in. */
export async function readBytes(url: string, got: (n: number) => void, silentMs = SILENT_MS, open: typeof fetch = fetch): Promise<ArrayBuffer> {
  const ctl = typeof AbortController === "function" ? new AbortController() : null;
  const alive = <T,>(job: Promise<T>, ms: number): Promise<T> => new Promise<T>((ok, no) => {
    const timer = setTimeout(() => { try { ctl?.abort(); } catch { /* ended */ } no(new InstallError("net", "no answer")); }, ms);
    job.then((v) => { clearTimeout(timer); ok(v); }, (e: unknown) => { clearTimeout(timer); no(e instanceof InstallError ? e : new InstallError("net", String((e as Error)?.message ?? e))); });
  });
  const res = await alive(open(url, { cache: "no-store", ...(ctl ? { signal: ctl.signal } : {}) }), silentMs);
  if (!res.ok) throw new InstallError("net", `HTTP ${res.status}`);
  // An engine that hands a file over whole says nothing on the way: longer.
  if (!res.body || typeof res.body.getReader !== "function") return alive(res.arrayBuffer(), silentMs * 6);
  const reader = res.body.getReader();
  const parts: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done, value } = await alive(reader.read(), silentMs);
    if (done) break;
    if (value) { parts.push(value); size += value.length; got(size); }
  }
  const all = new Uint8Array(size);
  let at = 0;
  for (const p of parts) { all.set(p, at); at += p.length; }
  return all.buffer as ArrayBuffer;
}

/** The addresses from [first] on, then those before it. */
export const turned = <T,>(list: readonly T[], first: number): T[] => list.slice(first).concat(list.slice(0, first));

const isFull = (e: unknown): boolean => /quota/i.test(`${(e as Error | null)?.name ?? ""} ${(e as Error | null)?.message ?? ""}`);
const faultOf = (e: unknown): InstallError => (e instanceof InstallError ? e : new InstallError(isFull(e) ? "space" : "start", `${(e as Error | null)?.name ?? ""} ${(e as Error | null)?.message ?? e}`.trim()));

/** Room for the build, a step at a time: the builds nobody runs, the guide, the kept copies of playlists; all but the first are downloaded again. */
const ROOM_STEPS = 3;
async function makeRoom(db: IDBDatabase, build: number, step: number): Promise<void> {
  if (step === 0) {
    const s = readOta(localStorage);
    await keepBuilds(db, [__APP_BUILD__, build, s.current?.build ?? 0]);
    forgetBefore();
    note("update", "no room: older builds let go");
    return;
  }
  if (step === 2) {
    note("update", "no room: kept playlists let go");
    await bigDropAll();
    return;
  }
  note("update", "no room: the kept guide let go");
  askRoom(build);
  await dropGuideStore();
}

/**
 * Fetches [build] (or a newer one the sites have), checks it and leaves it for the shell to start. Resolves to the build
 * kept; rejects with an [InstallError]. A second call while one runs gets the same. An update comes before the stored guide:
 * that one goes to memory for the room, and back to the disk once the build runs (updateRoom.ts).
 */
let running: Promise<number> | null = null;
let listener: (share: number) => void = () => undefined;

/** Fetches a past release to go back to (pastBuilds.ts), kept but not yet written down as the one to start: rollback.ts does. */
export async function installPast(version: string, bases: readonly string[], progress: (share: number) => void = () => undefined): Promise<{ build: number; version: string }> {
  if (running) await running.catch(() => undefined);
  const file = `update${OLD_LINE ? "-old" : ""}.json`;
  const job = run(0, progress, { version, sources: bases.map((b) => b + file) }).catch((e: unknown) => { throw faultOf(e); });
  const end = () => { running = null; };
  running = job; running.then(end, end);
  return { build: await job, version };
}

export function installBuild(build: number, progress: (share: number) => void = () => undefined): Promise<number> {
  listener = progress;
  if (!running) { running = run(build, (n) => listener(n)).catch((e: unknown) => { throw faultOf(e); }); const end = () => { running = null; }; running.then(end, end); }
  return running;
}

async function run(build: number, progress: (share: number) => void, past?: { version: string; sources: string[] }): Promise<number> {
  const s = shellNow();
  if (!s) throw new InstallError("start", "no shell");
  const sources = past?.sources ?? shellSources(OLD_LINE);
  let m: Manifest | null = null;
  let signed = "";
  let from = 0;
  let last: unknown = null;
  for (let i = 0; i < sources.length && !m; i++) {
    try {
      const text = new TextDecoder("utf-8").decode(new Uint8Array(await readBytes(`${sources[i]}?t=${Date.now()}`, () => undefined, 10_000)));
      const got = s.shell.opened(JSON.parse(text), s.nacl);
      if (!got) { last = new InstallError("check", "signature"); continue; }
      if (past && got.version !== past.version) { last = new InstallError("check", "another version"); continue; }
      if (got.build < build || (got.line === "old") !== OLD_LINE) continue;
      if ((got.minShell ?? 1) > s.shell.SHELL) throw new InstallError("start", "needs a newer package");
      m = got; signed = text; from = i;
    } catch (e) { last = e; }
  }
  if (!m) throw last ?? new InstallError("net", "no such release");
  const man = m;
  const bases = sources.map((u) => u.replace(/update(-old)?\.json$/, ""));
  const names = Object.keys(man.files);
  const total = names.reduce((n, f) => n + (man.files[f]?.size ?? 0), 0) || 1;
  const db = await openOta();
  let step = 0;
  const put = async (name: string, blob: Blob): Promise<void> => {
    for (;;) {
      try { await otaTx(db, "readwrite", (st) => st.put(blob, `${man.build}/${name}`)); return; } catch (e) {
        if (!isFull(e) || step >= ROOM_STEPS) throw e;
        await makeRoom(db, man.build, step++);
      }
    }
  };
  const anew = (readOta(localStorage).broken as { build?: number } | undefined)?.build === man.build;
  const has = async (name: string): Promise<boolean> => {
    const b = await otaTx<unknown>(db, "readonly", (st) => st.get(`${man.build}/${name}`)).catch(() => null);
    if (!(b instanceof Blob) || b.size !== man.files[name]?.size) return false;
    // Files the shell could not read back are looked into, not only counted.
    return !anew || new Response(b).arrayBuffer().then((buf) => s.shell.sha256(buf) === man.files[name]?.sha256, () => false);
  };
  try {
    // Twice over: the shell sweeps away what it does not know of 20 s after a start, so all is looked at once more.
    for (let look = 0; look < 2; look++) {
      let done = 0;
      for (const name of names) {
        const want = man.files[name] as { size: number; sha256: string };
        if (!(await has(name))) {
          let blob: Blob | null = null;
          for (let k = 0; k < ROUNDS * bases.length && !blob; k++) {
            const at = turned(bases, from)[0] as string;
            try {
              const buf = await readBytes(`${at}${man.path}${name}`, (n) => progress(Math.min(0.99, (done + Math.min(n, want.size)) / total)));
              if (buf.byteLength !== want.size || s.shell.sha256(buf) !== want.sha256) throw new InstallError("check", "broken file");
              blob = new Blob([buf]);
            } catch (e) {
              last = e instanceof InstallError ? new InstallError(e.fault, `${e.message}, ${name}, ${at.slice(0, 5)}`) : e;
              from = (from + 1) % bases.length; // this address stays behind for the files after it too
            }
          }
          if (!blob) throw last;
          await put(name, blob);
        }
        done += want.size;
        progress(Math.min(0.99, done / total));
      }
      await put("@manifest", new Blob([signed]));
    }
  } finally { db.close(); }
  if (past) return man.build;
  const write = () => {
    const now = readOta(localStorage);
    if ((now.candidate?.build ?? 0) >= man.build && now.tries < 2) return; // the shell got there meanwhile
    const whole = { ...now };
    if (anew) delete whole.broken;
    if (anew && now.current?.build === man.build) { localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify(whole)); return; }
    localStorage.setItem(shellStateKey(OLD_LINE), JSON.stringify({ ...whole, bad: now.bad.filter((b) => b !== man.build), candidate: { build: man.build, version: man.version }, tries: 0 }));
  };
  try { write(); } catch { clearCaches(localStorage); write(); }
  try { localStorage.removeItem("skmate.ota.error"); } catch { /* none */ }
  return man.build;
}

/** What the shell wrote down of its last failure, as one of the faults; null when it wrote nothing. */
export function shellFault(store: Pick<Storage, "getItem"> | null): { fault: InstallFault; detail: string } | null {
  let e: string | null = null;
  try { e = store?.getItem("skmate.ota.error") ?? null; } catch { /* storage off */ }
  if (!e) return null;
  return { fault: /quota/i.test(e) ? "space" : /^slow /.test(e) ? "slow" : /^start /.test(e) ? "start" : /^(Error )?check /.test(e) ? "check" : "net", detail: e };
}
