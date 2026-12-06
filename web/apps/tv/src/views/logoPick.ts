/**
 * The logo a row tries now: the playlist's own, else the guide's; one that did not load is passed over for the next.
 * All of them failed: the last one tried (the row then shows its badge).
 */
export function pickLogo(own: string | undefined, guide: string | undefined, broken: readonly string[]): string | undefined {
  return [own, guide].find((u): u is string => !!u && !broken.includes(u)) ?? (own ?? guide);
}

/** The host of a logo address, never its login, port or path (it goes into a report): empty for anything not http(s). */
export function hostOfLogo(url: string): string {
  return /^https?:\/\/(?:[^/?#@]*@)?([^/?#:@]+)/i.exec(url)?.[1] ?? "";
}
