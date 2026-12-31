/*
 * The journal: the last things that went wrong, kept on the TV (never sent by itself) so that a person can show them to
 * us with one press (Settings › Journal and report). What is written is cleaned first: an address is cut to its host,
 * logins, passwords, keys and long tokens are removed. Channel and playlist names are not written at all.
 */
const KEY = "skmate.journal";
const MAX_ENTRIES = 100;
const MAX_CHARS = 48_000;
const MAX_LINE = 220;

export interface Entry { at: number; area: string; text: string; n: number }

/** Addresses cut to their host, secrets and long tokens removed: safe to read out and to send. */
export function clean(text: string): string {
  return String(text)
    .replace(/\\\//g, "/") // an address escaped as JSON writes it (http:\/\/host\/path)
    .replace(/%(?:25)*(3a|2f|3f|3d|26|40|22)/gi, (_m, c: string) => String.fromCharCode(parseInt(c, 16))) // an address inside another one
    .replace(/\b([a-z][a-z0-9+.-]*):\/\/([^\s]*)/gi, (_m, scheme: string, rest: string) => {
      // Everything of an address but its host goes, also a password that holds a "/" (text up to the last "@" is the login).
      const at = rest.lastIndexOf("@");
      const host = (at >= 0 ? rest.slice(at + 1) : rest).split(/[/?#:]/, 1)[0] ?? "";
      return `${scheme}://${host}/…`;
    })
    .replace(/\/(live|movie|movies|series|timeshift|streaming|play|get)\/[^\s/]+\/[^\s/]+/gi, "/$1/…") // an Xtream path without its scheme: /live/login/password/…
    .replace(/\b(username|user|login|password|pass|pwd|token|key|secret|auth)["']?\s*[=:]\s*(?:"[^"]*"?|'[^']*'?|[^\s&,;]+)/gi, "$1=…") // also as JSON has it, which an engine quotes in its error
    .replace(/(^|\s)\/[^\s/]+\/[^\s/]+\/(\d+(?:\.\w+)?)(?=[\s?]|$)/g, "$1/…/$2") // a channel's path: /login/password/3005.ts
    .replace(/\b[0-9a-f]{2}(?::[0-9a-f]{2}){5}\b/gi, "xx:xx:xx:xx:xx:xx")
    .replace(/[A-Za-z0-9_-]{28,}/g, "…")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, MAX_LINE);
}

let entries: Entry[] | null = null;
let saveTimer: ReturnType<typeof setTimeout> | undefined;

function load(): Entry[] {
  if (entries) return entries;
  try {
    const raw = JSON.parse(localStorage.getItem(KEY) ?? "[]") as unknown;
    entries = Array.isArray(raw) ? (raw as Entry[]).filter((e) => e && typeof e.at === "number" && typeof e.text === "string") : [];
  } catch { entries = []; }
  return entries;
}

function save(): void {
  clearTimeout(saveTimer);
  // A quiet moment after the last note, so a burst of errors is one write (a TV's flash wears with writes).
  saveTimer = setTimeout(() => {
    const list = load();
    try {
      let json = JSON.stringify(list);
      while (json.length > MAX_CHARS && list.length > 10) { list.shift(); json = JSON.stringify(list); }
      localStorage.setItem(KEY, json);
    } catch { /* storage full or blocked: the journal lives in memory until the app closes */ }
  }, 2500);
}

/** Writes one line. The same line again right after only counts. */
export function note(area: string, text: string, at: number = Date.now()): void {
  const line = clean(text);
  if (line === "") return;
  const list = load();
  const last = list[list.length - 1];
  if (last && last.area === area && last.text === line) { last.n++; last.at = at; save(); return; }
  list.push({ at, area, text: line, n: 1 });
  while (list.length > MAX_ENTRIES) list.shift();
  save();
}

export const entriesNow = (): readonly Entry[] => load();

export function clearJournal(): void {
  entries = [];
  try { localStorage.removeItem(KEY); } catch { /* nothing kept */ }
}

const pad = (n: number) => (n < 10 ? "0" : "") + n;
const stamp = (at: number) => { const d = new Date(at); return `${pad(d.getDate())}.${pad(d.getMonth() + 1)} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`; };

/** One line as shown and sent: "02.12 17:40:03 guide: HTTP 404 (×3)". */
export function lineOf(e: Entry): string {
  return `${stamp(e.at)} ${e.area}: ${e.text}${e.n > 1 ? ` (×${e.n})` : ""}`;
}

/** What goes into a report besides the lines: the app and the device, nothing of the viewer. */
export interface Facts { version: string; build: number; platform: string; ua: string; screen: string; language: string; memoryGb?: number; extra?: string[] }

export function reportText(facts: Facts, list: readonly Entry[] = load()): string {
  const head = [
    `SkMate IPTV ${facts.version} (${facts.build})`,
    `platform: ${facts.platform}`,
    `screen: ${facts.screen}`,
    `language: ${facts.language}`,
    ...(facts.memoryGb ? [`memory: ${facts.memoryGb} GB`] : []),
    `ua: ${clean(facts.ua)}`,
    ...(facts.extra ?? []),
  ];
  return `${head.join("\n")}\n\njournal (${list.length}):\n${list.map(lineOf).join("\n") || "empty"}`;
}

let installed = false;

/** Errors nobody caught, and an interrupted run: written without any code having to ask. */
export function installJournal(): void {
  if (installed || typeof window === "undefined") return;
  installed = true;
  try {
    // A flag kept while the page is open: found at the next start, the last run did not close by itself (a TV switched off at the plug is also this).
    if (localStorage.getItem("skmate.journal.open") === "1") note("app", "previous run was cut off");
    localStorage.setItem("skmate.journal.open", "1");
    const closed = () => { try { localStorage.removeItem("skmate.journal.open"); } catch { /* ignore */ } };
    window.addEventListener("pagehide", closed);
  } catch { /* storage blocked */ }
  window.addEventListener("error", (e) => note("error", `${e.message} @${String(e.filename ?? "").split("/").pop()}:${e.lineno ?? 0}`));
  window.addEventListener("unhandledrejection", (e) => note("reject", String((e as PromiseRejectionEvent).reason)));
}
