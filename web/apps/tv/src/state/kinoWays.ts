import { note } from "./journal";

/*
 * Where the library's list comes from. Some providers close SkMate's server whole (#6335, #6378), as they did with the
 * code from the phone (ways.ts), and skmate.uz opens there: it holds a copy, renewed with every release. The one that
 * answered last goes first; silent for [HEDGE_MS], it is joined by the other, and the first whole answer is taken.
 */
export const HALL = "https://nutrokstore.xyz/skmate/tv/kino/";
const BASES = [HALL, "https://skmate.uz/zal/kino/"] as const;
/** What the copy holds; the rest (a video's description, marks of ads) is made by the server when it is asked. */
const COPIED = /^(?:version$|v1\.json|known\.json|tube-)/;
export const HEDGE_MS = 4_000;
/** An address may hang without a word: not a word from either by then, and the library says so and offers to ask again. */
export const ANSWER_MS = 20_000;
/** One of them has begun to answer: so long is waited for the whole of it. */
export const WHOLE_MS = 90_000;
/** The copy is as old as the release: the server is asked again, beside it, once a day. */
const AGAIN_MS = 24 * 3_600_000;
const KEY = "skmate.kino.way.v1";

let now: { at: number; since: number } | null = null, looked = false;
const state = (): { at: number; since: number } => {
  if (!now) { try { const [at, since] = (localStorage.getItem(KEY) ?? "").split(":"); now = { at: at === "1" ? 1 : 0, since: Number(since) || 0 }; } catch { now = { at: 0, since: 0 }; } }
  return now;
};
/** The place that answered last: 0 the server, 1 the copy. */
export const hallWay = (): number => state().at;
function answered(at: number): void {
  if (state().at === at) return;
  now = { at, since: Date.now() };
  try { localStorage.setItem(KEY, `${at}:${now.since}`); } catch { /* holds for this run */ }
  note("kino", at ? "the server is closed here, the list comes from skmate.uz" : "the list comes from the server again");
}

/** Whether [text] is the file asked for, to its end: a provider's page in its place is no answer. */
export function isWhole(name: string, text: string): boolean {
  const start = text.slice(0, 200).trim(), end = text.slice(-20).trim();
  if (start.charAt(0) !== "{" || end.charAt(end.length - 1) !== "}") return false;
  return /^(?:v1|known)\.json/.test(name) ? /"films"\s*:\s*\[\s*[[{]/.test(text) : COPIED.test(name) ? text.indexOf('"v"') >= 0 : true;
}

function one(base: string, name: string, begun?: () => void): Promise<string> {
  return fetch(base + name).then((r) => { if (!r.ok) throw new Error(`HTTP ${r.status}`); begun?.(); return r.text(); })
    .then((text) => { if (!isWhole(name, text)) throw new Error("not the file"); return text; });
}

/** The server once a day while the copy goes first, a few bytes and nobody waits for them. */
function lookBack(): void {
  if (looked || state().at === 0 || Math.abs(Date.now() - state().since) < AGAIN_MS) return;
  looked = true;
  one(HALL, "version").then(() => answered(0), () => { if (now) { now.since = Date.now(); try { localStorage.setItem(KEY, `${now.at}:${now.since}`); } catch { /* asked at the next start */ } } });
}

/** One of the library's files by its name. */
export function askHall(name: string): Promise<string> {
  if (!COPIED.test(name)) return one(HALL, name);
  const order = state().at ? [1, 0] : [0, 1];
  lookBack();
  return new Promise((done, refuse) => {
    let over = false, begun = 0, failed = 0, why: unknown = null;
    const end = (f: () => void) => { if (over) return; over = true; clearTimeout(hedge); clearTimeout(late); f(); };
    const begin = () => {
      const at = order[begun];
      if (over || at === undefined) return;
      begun++;
      // Another answer may have changed the order since: the first one of the old order says nothing new.
      one(BASES[at] as string, name, spoke).then((text) => end(() => { if (begun > 1 || state().at === order[0]) answered(at); done(text); }), (e: unknown) => {
        why ??= e;
        if (++failed === order.length) end(() => refuse(why)); else begin();
      });
    };
    const give = () => end(() => refuse(why ?? new Error("silent")));
    let late = setTimeout(give, ANSWER_MS), heard = false;
    const spoke = () => { if (over || heard) return; heard = true; clearTimeout(late); late = setTimeout(give, WHOLE_MS); };
    const hedge = setTimeout(begin, HEDGE_MS);
    begin();
  });
}
/** For tests: as after a start. */
export function forgetHallWay(): void { now = null; looked = false; }
