import { packText, unpackText } from "@skmate/epg";
import { fromB64u, newKey, openSealed, seal, toB64u } from "./pairCrypto";
import { relayCode, relayLeave, type RelayCode } from "./phoneRelay";
import { FIRST_WAY } from "./ways";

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
export async function leaveCopy(c: RelayCode, text: string): Promise<void> { await relayLeave(c, await sealCopy(c, text)); }
