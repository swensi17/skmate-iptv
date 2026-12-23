// The oldest Samsung TVs (Tizen 2.4, 2016) know no CSS custom properties: every value written as var(--x) gets a plain
// copy right before it, worked out from the :root defaults. A browser that knows var() takes the second line (and so
// still follows a theme or zoom set at run time); an old one keeps the first. Used by the "old" build only.
const VAR = /var\(\s*(--[\w-]+)\s*(?:,\s*((?:[^()]|\([^()]*\))*))?\)/;

const { readFileSync } = require("node:fs");
const postcss = require("postcss");

/** The plain :root custom properties of [root] (not themed or media-bound ones) into [defs]. */
function collect(root, defs) {
  root.walkRules((rule) => {
    if (rule.selector.trim() !== ":root" || (rule.parent && rule.parent.type === "atrule")) return;
    rule.walkDecls((d) => { if (d.prop.startsWith("--")) defs.set(d.prop, d.value.trim()); });
  });
}

/** "calc(26px * 1 * 1)" → "26px": the light build resizes plain px only (state/look.ts), so the channel names kept their size. */
function product(v) {
  const m = /^calc\((\d*\.?\d+)px((?: \* \d*\.?\d+)+)\)$/.exec(v.trim());
  if (!m) return v;
  return `${Math.round(m[2].split("*").slice(1).reduce((n, f) => n * parseFloat(f), parseFloat(m[1])) * 100) / 100}px`;
}

/** [files]: the stylesheets whose :root values every other stylesheet uses (each file is transformed alone). */
module.exports = function inlineVars(opts = {}) {
  const shared = new Map();
  for (const f of opts.files || []) { try { collect(postcss.parse(readFileSync(f, "utf8")), shared); } catch { /* left out */ } }
  return {
    postcssPlugin: "skmate-inline-vars",
    OnceExit(root) {
      // The flex-gap fallback (legacy-tv.cjs) keeps each child's own margin in --nfg-* variables. Without variables
      // the gap alone is kept (the child's own margin then comes from its own rule) and the rest goes.
      root.walkDecls((d) => {
        if (d.prop.startsWith("--nfg-")) { d.remove(); return; }
        if (d.value.indexOf("var(--nfg-") < 0) return;
        const v = d.value.replace(/var\(--nfg-[a-z]+\)/g, "0px");
        if (/^[\s0px+\-()calc]*$/.test(v)) d.remove(); else d.value = v.replace(/ \+ 0px/g, "").replace(/calc\(([^()+\-]*)\)/g, "$1");
      });
      root.walkRules((r) => { if (r.nodes && r.nodes.length === 0) r.remove(); });
      const defs = new Map(shared);
      collect(root, defs);
      const resolve = (value, depth) => {
        if (depth > 12) return null;
        let out = value;
        for (let i = 0; i < 64; i++) {
          const m = VAR.exec(out);
          if (!m) return out;
          let v = defs.get(m[1]);
          if (v === undefined && m[2] !== undefined) v = m[2];
          if (v === undefined) return null;
          const r = resolve(v, depth + 1);
          if (r === null) return null;
          out = out.slice(0, m.index) + r + out.slice(m.index + m[0].length);
        }
        return null;
      };
      root.walkDecls((d) => {
        if (d.prop.startsWith("--") || d.value.indexOf("var(") < 0) return;
        const plain = resolve(d.value, 0);
        if (plain !== null && plain !== d.value) d.cloneBefore({ value: product(plain) });
      });
    },
  };
};
module.exports.postcss = true;
