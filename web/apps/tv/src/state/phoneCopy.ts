import { packText, unpackText } from "@skmate/epg";
import { fromB64u, newKey, openSealed, seal, toB64u } from "./pairCrypto";
import { patiently, relayCode, relayWaitRaw, type RelayCode, untilCode } from "./phoneRelay";
import { FIRST_WAY, leaveWay } from "./ways";

/** A copy is larger than a question, and a home network can be slow. */
const LEAVE_MS = 30_000;

/*
 * A backup as a file on the viewer's phone and back (#5552, #5566, #5568): a copy inside the app goes with the app. The
 * way is the playlists' own (phoneRelay.ts), and the service needs nothing new: it takes a backup of two TVs' sync, a
 * text that begins with "{". Here that text is a box sealed with a key that is only in the QR after the "#", so the
 * service holds bytes it cannot read. The page the phone opens is public/copy.
 *
 * The box: {"sealed":1,"n":nonce,"b":sealed JSON}, inside it {"text": the backup} or {"gz": raw deflate, base64url}.
 */
export const COPY_PAGE = "https://skmate.uz/copy/";

/** What the service takes in one text, with a little to spare. */
const MOST = 199_000;
/** A backup longer than this goes packed: sealed, three bytes a character at worst, it still fits. */
const PLAIN_MOST = 40_000;

export class TooBig extends Error { constructor() { super("too big"); this.name = "TooBig"; } }

/** [text] as the box for [c]. */
export async function sealCopy(c: RelayCode, text: string): Promise<Record<string, string>> {
  const inside: Record<string, string> = text.length <= PLAIN_MOST ? { text } : { gz: toB64u(await packText(text)) };
  const box = JSON.stringify({ sealed: 1, ...(await seal(c.key ?? "", c.code, inside)) });
  if (box.length > MOST) throw new TooBig();
  return { kind: "backup", text: box };
}

/** The backup inside what came to [c]; null when it was not sealed with its key. */
export async function openCopy(c: RelayCode, payload: Record<string, string>): Promise<string | null> {
  if (payload.kind !== "backup" || !c.key) return null;
  try {
    const box = JSON.parse(payload.text ?? "") as { sealed?: unknown; n?: unknown; b?: unknown };
    if (box.sealed !== 1 || typeof box.n !== "string" || typeof box.b !== "string") return null;
    const inside = await openSealed(c.key, c.code, box.n, box.b);
    if (!inside) return null;
    if (inside.text !== undefined) return inside.text;
    const packed = fromB64u(inside.gz ?? "");
    return packed && packed.length > 0 ? await unpackText(packed) : null;
  } catch { return null; }
}

/** A code with its key. */
export async function copyCode(signal?: AbortSignal): Promise<RelayCode> { return { ...(await relayCode(true, signal)), key: newKey() }; }

/** The QR of a copy to take ("save": with the right to read this one code) or to bring back ("load"). */
export const copyLink = (c: RelayCode, way: "save" | "load"): string =>
  `${COPY_PAGE}?${way === "load" ? `c=${c.code}&` : ""}s=${c.way ?? FIRST_WAY.id}#${way === "save" ? `w=${c.code}.${encodeURIComponent(c.secret)}&` : ""}k=${c.key ?? ""}`;

/** Leaves [text] for the phone. */
export async function leaveCopy(c: RelayCode, text: string): Promise<void> {
  const payload = await sealCopy(c, text);
  const base = `${c.plain === true && !!c.key ? "http" : "https"}://${c.base ?? FIRST_WAY.base}`;
  const sent = fetch(`${base}/send`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ code: c.code, payload }) });
  const r = await Promise.race([sent, new Promise<never>((_, no) => { setTimeout(() => no(new Error("pair 0")), LEAVE_MS); })]);
  const said = await r.json().catch(() => null) as { ok?: boolean } | null;
  if (r.status !== 200 || !said?.ok) throw new Error(`pair ${r.status}`);
}

/** What the window shows of the way there: the QR with the end of its life (s), null while the next one is on its way. */
export interface CopyLook { onQr: (qr: { link: string; until: number } | null) => void; onMissed: () => void; onWrong: () => void }

/**
 * The one door between the window and the phone: gives [text] to the phone ("save": runs until [live] says no, a new QR
 * each time the old one ends) or waits for a copy from it ("load": resolves with its text; null when closed). Another
 * way there (the home network) goes in here, the window and what is in the copy stay as they are.
 * [takes] tells a copy from anything else. Throws TooBig, or when the way is gone for good.
 */
export async function exchangeCopy(o: { text?: string; takes: (text: string) => boolean; live: () => boolean; signal?: AbortSignal | undefined } & CopyLook): Promise<string | null> {
  for (;;) {
    const c = await untilCode(() => copyCode(o.signal), o.live, o.onMissed);
    if (!o.live() || !c) return null;
    if (o.text !== undefined) {
      const text = o.text;
      await patiently(() => leaveCopy(c, text), o.live, 2);
      if (!o.live()) return null;
      o.onQr({ link: copyLink(c, "save"), until: c.until });
      // The code runs out: a new one with the same copy, so the QR on the screen always works.
      await new Promise<void>((ok) => { setTimeout(ok, Math.max(30_000, c.until * 1000 - Date.now() - 20_000)); });
      if (!o.live()) return null;
      continue;
    }
    o.onQr({ link: copyLink(c, "load"), until: c.until });
    for (;;) {
      let got: Awaited<ReturnType<typeof relayWaitRaw>>;
      try { got = await patiently(() => relayWaitRaw(c, o.signal), o.live); } catch (e) {
        if (!o.live() || !leaveWay(c.way, true)) throw e;
        break; // this server fell silent: a code of another
      }
      if (!o.live()) return null;
      if (got === "gone") break;
      if (!got) continue;
      const text = await openCopy(c, got);
      if (!o.live()) return null;
      if (text !== null && o.takes(text)) return text;
      o.onWrong();
      break; // sealed with something else, or not a copy: a new code
    }
  }
}
