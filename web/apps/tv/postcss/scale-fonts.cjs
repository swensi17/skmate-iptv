// Settings › font size scales every text through --fs. The stylesheets are written in plain px; here, as they are built,
// each font size becomes `calc(Npx * var(--fs, 1))` (a var, so a popup can set its own). It used to be done on the TV at
// every start: thousands of rules read, written and the page restyled before the first list could settle. Not used by the
// "old" build: its engines refuse var() (state/look.ts resizes those in px).
const FS = "var(--fs, 1)";
const PX = /^(-?\d*\.?\d+)px$/;

/** A font-size value made scalable: "20px" → "calc(20px * var(--fs, 1))"; anything else (em, %, keywords, done) as it is. */
function scalableSize(v) {
  const m = PX.exec(v.trim());
  return m ? `calc(${m[1]}px * ${FS})` : null;
}

/** The size inside a `font` shorthand made scalable: "600 20px var(--st-font)" → "600 calc(20px * var(--fs, 1)) var(--st-font)". */
function scalableFont(v) {
  // "700 14px/1 inherit" is no valid font and is dropped by the browser; with a var() in it, it would be kept and undo others.
  if (v.indexOf("--fs,") >= 0 || /\sinherit\b/.test(v)) return null;
  const m = /(^|\s)(\d*\.?\d+)px(?=\s|\/|$)/.exec(v);
  if (!m) return null;
  const at = m.index + m[1].length;
  return `${v.slice(0, at)}calc(${m[2]}px * ${FS})${v.slice(at + m[2].length + 2)}`;
}

module.exports = function scaleFonts() {
  return {
    postcssPlugin: "skmate-scale-fonts",
    OnceExit(root) {
      root.walkDecls(/^font(-size)?$/i, (d) => {
        for (let p = d.parent; p; p = p.parent) if (p.type === "atrule" && /(keyframes|font-face)$/i.test(p.name)) return;
        const next = d.prop.toLowerCase() === "font" ? scalableFont(d.value) : scalableSize(d.value);
        if (next) d.value = next;
      });
    },
  };
};
module.exports.postcss = true;
module.exports.scalableSize = scalableSize;
module.exports.scalableFont = scalableFont;
