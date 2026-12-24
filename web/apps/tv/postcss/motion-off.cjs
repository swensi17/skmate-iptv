/*
 * PostCSS plugin: motion switched off (Settings, or by itself on a TV too slow for it) said only of what moves.
 * The stylesheet says it of every element and its ::before and ::after. A browser then works out the style of two more
 * boxes for each element, at every press, on exactly the TVs that are short of time. Here that rule is left out, and each
 * rule with a transition or an animation is followed by the same rule for `data-motion="off"` that makes it instant.
 */
"use strict";

const MOVES = /^(-webkit-)?(transition|animation)(-duration)?$/;
const EVERYTHING = /^:root\[data-motion=["']?off["']?\] \*(::?(before|after))?$/;
const STATED = /\[data-motion=/;

/** [selector] when motion is off. */
const off = (selector) => (/^(:root|html)(?![\w-])/.test(selector)
  ? selector.replace(/^(:root|html)/, '$1[data-motion="off"]')
  : `:root[data-motion="off"] ${selector}`);

const plugin = () => ({
  postcssPlugin: "skmate-motion-off",
  Once(root, { Rule, Declaration }) {
    root.walkRules((rule) => { if (rule.selectors.every((s) => EVERYTHING.test(s))) rule.remove(); });
    // What moves whatever the setting (the ticks of a wait, the short slides of a slow TV) was above the rule on
    // everything, and stays above the rules made here, which are as specific as the ones they follow.
    root.walkRules((rule) => {
      if (rule.nodes.some((d) => d.type === "decl" && MOVES.test(d.prop) && d.important)) rule.selectors = rule.selectors.map((s) => (STATED.test(s) ? s.replace(/^:root/, ":root:root:root:root:root") : s));
    });
    const moving = [];
    root.walkRules((rule) => {
      if (rule.parent.type === "atrule" && /keyframes$/.test(rule.parent.name)) return;
      const kinds = new Set();
      for (const d of rule.nodes) {
        // One marked important is meant to run whatever the setting; "none" does not move.
        if (d.type === "decl" && MOVES.test(d.prop) && !d.important && d.value.trim() !== "none") kinds.add(MOVES.exec(d.prop)[2]);
      }
      if (kinds.size > 0) moving.push([rule, kinds]);
    });
    for (const [rule, kinds] of moving) {
      const selectors = rule.selectors.filter((s) => !STATED.test(s));
      if (selectors.length === 0) continue;
      const still = new Rule({ selectors: selectors.map(off), source: rule.source });
      kinds.forEach((k) => still.append(new Declaration({ prop: `${k}-duration`, value: "0ms", important: true, source: rule.source })));
      rule.after(still);
    }
  },
});
plugin.postcss = true;
module.exports = plugin;
