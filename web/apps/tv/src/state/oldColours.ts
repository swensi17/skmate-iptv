import { OLD_TV } from "../platform/oldTv";

/**
 * The themes and the accent on an engine without CSS variables (Tizen 2.4 = Chromium 47, webOS 1-3). The light build
 * writes a plain colour of the dark theme before every var() (postcss/inline-vars.cjs), and such an engine reads only
 * that one: in the light theme half of the screen stayed dark. The page's own stylesheet still holds the themes' blocks
 * and every var(), so the plain values are worked out again from them for the theme chosen. In the dark theme with the
 * usual accent nothing is read and nothing is written: the start costs what it did.
 */
type Vars = Record<string, string>;

const VAR = /var\(\s*(--[\w-]+)\s*(?:,\s*((?:[^()]|\([^()]*\))*))?\)/;
/** A rule without blocks inside it: those of @media and of @keyframes come out one by one. */
const RULE = /([^{}]*)\{([^{}]*)\}/g;
/** What lies over the film is dark in every theme (player.css, wizard.css): its own palette, for what is drawn there. */
const DARK_ROOM = /^\.(tp-in|tp-cats|terms)$/;
const IN_ROOM = /\.(tp-(?!guide(?![\w-])|rail|hole)|terms)/;
/** What the player's panel shares with the other screens. */
const SHARED = /\.(st-|gs|hp-|logo|lrow-num|mini-|spinner|live-mark|n(?![\w-]))/;

/** `:root[data-theme=light][data-x]` and nothing under it: does the page's root answer to it? null for any other selector. */
function rootSays(selector: string, attr: (name: string) => string | null): boolean | null {
  if (!/^:root(\[[^\]]+\])*$/.test(selector)) return null;
  const asks = selector.match(/\[[^\]]+\]/g) || [];
  return asks.every((a) => {
    const m = /^\[([\w-]+)(?:=["']?([^"'\]]*)["']?)?\]$/.exec(a);
    if (!m) return false;
    const has = attr(m[1]!);
    return has !== null && (m[2] === undefined || has === m[2]);
  });
}

function varsIn(body: string, into: Vars): void {
  body.split(";").forEach((d) => {
    const m = /^\s*(--[\w-]+)\s*:\s*([\s\S]*?)\s*$/.exec(d);
    if (m) into[m[1]!] = m[2]!;
  });
}

function resolve(value: string, vars: Vars, depth = 0): string | null {
  if (depth > 12) return null;
  let out = value;
  for (let i = 0; i < 64; i++) {
    const m = VAR.exec(out);
    if (!m) return out;
    const v = vars[m[1]!] !== undefined ? vars[m[1]!]! : m[2];
    const r = v === undefined ? null : resolve(v, vars, depth + 1);
    if (r === null) return null;
    out = out.slice(0, m.index) + r + out.slice(m.index + m[0].length);
  }
  return null;
}

const over = (a: Vars, b: Vars): Vars => { const out: Vars = {}; for (const k in a) out[k] = a[k]!; for (const k in b) out[k] = b[k]!; return out; };

/** The names whose value under [now] is another than under [was]. */
function changed(was: Vars, now: Vars): Vars {
  const out: Vars = {};
  for (const k in now) {
    const a = was[k] === undefined ? null : resolve(was[k]!, was), b = resolve(now[k]!, now);
    if (b !== null && (a === null || a.toLowerCase() !== b.toLowerCase())) out[k] = b;
  }
  return out;
}

const uses = (value: string, names: Vars): boolean => (value.match(/--[\w-]+/g) || []).some((n) => names[n] !== undefined);

