import { Deflate, deflateSync, Inflate, inflateSync, strFromU8, strToU8, unzipSync } from "fflate";
import { breathe } from "./yielder";

/*
 * Text packed for a TV that gives the app little room (13 MB on an LG with 200 MB free, with the app's own updates in
 * it): a guide or a playlist takes a fifth to a tenth of its size.
 */

const PIECE = 64 * 1024;
/** The packer's table: 32 KB for each record. By itself it took half a megabyte for each of a guide's hundreds, for the same size packed. */
const TABLE = 2;

/** A stored record packed: small pieces only (a few milliseconds each). */
export const packRecord = (v: unknown): Uint8Array => deflateSync(strToU8(JSON.stringify(v)), { level: 6, mem: TABLE });
export const unpackNow = (b: Uint8Array): string => strFromU8(inflateSync(b));
export const unpackRecord = (b: Uint8Array): unknown => JSON.parse(unpackNow(b)) as unknown;

/** The file [name] of a ZIP, the others left packed; null when it is not there or is larger than a backup can be. */
export function fileInZip(zip: Uint8Array, name: string): Uint8Array | null {
  return unzipSync(zip, { filter: (f) => f.name === name && f.originalSize <= 64 * 1024 * 1024 })[name] ?? null;
}

/** A whole playlist packed a piece at a time, the remote answered in between. */
export async function packText(text: string): Promise<Uint8Array> {
  const out: Uint8Array[] = [];
  let size = 0;
  const z = new Deflate({ level: 6, mem: TABLE }, (chunk) => { out.push(chunk); size += chunk.length; });
  for (let i = 0; i < text.length;) {
    let end = Math.min(text.length, i + PIECE);
    const last = text.charCodeAt(end - 1);
    if (end < text.length && last >= 0xd800 && last < 0xdc00) end++; // the two halves of one character stay together
    z.push(strToU8(text.slice(i, end)), false);
    i = end;
    await breathe();
  }
  z.push(new Uint8Array(0), true);
  const all = new Uint8Array(size);
  let at = 0;
  for (const c of out) { all.set(c, at); at += c.length; }
  return all;
}

export async function unpackText(b: Uint8Array): Promise<string> {
  const decoder = new TextDecoder("utf-8");
  let text = "";
  const z = new Inflate((chunk, last) => { text += decoder.decode(chunk, { stream: !last }); });
  for (let i = 0; i < b.length; i += PIECE) {
    z.push(b.subarray(i, i + PIECE), i + PIECE >= b.length);
    await breathe();
  }
  return text;
}
