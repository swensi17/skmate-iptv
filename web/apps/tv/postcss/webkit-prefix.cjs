/*
 * PostCSS plugin for the light build only: LG webOS 1-2 and Samsung Tizen 2.4 draw with WebKit 538, which knows
 * flexbox, transforms, transitions and animations only with the -webkit- prefix (a webOS 2.2 TV reported
 * `display: flex` unsupported, `-webkit-flex` supported). Every such declaration gets its prefixed twin before it.
 */
"use strict";

const PROPS = new Set(["flex", "flex-direction", "flex-wrap", "flex-flow", "flex-grow", "flex-shrink", "flex-basis", "order",
  "align-items", "align-self", "align-content", "justify-content", "transform", "transform-origin", "transition",
  "animation", "animation-name", "animation-duration", "animation-delay", "animation-timing-function",
  "animation-iteration-count", "animation-fill-mode", "animation-direction", "animation-play-state", "user-select"]);

const plugin = () => ({
  postcssPlugin: "skmate-webkit-prefix",
  OnceExit(root) {
    root.walkDecls((d) => {
      const has = (prop, value) => d.parent.some((x) => x.type === "decl" && x.prop === prop && (value === undefined || x.value === value));
      if (d.prop === "display" && (d.value === "flex" || d.value === "inline-flex")) {
        if (!has("display", `-webkit-${d.value}`)) d.cloneBefore({ value: `-webkit-${d.value}` });
        return;
      }
      if (!PROPS.has(d.prop) || has(`-webkit-${d.prop}`)) return;
      d.cloneBefore({ prop: `-webkit-${d.prop}`, value: d.prop === "transition" ? d.value.replace(/\btransform\b/g, "-webkit-transform") : d.value });
    });
    root.walkAtRules("keyframes", (rule) => {
      const twin = rule.clone({ name: "-webkit-keyframes" });
      twin.walkDecls("transform", (d) => { d.prop = "-webkit-transform"; });
      rule.parent.insertBefore(rule, twin);
    });
  },
});
plugin.postcss = true;
module.exports = plugin;
