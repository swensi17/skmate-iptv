import { note } from "./journal";

/*
 * What a release says to the viewer (Android ReleaseNotes.kt). Its page on GitHub is written for a browser: it also lists
 * the files, their sums and how to install them. Only the section about what is new is kept; an older release without one
 * gives everything else it says. Nothing of the markup reaches the screen.
 */
export interface NoteLine { kind: "heading" | "point" | "text"; /** `**bold**` may still stand in it. */ text: string }

const HEADING = /^\s{0,3}#{1,6}\s*(.*?)[\s#]*$/;
const POINT = /^\s*[-*+•]\s+(.*)$/;
const NEW = ["что нового", "what's new", "what’s new", "what is new"];
const NOT_FOR_VIEWER = ["файл", "какой файл", "как установить", "files", "how to install", "windows", "linux", "android", "sha-256", "virustotal"];

/** Null where nothing is left to read: a bare address with its "the full list:" says nothing on a TV. */
function cleaned(line: string): string | null {
  const named = line.replace(/!\[[^\]]*\]\([^)]*\)/g, "").replace(/\[([^\]]*)\]\([^)]*\)/g, "$1").replace(/<\/?[a-zA-Z][^>:]*>/g, "").replace(/`/g, "");
  const told = named.replace(/<?\b(?:https?:\/\/|www\.|github\.com\/|t\.me\/)[^\s>)]+[>)]?/g, "").replace(/,?\s*(?:sha-?256:?\s*)?\b[0-9a-f]{64}\b/gi, "");
  const text = told.replace(/\s{2,}/g, " ").trim();
  if (!/[^\s\-–—.,:;()*#<>[\]]/.test(text) || (told !== named && /:$/.test(text))) return null;
  return text;
}

export function readNotes(notes: string): NoteLine[] {
  const parts: Array<{ title: string; lines: NoteLine[] }> = [{ title: "", lines: [] }];
  for (const line of notes.split(/\r?\n/)) {
    const head = HEADING.exec(line);
    if (head) { parts.push({ title: cleaned(head[1] ?? "") ?? "", lines: [] }); continue; }
    const point = POINT.exec(line);
    const text = cleaned(point ? (point[1] as string) : line);
    if (text) (parts[parts.length - 1] as { lines: NoteLine[] }).lines.push({ kind: point ? "point" : "text", text });
  }
  const fresh = parts.find((p) => NEW.indexOf(p.title.toLowerCase()) >= 0 && p.lines.length > 0);
  if (fresh) return fresh.lines;
  const out: NoteLine[] = [];
  for (const p of parts) {
    const title = p.title.toLowerCase();
    if (p.lines.length === 0 || NOT_FOR_VIEWER.some((w) => title.indexOf(w) === 0)) continue;
    if (title && title.indexOf("skmate iptv") !== 0) out.push({ kind: "heading", text: p.title });
    out.push(...p.lines);
  }
  return out;
}

/** A line cut into plain and bold pieces; a mark with no other to close it is plain text. */
export function boldPieces(text: string): Array<{ text: string; bold: boolean }> {
  const cut = text.split("**");
  if (cut.length % 2 === 0) { const last = cut.pop() as string; cut[cut.length - 1] += `**${last}`; }
  return cut.map((x, i) => ({ text: x, bold: i % 2 === 1 })).filter((x) => x.text !== "");
}

const known: Record<string, NoteLine[]> = {};
/** What is new in [version], from its release on GitHub; empty when nobody answered (the window then says the version alone). */
export async function fetchNotes(version: string, open: typeof fetch = fetch, timeoutMs = 10_000): Promise<NoteLine[]> {
  if (known[version]) return known[version] as NoteLine[];
  const ctl = typeof AbortController === "function" ? new AbortController() : null;
  const timer = ctl ? setTimeout(() => ctl.abort(), timeoutMs) : undefined;
  try {
    const res = await open(`https://api.github.com/repos/swensi17/skmate-tv/releases/tags/v${encodeURIComponent(version)}`, { signal: ctl?.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const body = ((await res.json()) as { body?: unknown } | null)?.body;
    return known[version] = readNotes(typeof body === "string" ? body : "");
  } catch (e) {
    note("update", `notes of ${version}: ${(e as Error | null)?.message ?? e}`);
    return [];
  } finally { clearTimeout(timer); }
}
