// Parental control, the Android app's rules (core/content/AdultCategoryClassifier.kt, core/util/Pin.kt):
// a kids profile hides adult provider categories, and a profile may be locked with a PIN stored only as a
// salted hash, in the same `salt:sha256(salt+pin)` hex form, so a backup moves between the apps.

/**
 * Provider category names only: applying these words to programme titles would hide "Sex and the City".
 * IPTV protocols carry no dependable adult flag, so the category name is all there is.
 */
const SAFE_EXCEPTIONS = [/\badult\s+swim\b/g];
const ADULT_MARKERS = [
  /(?:^|\s)(?:18\+|\+18|21\+|\+21)(?:$|\s)/,
  /\b(?:adult|adults|xxx|porn|porno|pornography|erotic|erotica|erotik|sex|sexy|playboy|hustler|redlight)\b/,
  /\b(?:adulte|adultes|adulto|adultos|adulti|volwassenen|vuxen|voksne|aikuisille)\b/,
  /\b(?:dla\s+doros.ych|pro\s+dospele|pro\s+dospely|fur\s+erwachsene|para\s+adultos)\b/,
  /(?:yetiskin|для\s+взрослых|взрослые|للكبار|بالغين|成人|成年人|성인)/,
  /\brated\s+r\b/,
  // More words providers use for the same groups (Cyrillic has no \b in a JS pattern, so word starts are matched).
  /\b(?:nsfw|hentai|brazzers|dorcel|penthouse|milf|18plus|xxl\s+adult|for\s+adults|night\s+club\s+18)\b/,
  /(?:^|\s)(?:эрот|еротик|порн|секс|интим|клубничк|для\s+дорослих|дорослі|взросл|ххх|xxx|ночн\S*\s+клуб|18\s+плюс)/,
  // Word starts, so any ending or a typo after the root still counts: erotic, erotika, eroticheskie, pornos...
  /(?:^|\s)(?:erot|porn|xxx|hentai|nsfw|adult|18plus|kattalar\s+uchun|ересек|kattalarga)/,
];

/**
 * Channel names that are adult whatever group the provider put them in (a Playboy channel in "Кино"): brand names and
 * plain words only, never a film title.
 */
const ADULT_CHANNELS = [
  /\b(?:playboy|hustler|brazzers|dorcel|penthouse|redlight|private\s+tv|vivid|babes\s+tv|passion\s+xxx|barely\s+legal|xxx|porn|porno|erotic|erotica|erotik|eroxxx|hot\s+pleasure|reality\s+kings|nsfw)\b/,
  /(?:^|\s)(?:эрот|порн|русская\s+ночь|о\s+ля\s+ля|шалун|ххх|xxx|интим\s+тв|erot|porn|playboy|brazzers|hustler|dorcel|penthouse)/,
  /(?:^|\s)(?:18\+|\+18|21\+)(?:$|\s)/,
];

/** Letters, digits and "+" kept, everything else one space. */
function compact(value: string): string {
  return value.replace(/[^\p{L}\p{N}+]/gu, " ").replace(/\s+/g, " ").trim();
}

/** Whether a provider category is for adults (a kids profile does not see it). */
export function isAdultCategory(name: string | null | undefined): boolean {
  if (!name || name.trim() === "") return false;
  const raw = compact(name.toLowerCase());
  const withoutMarks = compact(name.normalize("NFKD").replace(/\p{M}+/gu, "").toLowerCase());
  for (const candidate of raw === withoutMarks ? [raw] : [raw, withoutMarks]) {
    const cleaned = SAFE_EXCEPTIONS.reduce((v, e) => v.replace(e, " "), candidate);
    if (ADULT_MARKERS.some((m) => m.test(cleaned))) return true;
  }
  return false;
}

/** Whether a channel is for adults by its own name, whatever its group (see ADULT_CHANNELS). */
export function isAdultChannel(name: string | null | undefined): boolean {
  if (!name || name.trim() === "") return false;
  const raw = compact(name.toLowerCase());
  const withoutMarks = compact(name.normalize("NFKD").replace(/\p{M}+/gu, "").toLowerCase());
  return [raw, withoutMarks].some((v) => ADULT_CHANNELS.some((m) => m.test(v)));
}

/** The channels a profile sees: with adults hidden, none of an adult category and none with an adult name. */
export function visibleTo<T extends { group: string; name?: string }>(channels: readonly T[], kids: boolean): readonly T[] {
  return kids ? channels.filter((c) => !isAdultCategory(c.group) && !isAdultChannel(c.name)) : channels;
}

// SHA-256, small and synchronous: crypto.subtle exists only in secure contexts, which a TV app may not be.
const K = [
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01,
  0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc,
  0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147,
  0x06ca6351, 0x14292967, 0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08,
  0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208,
  0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
];

