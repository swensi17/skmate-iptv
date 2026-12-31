import { expect, it } from "vitest";
import { parsedOnce } from "./parsedOnce.mjs";

/** The chunk run as SystemJS runs it: what it asks for, and what it gives. */
const run = (code) => {
  const out = {};
  let deps, declare;
  new Function("System", code)({ register: (d, f) => { deps = d; declare = f; } });
  const m = declare((k, v) => { if (typeof k === "object") Object.assign(out, k); else out[k] = v; }, { meta: { url: "x" } });
  (m.setters ?? []).forEach((s) => s({ one: 1 }));
  m.execute();
  return { deps, out };
};
const shapes = [
  'System.register([],function(e,t){"use strict";return{execute:function(){e("a",2)}}});',
  '!function(){function h(x){return x+1}System.register(["./index-legacy-a.js"],function(e,t){"use strict";var o;return{setters:[function(e){o=e.one}],execute:function(){function f(){return h(o)}e({a:f(),b:")}"})}}})}();',
];

it("both wrappers of a chunk go into parentheses, and it does the same", () => {
  for (const code of shapes) {
    const once = parsedOnce(code);
    expect(once).toHaveLength(code.length + 4);
    expect(once).toMatch(/register\(\[[^\]]*\],\(function[^]*execute:\(function/);
    expect(run(once)).toEqual(run(code));
  }
});
it("a file of another shape is left alone", () => {
  expect(parsedOnce('(function(){window.a=1})();')).toBeNull();
  expect(parsedOnce(parsedOnce(shapes[0]))).toBeNull();
});
