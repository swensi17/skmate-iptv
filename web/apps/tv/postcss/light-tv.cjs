/*
 * PostCSS plugin for the light build only (Samsung Tizen 2.4, LG webOS 1-2): leaves out what those TVs never show.
 * - Shadows, blurs, filters and will-change: they cost drawing time. They were switched off by a rule on every element and
 *   its ::before and ::after, which the TV then worked out again at each press; now they are not in the stylesheet at all.
 *   The player panel's backdrop (.tp-hole) is one solid shadow and stays.
 * - The tablet and phone layout, touch and the custom dark focus plate: the light build is for a television only.
 */
"use strict";

const EFFECTS = /^(-webkit-)?(box-shadow|text-shadow|backdrop-filter|filter|will-change)$/;
const NEVER = /\[data-(layout=["']?compact|input=["']?touch|plate=)/;

/** True for a selector that asks for something the light build never has (":not(...)" of it is always true, and stays). */
const never = (selector) => NEVER.test(selector.replace(/:not\([^()]*\)/g, ""));

const plugin = () => ({
  postcssPlugin: "skmate-light-tv",
  Once(root) {
    root.walkRules((rule) => {
      if (rule.parent && rule.parent.type === "atrule" && /keyframes$/.test(rule.parent.name)) return;
      const kept = rule.selectors.filter((s) => !never(s));
      if (kept.length === 0) { rule.remove(); return; }
      if (kept.length < rule.selectors.length) rule.selectors = kept;
    });
    root.walkDecls((d) => {
      if (EFFECTS.test(d.prop) && !(d.parent.selector || "").includes(".tp-hole")) d.remove();
    });
    root.walkRules((rule) => { if (rule.nodes.length === 0) rule.remove(); });
    root.walkAtRules((at) => { if (at.nodes && at.nodes.length === 0) at.remove(); });
  },
});
plugin.postcss = true;
module.exports = plugin;
