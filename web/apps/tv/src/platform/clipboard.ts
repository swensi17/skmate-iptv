/**
 * The link copied on this device, if the browser lets the page read it (webOS, Tizen and Chromium do once the app
 * is in front; a browser may ask first or refuse). Anything that is not a single http(s) link reads as nothing, and
 * so does a clipboard that takes too long: the row that offers it is simply not shown.
 */
export async function readCopiedLink(waitMs = 800): Promise<string | null> {
  const clip = typeof navigator !== "undefined" ? (navigator as Navigator & { clipboard?: { readText?: () => Promise<string> } }).clipboard : undefined;
  if (!clip || typeof clip.readText !== "function") return null;
  try {
    const text = await Promise.race([clip.readText(), new Promise<string>((resolve) => setTimeout(() => resolve(""), waitMs))]);
    return copiedLink(text);
  } catch {
    return null;
  }
}

/** One http(s) link out of copied text, trimmed; null for anything else. */
export function copiedLink(text: string | null | undefined): string | null {
  const s = (text ?? "").trim();
  if (s.length === 0 || s.length > 2048 || /\s/.test(s)) return null;
  return /^https?:\/\/[^/\s]+/i.test(s) ? s : null;
}
