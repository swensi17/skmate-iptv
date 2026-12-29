import { t } from "../i18n";
import { clock } from "../time";
import { hostOf } from "@skmate/epg";

/*
 * A guide's server that answers "too many requests" (429, or 503 with a Retry-After) is left alone for as long as it
 * asks, also after a restart: asked again at every start, www.open-epg.com never let the TV in again (#4436).
 */

const KEY = "skmate.guideRest";
const HOUR = 3_600_000;
/** The wait after one, two, three and more such answers in a row, when the server does not name its own. */
const WAITS = [HOUR, 3 * HOUR, 6 * HOUR, 12 * HOUR] as const;
/** No server keeps the guide away for longer than this. */
export const LONGEST_REST = 24 * HOUR;

/** Source -> [when it may be asked again, answers of this kind in a row, the status]. */
type Rests = Record<string, [number, number, number]>;

/** The address itself is not written down a second time: it may carry the viewer's token. */
function mark(url: string): string {
  let h = 5381;
  for (let i = 0; i < url.length; i++) h = ((h * 33) ^ url.charCodeAt(i)) | 0;
  return `${url.length}.${(h >>> 0).toString(36)}`;
}

function read(): Rests {
  try { const v = JSON.parse(localStorage.getItem(KEY) ?? "{}") as Rests | null; return v && typeof v === "object" ? v : {}; } catch { return {}; }
}

/** `Retry-After`: seconds, or a date; 0 when it says neither (or the browser does not show it). */
export function retryAfterMs(value: string | null | undefined, now: number): number {
  const v = (value ?? "").trim();
  if (/^\d+$/.test(v)) return Number(v) * 1000;
  const at = v ? Date.parse(v) : NaN;
  return Number.isFinite(at) ? Math.max(0, at - now) : 0;
}

/** Until when [url] is left alone; 0 when it may be asked. */
export function restUntil(url: string, now = Date.now()): number {
  const until = read()[mark(url)]?.[0] ?? 0;
  // A TV whose clock was ahead when this was written does not wait for that day.
  return until > now && until <= now + LONGEST_REST ? until : 0;
}

/** Writes down what [url]'s server answered. */
export function noteAnswer(url: string, status: number, retryAfter: string | null | undefined, now = Date.now()): void {
  const all = read();
  const key = mark(url);
  const asked = retryAfterMs(retryAfter, now);
  if (status === 429 || (status === 503 && asked > 0)) {
    const n = (all[key]?.[1] ?? 0) + 1;
    all[key] = [now + Math.min(LONGEST_REST, asked || (WAITS[Math.min(n, WAITS.length) - 1] as number)), n, status];
  } else if (all[key]) delete all[key];
  else return;
  for (const k in all) if ((all[k] as Rests[string])[0] < now - 7 * LONGEST_REST) delete all[k]; // a source no longer used
  try { localStorage.setItem(KEY, JSON.stringify(all)); } catch { /* storage full: this run only */ }
}

/** [open] that does not ask a server still resting; [byHand] ("Update now") asks it all the same. */
export function restingOpener(open: (url: string) => Promise<Response>, byHand: boolean): (url: string) => Promise<Response> {
  // Its other files are not asked for in the same go: the server has just said "too many".
  const refused = new Map<string, number>();
  return async (url) => {
    const host = hostOf(url) ?? url;
    if (refused.has(host)) throw new Error(`HTTP ${refused.get(host)}`);
    if (!byHand && restUntil(url) > 0) throw new Error(`HTTP ${read()[mark(url)]?.[2] ?? 429}`);
    const res = await open(url);
    noteAnswer(url, res.status, res.headers?.get("Retry-After"));
    if (res.status === 429) refused.set(host, res.status);
    return res;
  };
}

/** Why a source gave no guide, in plain words; null for an error there are no words for. */
export function guideErrorText(url: string, error: string): string | null {
  const until = restUntil(url);
  if (until > 0) return t("epgErrWait", { time: clock(until) });
  const code = Number(/^HTTP (\d+)$/.exec(error)?.[1] ?? 0);
  if (code === 401 || code === 403) return t("epgErrDenied");
  if (code === 404 || code === 410) return t("epgErrGone");
  if (code === 429 || code >= 500) return t("epgErrServer");
  if (/^no answer$|failed to fetch|network ?error|network request failed|load failed/i.test(error)) return t("epgErrNet");
  if (/quota/i.test(error)) return t("epgErrSpace");
  return null;
}
