/*
 * Where a TV can take its code: several servers, not one. The first was closed whole by providers in Russia (#5426, #5435),
 * while skmate.uz opened there. The list lies on skmate.uz, the last one that came is kept on the TV and one is built in,
 * so an address changes without a release. The format is shared with the Android app and the page /add:
 * [{ "id": "1", "base": "host/path" }], no scheme; an id belongs to one server for good and goes into the QR as &s=.
 * An entry { "id": "m1", "mqtt": "host:port/path" } is a broker of ours (mqttDrop.ts); versions up to 2.9.23 pass it over.
 */
export interface Way { id: string; base: string }

export const FIRST_WAY: Way = { id: "1", base: "nutrokstore.xyz/skmate/tv/pair" };
/** Built in, for a TV that never got the list. The same as public/ways.json. */
const BUILT_IN: readonly Way[] = [FIRST_WAY];
export const WAYS_URL = "https://skmate.uz/ways.json";

const LIST_KEY = "skmate.pair.ways";
const LAST_KEY = "skmate.pair.way";
const BROKERS_KEY = "skmate.pair.brokers";
const MAX_BROKERS = 4;
const MAX_WAYS = 8;
const ID = /^[A-Za-z0-9]{1,8}$/;
const BASE = /^[a-z0-9-]+(\.[a-z0-9-]+)+(:\d{1,5})?(\/[A-Za-z0-9_~-][A-Za-z0-9._~-]*)*$/i;

/** The good entries of a list as it came, or null when there is none: a broken list never replaces the one kept. */
export function parseWays(v: unknown): Way[] | null {
  if (!Array.isArray(v)) return null;
  const out: Way[] = [];
  for (const x of v as Array<{ id?: unknown; base?: unknown } | null>) {
    if (!x || typeof x.id !== "string" || typeof x.base !== "string" || !ID.test(x.id) || x.base.length > 200 || !BASE.test(x.base)) continue;
    if (out.length < MAX_WAYS && !out.some((w) => w.id === x.id || w.base === x.base)) out.push({ id: x.id, base: x.base });
  }
  return out.length > 0 ? out : null;
}

/** The brokers in a list as it came: host:port/path, always over wss. */
export function parseBrokers(v: unknown): string[] {
  if (!Array.isArray(v)) return [];
  return (v as Array<{ mqtt?: unknown } | null>).map((x) => x?.mqtt).filter((x): x is string => typeof x === "string" && x.length <= 200 && BASE.test(x)).slice(0, MAX_BROKERS);
}
/** Those of the last list that came over HTTPS; none is built in. */
export function brokersNow(): string[] {
  try { return parseBrokers((JSON.parse(localStorage.getItem(BROKERS_KEY) ?? "[]") as unknown[]).map((mqtt) => ({ mqtt }))); } catch { return []; }
}

/** A list that came over plain HTTP: anyone on the line could have written it, so it is not kept and only for what is sealed. */
let loose: Way[] | null = null;

function stored(): Way[] | null {
  try { return parseWays(JSON.parse(localStorage.getItem(LIST_KEY) ?? "null")); } catch { return null; }
}

/** The servers to ask, the one that answered last time first. [sealed]: what goes there cannot be read on the way. */
export function waysNow(sealed: boolean): Way[] {
  const list = ((sealed ? loose : null) ?? stored() ?? []).slice();
  for (const w of BUILT_IN) if (!list.some((x) => x.id === w.id || x.base === w.base)) list.push(w);
  let last: string | null = null;
  try { last = localStorage.getItem(LAST_KEY); } catch { /* none */ }
  return list.filter((w) => w.id === last).concat(list.filter((w) => w.id !== last));
}

/** [way] answered: it goes first from now on. */
export function rememberWay(way: Way): void {
  try { localStorage.setItem(LAST_KEY, way.id); } catch { /* this session only */ }
}

/** The server [id] gave a code and then fell silent: another goes first now. False when there is no other. */
export function leaveWay(id: string | undefined, sealed: boolean): boolean {
  const other = waysNow(sealed).filter((w) => w.id !== (id ?? FIRST_WAY.id))[0];
  if (other) rememberWay(other);
  return !!other;
}

const LIST_MS = 7_000;
const FRESH_MS = 60_000;
let cameAt = -Infinity;
let coming: Promise<boolean> | null = null;

/** Reads the list from skmate.uz, once a minute at most. True when skmate.uz answered: the TV's internet is there. */
export function refreshWays(): Promise<boolean> {
  const since = Date.now() - cameAt;
  if (since >= 0 && since < FRESH_MS) return Promise.resolve(true);
  if (coming) return coming;
  const ask = async (): Promise<boolean> => {
    const r = await fetch(WAYS_URL, { cache: "no-store" });
    const safe = /^https:\/\/skmate\.uz\//i.test(r.url);
    const all: unknown = r.ok ? await r.json().catch(() => null) : null;
    const list = parseWays(all);
    if (!list) return safe; // skmate.uz without the file, or a provider's page in its place
    if (safe) { try { localStorage.setItem(BROKERS_KEY, JSON.stringify(parseBrokers(all))); } catch { /* asked again next time */ } loose = null; try { localStorage.setItem(LIST_KEY, JSON.stringify(list)); } catch { loose = list; } } else loose = list;
    cameAt = Date.now();
    return true;
  };
  const run = new Promise<boolean>((done) => {
    const late = setTimeout(() => done(false), LIST_MS);
    const end = (ok: boolean) => { clearTimeout(late); done(ok); };
    ask().then(end, () => end(false));
  });
  coming = run;
  void run.then(() => { coming = null; });
  return run;
}

/** For tests: as after a start. */
export function forgetWays(): void { loose = null; cameAt = -Infinity; coming = null; }
