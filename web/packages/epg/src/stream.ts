import { Gunzip } from "fflate";
import { breathe } from "./yielder";

const UNPACK_STEP = 16 * 1024;

/**
 * Reads a guide response chunk by chunk into [onText]; gzip (the usual `.xml.gz`) is unpacked on the fly,
 * so neither the packed nor the unpacked file is ever held whole. Between chunks it lets the screen breathe:
 * a TV that decodes a 20 MB guide must still answer the remote.
 */
export async function readGuide(res: Response, onText: (text: string) => void | Promise<void>): Promise<void> {
  const decoder = new TextDecoder("utf-8");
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
  if (!body) {
    // No streaming (an old engine, fetch on XMLHttpRequest): the file arrives whole, but it is still unpacked and
    // read piece by piece. Unpacked in one go, a 20 MB guide became a string of hundreds of megabytes in one task,
    // more than a TV with 1 GB has (a webOS 2 TV restarted).
    await feed(new Uint8Array(await res.arrayBuffer()));
  } else {
    const reader = body.getReader();
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      if (value) await feed(value);
    }
  }
  if (gz) (gz as Gunzip).push(new Uint8Array(0), true);
  emit(decoder.decode());
  await pending;
}
