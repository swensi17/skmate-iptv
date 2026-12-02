import { detectPlatform } from "../platform";
import { localBytes } from "./memory";
import { reportText, type Facts } from "./journal";

/** The report service next to the pairing one (nutrok, skmate_report.py): one POST, a six-letter code back. */
const URL = "https://nutrokstore.xyz/skmate/tv/report/new";

export function currentFacts(language: string): Facts {
  const mem = (navigator as unknown as { deviceMemory?: number }).deviceMemory;
  const b = localBytes();
  return {
    version: __APP_VERSION__, build: __APP_BUILD__, platform: detectPlatform(), ua: navigator.userAgent,
    screen: `${window.innerWidth}x${window.innerHeight}`, language, memoryGb: mem,
    extra: [`storage: caches ${Math.round(b.caches / 1024)} KB, own ${Math.round(b.own / 1024)} KB`, `online: ${navigator.onLine}`],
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
