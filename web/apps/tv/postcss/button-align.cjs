/*
 * PostCSS plugin for the light build only. WebKit 538 (Samsung Tizen 2.4, LG webOS 1-2) lays a flex <button> out in an
 * inner box of its own that is not told the button's `align-items`: the text filled the row, the icon beside it stood at
 * the row's top (Pavel, #4991). `align-self` is a property of the child itself and holds there, so the children of a
 * button get what its `align-items` says: the middle for all, and a rule of their own where a button asks for another.
 * One short selector for the usual case: a rule ending in `*` is looked at for every element of the page.
 */
"use strict";

/** The last compound of [sel] and what stands before it; null when it is not plain enough to be a button. */
function last(sel) {
  let depth = 0, at = 0;
  for (let i = 0; i < sel.length; i++) {
    const c = sel[i];
    if (c === "(" || c === "[") depth++;
    else if (c === ")" || c === "]") depth--;
    else if (depth === 0 && /[\s>+~]/.test(c)) at = i + 1;
  }
  const own = sel.slice(at);
  if (own.includes("::") || !/^(button)?[.[]/.test(own)) return null;
  return { head: sel.slice(0, at), own: own.replace(/^button/, ""), classes: own.match(/\.[\w-]+/g) || [] };
}

const plugin = (opts = {}) => {
  /** Classes some <button> of the app has; without the list every class may be one. */
  const buttons = opts.classes ? new Set(opts.classes) : null;
  const onButton = (x) => !buttons || x.classes.length === 0 || x.classes.every((c) => buttons.has(c.slice(1)));
  return {
    postcssPlugin: "skmate-button-align",
    OnceExit(root, { Rule, Declaration }) {
      const rules = [];
      const aligned = new Set();
      root.walkRules((rule) => {
        if (rule.parent.type === "atrule" && /keyframes$/.test(rule.parent.name)) return;
        const of = (prop) => { let v; rule.each((d) => { if (d.type === "decl" && d.prop === prop) v = d.value; }); return v; };
        const align = of("align-items");
        const flex = /^(inline-)?flex$/.test(of("display") || "");
        if (!align && !flex) return;
        for (const s of rule.selectors) { const x = last(s.trim()); if (x && onButton(x)) { rules.push({ rule, x, align }); if (align) for (const c of x.classes) aligned.add(c); } }
      });
      // A flex button that says nothing of its children stretches them; so do those that ask for something else.
      const odd = (r) => (r.align ? r.align !== "center" : !r.x.classes.some((c) => aligned.has(c)));
      const mixed = new Set();
      for (const r of rules) if (odd(r)) for (const c of r.x.classes) mixed.add(c);
      const out = new Map();
      for (const r of rules) if (odd(r) || (r.align && r.x.classes.some((c) => mixed.has(c)))) {
        const value = r.align || "stretch";
        const key = out.get(r.rule) || { value, sels: [] };
        key.sels.push(`${r.x.head}button${r.x.own} > *`);
        out.set(r.rule, key);
      }
      // A child's own align-self stays above what is said of all children.
      root.walkDecls("align-self", (d) => { d.important = true; });
      out.forEach(({ value, sels }, rule) => rule.after(new Rule({ selectors: sels, nodes: [new Declaration({ prop: "align-self", value })] })));
      if (opts.base && opts.base.test((root.source && root.source.input.file || "").replace(/\\/g, "/"))) {
        root.prepend(new Rule({ selector: "button > *", nodes: [new Declaration({ prop: "align-self", value: "center" })] }));
      }
    },
  };
};
plugin.postcss = true;
module.exports = plugin;
module.exports.last = last;
/** The class names written on a <button> in [text] (a .tsx file); names put together at run time are not seen. */
module.exports.buttonClasses = (text) => {
  const out = new Set();
  for (const m of text.matchAll(/<(?:button|motion\.button)\b([\s\S]*?)>/g)) {
    const c = /\bclass=(?:"([^"]*)"|\{([\s\S]*)$)/.exec(m[1]);
    if (c) for (const n of (c[1] || c[2]).match(/[A-Za-z][\w-]*/g) || []) out.add(n);
  }
  return out;
};