/** The stylesheet [css] with its plain values worked out for the root's attributes and [own] variables; itself when nothing is to change. */
export function recoloured(css: string, attr: (name: string) => string | null, own: Vars): string {
  const base: Vars = {}, mine: Array<{ weight: number; vars: Vars }> = [], room: Vars = {};
  let m: RegExpExecArray | null;
  RULE.lastIndex = 0;
  while ((m = RULE.exec(css))) {
    if (m[2]!.indexOf("--") < 0) continue;
    m[1]!.split(",").forEach((one) => {
      const s = one.trim();
      if (s === ":root") { varsIn(m![2]!, base); return; }
      const says = rootSays(s, attr);
      if (says) { const vars: Vars = {}; varsIn(m![2]!, vars); mine.push({ weight: (s.match(/\[/g) || []).length, vars }); }
      if (says !== null) return;
      const parts = /^(:root\S*)?\s*(\.[\w-]+)$/.exec(s);
      if (parts && DARK_ROOM.test(parts[2]!) && (!parts[1] || rootSays(parts[1], attr))) varsIn(m![2]!, room);
    });
  }
  mine.sort((a, b) => a.weight - b.weight); // as the cascade has it
  let now = base;
  mine.forEach((x) => { now = over(now, x.vars); });
  now = over(now, own);
  const other = changed(base, now);
  let any = false;
  for (const _ in other) { any = true; break; }
  if (!any) return css;
  const light = attr("data-theme") === "light";
  const inRoom = light ? over(now, room) : now;
  const roomOther = light ? changed(now, inRoom) : {};

  return css.replace(RULE, (whole, selector: string, body: string) => {
    if (body.indexOf("var(") < 0) return whole;
    // One rule may be written for both: the page's colours stay in it, the room's come after for its own part.
    const dark = light && selector.split(",").every((s) => IN_ROOM.test(s));
    const vars = dark ? inRoom : now;
    const decls = body.split(";");
    const again: string[] = [];
    let touched = false;
    for (let i = 0; i < decls.length; i++) {
      const d = decls[i]!, at = d.indexOf(":"), prop = d.slice(0, at).trim();
      if (at < 0 || prop.indexOf("--") === 0 || d.indexOf("var(") < 0) continue;
      const value = d.slice(at + 1);
      if (uses(value, other)) {
        const plain = resolve(value, vars);
        if (plain !== null) for (let k = i - 1; k >= 0; k--) {
          if (decls[k]!.slice(0, decls[k]!.indexOf(":")).trim() !== prop) continue;
          decls[k] = `${prop}:${plain}`; touched = true;
          break;
        }
      }
      if (light && !dark && uses(value, roomOther)) { const plain = resolve(value, inRoom); if (plain !== null) again.push(`${prop}:${plain}`); }
    }
    const out = touched ? `${selector}{${decls.join(";")}}` : whole;
    if (again.length === 0) return out;
    // The same rule once more for what stands in the dark room, its palette in place of the page's.
    const there: string[] = [];
    selector.split(",").forEach((one) => {
      const s = one.trim(), root = /^((?::root|html)\S*)\s+([\s\S]+)$/.exec(s);
      if (IN_ROOM.test(s)) { there.push(s); return; }
      if (!SHARED.test(s) || s.charAt(0) === "@") return;
      [".tp-in", ".tp-cats"].forEach((r) => there.push(root ? `${root[1]} ${r} ${root[2]}` : `${r} ${s}`));
    });
    return there.length ? `${out}${there.join(",")}{${again.join(";")}}` : out;
  });
}

/** An engine without var(): only there, and only in the light build. */
export function lacksVars(): boolean {
  const css = (window as unknown as { CSS?: { supports?: (p: string, v: string) => boolean } }).CSS;
  return OLD_TV && !(css && css.supports && css.supports("--a", "0"));
}

const kept: Array<{ el: HTMLStyleElement; css: string; shown: string }> = [];

/** True when a stylesheet was written again: what was done to its rules (state/look.ts) is gone with the old ones. */
export function recolour(root: HTMLElement, own: Record<string, string | null>): boolean {
  if (!lacksVars()) return false;
  const vars: Vars = {};
  for (const k in own) if (own[k]) vars[k] = own[k]!;
  if (kept.length === 0) {
    const all = document.getElementsByTagName("style");
    for (let i = 0; i < all.length; i++) { const css = all[i]!.textContent || ""; if (css.indexOf("--st-page") >= 0) kept.push({ el: all[i]!, css, shown: css }); }
  }
  let wrote = false;
  kept.forEach((k) => {
    const css = recoloured(k.css, (n) => root.getAttribute(n), vars);
    if (css === k.shown) return;
    k.el.textContent = k.shown = css;
    wrote = true;
  });
  return wrote;
}
