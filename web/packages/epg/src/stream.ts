import { Gunzip } from "fflate";
import { breathe } from "./yielder";

const UNPACK_STEP = 16 * 1024;

/** The decoder a guide's first bytes ask for; UTF-8 when they name none or the engine does not know it. */
export function decoderFor(head: Uint8Array | undefined): TextDecoder {
  let start = "";
  for (let i = 0; head && i < Math.min(200, head.length); i++) start += String.fromCharCode(head[i] as number);
  const name = /^[^<]*<\?xml[^>]*\sencoding=["']([\w.:-]+)["']/i.exec(start)?.[1];
  if (name && !/^utf-?8$/i.test(name)) { try { return new TextDecoder(name); } catch { /* unknown here */ } }
  return new TextDecoder("utf-8");
}

/**
 * Reads a guide response chunk by chunk into [onText]; gzip (the usual `.xml.gz`) is unpacked on the fly,
 * so neither the packed nor the unpacked file is ever held whole. Between chunks it lets the screen breathe:
 * a TV that decodes a 20 MB guide must still answer the remote.
 */
export async function readGuide(res: Response, onText: (text: string) => void | Promise<void>): Promise<void> {
  // The first piece says how the file is written (<?xml … encoding="windows-1251"?>): read as UTF-8, a Cyrillic guide in
  // another encoding had no readable name or title at all.
  let known: TextDecoder | null = null;
  const decoder = { decode: (b?: Uint8Array, o?: { stream: boolean }): string => { if (!known) known = decoderFor(b); return b ? known.decode(b, o) : known.decode(); } }; // Chromium 47 throws at an `undefined` given in so many words
  let gz: Gunzip | null = null;
  let pending: Promise<void> | void = undefined;
  // Pieces are handed on strictly in order, also when one push unpacks into several.
  const emit = (text: string) => { if (text !== "") pending = pending ? pending.then(() => onText(text)) : onText(text); };

  /** One received piece, unpacked a quarter at a time: a packed piece grows to ten times its size. */
  const feed = async (value: Uint8Array): Promise<void> => {
    if (first) {
      first = false;
      if (value[0] === 0x1f && value[1] === 0x8b) gz = new Gunzip((chunk) => emit(decoder.decode(chunk, { stream: true })));
    }
    for (let i = 0; i < value.length; i += UNPACK_STEP) {
      const part = value.length <= UNPACK_STEP ? value : value.subarray(i, i + UNPACK_STEP);
      if (gz) gz.push(part, false); else emit(decoder.decode(part, { stream: true }));
      await pending;
      pending = undefined;
      await breathe();
    }
  };
  let first = true;

  const body = res.body;
  /** Ends the download itself when the reading stops halfway: left alone, the rest of the file still came in. */
  let stop: () => void = () => undefined;
  const stops = (r: { cancel(): Promise<unknown> }) => { stop = () => { try { r.cancel().catch(() => undefined); } catch { /* ended already */ } }; };
  const Native = ((typeof self !== "undefined" ? self : globalThis) as { DecompressionStream?: new (format: string) => TransformStream<Uint8Array, Uint8Array> }).DecompressionStream;
  try {
  if (body && Native) {
    // The engine's own gzip (Chromium 80+: webOS 6+, Tizen 7+): several times faster than unpacking in script, which
    // was most of the time a weak TV spent on a guide. The first piece tells a packed file from a plain one.
    const reader = body.getReader();
    stops(reader);
    const head = await reader.read();
    const firstPiece = head.value;
    if (!head.done && firstPiece && firstPiece[0] === 0x1f && firstPiece[1] === 0x8b) {
      first = false;
      const packed = new ReadableStream<Uint8Array>({
        start(c) { c.enqueue(firstPiece); },
        async pull(c) { const { done, value } = await reader.read(); if (done) c.close(); else if (value) c.enqueue(value); },
        cancel(reason) { return reader.cancel(reason); },
      });
      const out = packed.pipeThrough(new Native("gzip")).getReader();
      for (;;) {
        const { done, value } = await out.read();
        if (done) break;
        if (value) await feed(value);
      }
    } else {
      if (!head.done && firstPiece) await feed(firstPiece);
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        if (value) await feed(value);
      }
    }
  } else if (!body) {
    // No streaming (an old engine, fetch on XMLHttpRequest): the file arrives whole, but it is still unpacked and
    // read piece by piece. Unpacked in one go, a 20 MB guide became a string of hundreds of megabytes in one task,
    // more than a TV with 1 GB has (a webOS 2 TV restarted).
    await feed(new Uint8Array(await res.arrayBuffer()));
  } else {
    const reader = body.getReader();
    stops(reader);
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) await feed(value);
    }
  }
  } catch (e) { stop(); throw e; }
  if (gz) (gz as Gunzip).push(new Uint8Array(0), true);
  emit(decoder.decode());
  await pending;
}
