import { shellOutdated } from "./shellUpdates";
import { detectPlatform } from "../platform";
import { localBytes } from "./memory";
import { reportText, type Facts } from "./journal";
import { posterLine } from "./tmdb";

/** The report service next to the pairing one (nutrok, skmate_report.py): one POST, a six-letter code back. */
const URL = "https://nutrokstore.xyz/skmate/tv/report/new";

/** What the engine says of its storage (asked once, when the page loads): a TV whose flash is full cannot keep a new build. */
let quota = "";
try {
  const st = (navigator as unknown as { storage?: { estimate?: () => Promise<{ usage?: number; quota?: number }> } }).storage;
  void st?.estimate?.().then((e) => { quota = `storage quota: used ${Math.round((e.usage ?? 0) / 1024)} KB of ${Math.round((e.quota ?? 0) / 1024)} KB`; }, () => undefined);
} catch { /* no estimate */ }

/** Why the shell could not keep the last build it fetched, if it could not. */
function otaError(): string {
  const e = localStorage.getItem("skmate.ota.error");
  return e ? `, failed: ${e}` : "";
}

/** The version installed as a package, and whether its shell is one of those that lose builds. */
function packaged(): string {
  const w = window as unknown as { __SKMATE_EMBEDDED__?: { version?: string } };
  return `${w.__SKMATE_EMBEDDED__?.version ?? "-"}${shellOutdated() ? ", old shell" : ""}, marks lifted ${localStorage.getItem("skmate.ota.heals") ?? "-"}`;
}

/** The package shell's record of the builds it keeps: what runs, what is waiting, what was dropped. */
function otaLine(): string | null {
  try {
    for (const k of ["skmate.ota.v1", "skmate.ota.old.v1"]) {
      const raw = localStorage.getItem(k);
      if (!raw) continue;
      const s = JSON.parse(raw) as { current?: { build?: number; version?: string } | null; candidate?: { build?: number; version?: string } | null; tries?: number; bad?: unknown[]; failed?: { n?: number }; missed?: { n?: number }; broken?: unknown };
      return `update: ${k.includes("old") ? "old " : ""}current ${s.current?.version ?? "-"}, kept ${s.candidate?.version ?? "-"}, tries ${s.tries ?? 0}, dropped ${Array.isArray(s.bad) ? s.bad.length : 0}${s.failed?.n ? `, failed starts ${s.failed.n}` : ""}${s.missed?.n ? `, unread ${s.missed.n}` : ""}${s.broken ? ", broken files" : ""}, package ${packaged()}${otaError()}`;
    }
  } catch { /* unreadable */ }
  return null;
}

/** The window, the screen the engine reports and what webOS says of the set: an old LG may draw 1280×720 or
 * 1920×1080 while saying the same window (#3727, #3589), and these figures are what tells them apart. */
function screenLine(): string {
  let tv = "";
  try {
    const d = JSON.parse((window as unknown as { PalmSystem?: { deviceInfo?: string } }).PalmSystem?.deviceInfo ?? "null") as { modelName?: string; screenWidth?: number; screenHeight?: number; platformVersion?: string } | null;
    if (d) tv = `, tv ${d.modelName ?? "-"} ${d.screenWidth ?? "-"}x${d.screenHeight ?? "-"} webos ${d.platformVersion ?? "-"}`;
  } catch { /* not a webOS set */ }
  return `${window.innerWidth}x${window.innerHeight}, screen ${window.screen?.width ?? "-"}x${window.screen?.height ?? "-"}, ratio ${window.devicePixelRatio ?? "-"}${tv}`;
}

export function currentFacts(language: string): Facts {
  const mem = (navigator as unknown as { deviceMemory?: number }).deviceMemory;
  const b = localBytes();
  return {
    version: __APP_VERSION__, build: __APP_BUILD__, platform: detectPlatform(), ua: navigator.userAgent,
    screen: screenLine(), language, memoryGb: mem,
    extra: [`storage: caches ${Math.round(b.caches / 1024)} KB, own ${Math.round(b.own / 1024)} KB`, `online: ${navigator.onLine}`, posterLine(), ...(quota ? [quota] : []), ...(otaLine() ? [otaLine() as string] : [])],
  };
}

export const currentReport = (language: string): string => reportText(currentFacts(language));

/** Sends [text]; the code to read out in the chat, or the reason it did not go. Only ever called by a press of the button. */
export async function sendReport(text: string, fetchFn: typeof fetch = fetch): Promise<{ code: string } | { error: string }> {
  const ctl = typeof AbortController !== "undefined" ? new AbortController() : null;
  const timer = setTimeout(() => ctl?.abort(), 15_000);
  try {
    const res = await fetchFn(URL, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ text }), signal: ctl?.signal });
    const body = (await res.json().catch(() => ({}))) as { code?: string; error?: string };
    if (res.ok && typeof body.code === "string") return { code: body.code };
    return { error: body.error ?? String(res.status) };
  } catch (e) {
    return { error: String((e as { message?: string } | null)?.message ?? e).slice(0, 80) };
  } finally {
    clearTimeout(timer);
  }
}