/** SHA-256 of [bytes], hex. */
export function sha256Hex(bytes: Uint8Array): string {
  const h = [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19];
  const length = bytes.length;
  const padded = new Uint8Array(((length + 9 + 63) >> 6) << 6);
  padded.set(bytes);
  padded[length] = 0x80;
  const bits = length * 8;
  const view = new DataView(padded.buffer);
  view.setUint32(padded.length - 8, Math.floor(bits / 0x100000000));
  view.setUint32(padded.length - 4, bits >>> 0);
  const w = new Uint32Array(64);
  for (let off = 0; off < padded.length; off += 64) {
    for (let i = 0; i < 16; i++) w[i] = view.getUint32(off + i * 4);
    for (let i = 16; i < 64; i++) {
      const a = w[i - 15] as number;
      const b = w[i - 2] as number;
      const s0 = ((a >>> 7) | (a << 25)) ^ ((a >>> 18) | (a << 14)) ^ (a >>> 3);
      const s1 = ((b >>> 17) | (b << 15)) ^ ((b >>> 19) | (b << 13)) ^ (b >>> 10);
      w[i] = ((w[i - 16] as number) + s0 + (w[i - 7] as number) + s1) >>> 0;
    }
    let [a, b, c, d, e, f, g, hh] = h as [number, number, number, number, number, number, number, number];
    for (let i = 0; i < 64; i++) {
      const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
      const ch = (e & f) ^ (~e & g);
      const t1 = (hh + S1 + ch + (K[i] as number) + (w[i] as number)) >>> 0;
      const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
      const maj = (a & b) ^ (a & c) ^ (b & c);
      const t2 = (S0 + maj) >>> 0;
      hh = g; g = f; f = e; e = (d + t1) >>> 0; d = c; c = b; b = a; a = (t1 + t2) >>> 0;
    }
    h[0] = ((h[0] as number) + a) >>> 0; h[1] = ((h[1] as number) + b) >>> 0; h[2] = ((h[2] as number) + c) >>> 0; h[3] = ((h[3] as number) + d) >>> 0;
    h[4] = ((h[4] as number) + e) >>> 0; h[5] = ((h[5] as number) + f) >>> 0; h[6] = ((h[6] as number) + g) >>> 0; h[7] = ((h[7] as number) + hh) >>> 0;
  }
  return h.map((x) => x.toString(16).padStart(8, "0")).join("");
}

const toHex = (b: Uint8Array): string => Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("");
function fromHex(s: string): Uint8Array | null {
  if (s.length % 2 !== 0 || /[^0-9a-f]/i.test(s)) return null;
  const out = new Uint8Array(s.length / 2);
  for (let i = 0; i < out.length; i++) out[i] = parseInt(s.slice(i * 2, i * 2 + 2), 16);
  return out;
}

/** UTF-8 bytes of [text] by hand: an old TV engine (Tizen 2.4) has no TextEncoder, and a PIN that cannot be hashed is never saved. */
export function utf8(text: string): Uint8Array {
  const out: number[] = [];
  for (let i = 0; i < text.length; i++) {
    let c = text.charCodeAt(i);
    if (c >= 0xd800 && c < 0xdc00 && i + 1 < text.length) {
      const d = text.charCodeAt(i + 1);
      if (d >= 0xdc00 && d < 0xe000) { c = 0x10000 + ((c - 0xd800) << 10) + (d - 0xdc00); i++; }
    }
    if (c < 0x80) out.push(c);
    else if (c < 0x800) out.push(0xc0 | (c >> 6), 0x80 | (c & 63));
    else if (c < 0x10000) out.push(0xe0 | (c >> 12), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
    else out.push(0xf0 | (c >> 18), 0x80 | ((c >> 12) & 63), 0x80 | ((c >> 6) & 63), 0x80 | (c & 63));
  }
  return Uint8Array.from(out);
}

function digest(salt: Uint8Array, pin: string): string {
  const p = utf8(pin);
  const all = new Uint8Array(salt.length + p.length);
  all.set(salt);
  all.set(p, salt.length);
  return sha256Hex(all);
}

/** How much app-on time "Forgot the PIN" takes before the 18+ lock goes. */
export const ADULT_RESET_MS = 24 * 3_600_000;
/** The step the remaining time is counted down by while the app is on. */
export const ADULT_RESET_TICK_MS = 5 * 60_000;

/**
 * What is left of an 18+ PIN reset after [elapsedMs] of the app being on, measured by a clock that setting the TV's
 * time cannot move (performance.now). One step never counts for more than a tick, so a TV that slept does not either.
 */
export function adultResetLeftAfter(leftMs: number, elapsedMs: number): number {
  return Math.max(0, leftMs - Math.min(Math.max(0, elapsedMs), ADULT_RESET_TICK_MS));
}

/** A PIN as stored: `salt:sha256(salt+pin)`, both hex, an 8-byte random salt ([salt] is for tests). */
export function hashPin(pin: string, salt?: Uint8Array): string {
  const s = salt ?? (() => {
    const b = new Uint8Array(8);
    if (typeof crypto !== "undefined" && crypto.getRandomValues) crypto.getRandomValues(b);
    else for (let i = 0; i < 8; i++) b[i] = Math.floor(Math.random() * 256);
    return b;
  })();
  return `${toHex(s)}:${digest(s, pin)}`;
}

/** Whether [pin] opens [stored]; no PIN stored opens with anything, a damaged one with nothing. */
export function verifyPin(pin: string, stored: string | null | undefined): boolean {
  if (!stored || stored.trim() === "") return true;
  const parts = stored.split(":");
  if (parts.length !== 2) return false;
  const salt = fromHex(parts[0] as string);
  return salt !== null && digest(salt, pin) === parts[1];
}

/** A PIN is 4 to 6 digits, as on Android. */
export function validPin(pin: string): boolean {
  return /^\d{4,6}$/.test(pin);
}
