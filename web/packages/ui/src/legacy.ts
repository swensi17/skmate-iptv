/**
 * Runtime half of the old-TV support (webOS 4 = Chromium 53, Tizen 4 = 56, Tizen 5 = 63). The stylesheet half is
 * the PostCSS plugin in apps/tv/postcss/legacy-tv.cjs; JS syntax and core-js are done by @vitejs/plugin-legacy.
 * Each piece checks for the feature first, so a modern browser runs none of it.
 */

/** Flex `gap` (Chromium 84). `CSS.supports("gap", ...)` is true from 66 for grids only, so it is measured. */
export function supportsFlexGap(doc: Document = document): boolean {
  const box = doc.createElement("div");
  box.style.cssText = "display:flex;flex-direction:column;row-gap:1px;position:absolute;visibility:hidden";
  box.appendChild(doc.createElement("div"));
  box.appendChild(doc.createElement("div"));
  (doc.body || doc.documentElement).appendChild(box);
  const ok = box.scrollHeight === 1;
  box.remove();
  return ok;
}

function supportsSelector(doc: Document, sel: string): boolean {
  try { doc.querySelector(sel); return true; } catch { return false; }
}

const hasText = (start: Node | null, next: (n: Node) => Node | null): boolean => {
  for (let n = start; n && n.nodeType !== 1; n = next(n)) if (n.nodeType === 3 && /\S/.test((n as Text).data)) return true;
  return false;
};

/**
 * A text run inside a flex box (an icon and its label) is a flex item the stylesheet cannot select, so the gap
 * beside it cannot be a margin on it. The element next to it gets `data-nfg`: "a" when text follows it, "b" when
 * text comes before it; the fallback rules put the gap on that side of the element instead.
 */
function markTextNeighbours(el: Element): void {
  const a = hasText(el.nextSibling, (n) => n.nextSibling);
  const b = hasText(el.previousSibling, (n) => n.previousSibling);
  const v = a && b ? "a b" : a ? "a" : b ? "b" : "";
  const was = el.getAttribute("data-nfg");
  if (v && was !== v) el.setAttribute("data-nfg", v);
  else if (!v && was !== null) el.removeAttribute("data-nfg");
}

function markChildren(parent: Node | null): void {
  if (!parent || parent.nodeType !== 1) return;
  for (let c = (parent as Element).firstElementChild; c; c = c.nextElementSibling) markTextNeighbours(c);
}

function markTree(root: Element): void {
  markTextNeighbours(root);
  const all = root.getElementsByTagName("*");
  for (let i = 0; i < all.length; i++) markTextNeighbours(all[i] as Element);
}

function watchTextNeighbours(root: Element): void {
  markTree(root);
  new MutationObserver((records) => {
    for (const r of records) {
      if (r.type === "characterData") { markChildren(r.target.parentNode); continue; }
      markChildren(r.target);
      for (let i = 0; i < r.addedNodes.length; i++) {
        const n = r.addedNodes[i] as Node;
        if (n.nodeType === 1) markTree(n as Element);
      }
    }
  }).observe(root, { childList: true, subtree: true, characterData: true });
}

/** `:focus-within` (Chromium 60): the focused element's ancestors carry `data-focus-within` instead. */
function polyfillFocusWithin(doc: Document): void {
  let marked: Element[] = [];
  const update = () => {
    const chain: Element[] = [];
    for (let el = doc.activeElement; el && el !== doc.documentElement; el = el.parentElement) chain.push(el);
    for (const el of marked) if (chain.indexOf(el) < 0) el.removeAttribute("data-focus-within");
    for (const el of chain) if (!el.hasAttribute("data-focus-within")) el.setAttribute("data-focus-within", "");
    marked = chain;
  };
  doc.addEventListener("focusin", update, true);
  doc.addEventListener("focusout", () => setTimeout(update, 0), true);
}

/** `Node.isConnected` (Chromium 54). */
function polyfillIsConnected(): void {
  if ("isConnected" in Node.prototype) return;
  Object.defineProperty(Node.prototype, "isConnected", {
    configurable: true,
    get(this: Node) {
      const doc = this.ownerDocument;
      return this.nodeType === 9 || (!!doc && doc.documentElement.contains(this));
    },
  });
}

/**
 * What WebKit 538 (LG webOS 1-2, Samsung Tizen 2.4) lacks of the DOM: `matches`, `closest` (without it the remote
 * cannot move the focus at all), `NodeList.forEach`, `append` and `prepend`.
 */
export function polyfillElementMethods(element: object, nodeList?: object): void {
  const e = element as Record<string, unknown>;
  if (!e.matches) e.matches = e.webkitMatchesSelector;
  if (!e.closest) {
    e.closest = function (this: Element, selector: string): Element | null {
      for (let n: Element | null = this; n && n.nodeType === 1; n = n.parentNode as Element | null) if (n.matches(selector)) return n;
      return null;
    };
  }
  const nodes = (all: unknown[]): Node => {
    const box = document.createDocumentFragment();
    for (const x of all) box.appendChild(x instanceof Node ? x : document.createTextNode(String(x)));
    return box;
  };
  // Chromium before 61 (Tizen 4, webOS 3 and 4) scrolls an element only by its scrollLeft and scrollTop: at once, not smoothly.
  if (!e.scrollTo) {
    const by = (more: boolean) => function (this: Element, x?: ScrollToOptions | number, y?: number): void {
      const to = typeof x === "object" && x ? x : { left: x, top: y };
      if (typeof to.left === "number") this.scrollLeft = to.left + (more ? this.scrollLeft : 0);
      if (typeof to.top === "number") this.scrollTop = to.top + (more ? this.scrollTop : 0);
    };
    e.scroll = e.scrollTo = by(false);
    e.scrollBy = by(true);
  }
  if (!e.append) e.append = function (this: Node, ...all: unknown[]) { this.appendChild(nodes(all)); };
  if (!e.prepend) e.prepend = function (this: Node, ...all: unknown[]) { this.insertBefore(nodes(all), this.firstChild); };
  const list = nodeList as Record<string, unknown> | undefined;
  if (list && !list.forEach) list.forEach = Array.prototype.forEach;
}

const KEY_NAMES: Record<number, string> = {
  8: "Backspace", 9: "Tab", 13: "Enter", 27: "Escape", 32: " ", 33: "PageUp", 34: "PageDown", 35: "End", 36: "Home",
  37: "ArrowLeft", 38: "ArrowUp", 39: "ArrowRight", 40: "ArrowDown", 46: "Delete", 93: "ContextMenu",
};

/** The name of a key from its code alone: arrows, OK and the like, digits and letters; "Unidentified" for the rest. */
export function keyName(code: number, shift = false): string {
  const named = KEY_NAMES[code];
  if (named) return named;
  if (code >= 48 && code <= 57) return String.fromCharCode(code);
  if (code >= 96 && code <= 105) return String(code - 96);
  if (code >= 65 && code <= 90) return String.fromCharCode(shift ? code : code + 32);
  return "Unidentified";
}

/** `KeyboardEvent.key` (WebKit 601): the engine of webOS 1-2 and Tizen 2.4 sends only the code. */
export function polyfillKeyName(proto: object): boolean {
  if ("key" in proto) return false;
  Object.defineProperty(proto, "key", {
    configurable: true,
    get(this: { keyCode: number; shiftKey?: boolean }) { return keyName(this.keyCode, this.shiftKey === true); },
  });
  return true;
}

/** A key whose release never came is let go this long after its last press. */
const RELEASE_LOST_MS = 1000;

/**
 * `KeyboardEvent.repeat` (Chromium 32, Safari 10.1): the engine of Tizen 2.4 and webOS 1-2 has none, so every repeat of a
 * held arrow passed for a new press. None was dropped when the list could not keep up: they queued, and the remote
 * answered seconds late. Here a press of a key not let go since its last press is a repeat. A remote that sends no
 * releases at all has no held keys to tell. [on] is the window: this listener must be the first to see a key.
 */
export function polyfillKeyRepeat(proto: object, on: Pick<EventTarget, "addEventListener">): boolean {
  if ("repeat" in proto) return false;
  let down = 0, held = false, releases = false;
  let timer: ReturnType<typeof setTimeout> | undefined;
  on.addEventListener("keydown", (e) => {
    const code = (e as KeyboardEvent).keyCode;
    held = releases && code === down;
    down = code;
    clearTimeout(timer);
    // In two parts: a step that took the thread for longer than this must not end the hold before the presses that
    // queued behind it are seen.
    timer = setTimeout(() => { timer = setTimeout(() => { down = 0; }, RELEASE_LOST_MS / 2); }, RELEASE_LOST_MS / 2);
  }, true);
  on.addEventListener("keyup", () => { releases = true; held = false; down = 0; clearTimeout(timer); }, true);
  Object.defineProperty(proto, "repeat", { configurable: true, get(this: { type: string; keyCode: number }) { return held && this.type === "keydown" && this.keyCode === down; } });
  return true;
}

/**
 * Styles set from code (a list's rows are placed by `style.transform`): WebKit 538 (LG webOS 1-2) knows them only with
 * the -webkit- prefix and ignores the plain names, so every row lay on the first one. The stylesheets get their
 * prefixes at build time (webkit-prefix.cjs); this is the same for what the code sets. Returns the names it took over.
 */
export function polyfillPrefixedStyles(style: object, proto: object): string[] {
  const done: string[] = [];
  for (const name of ["transform", "transition", "animationDelay", "flexGrow"]) {
    const own = `webkit${name.charAt(0).toUpperCase()}${name.slice(1)}`;
    if (name in style || !(own in style)) continue;
    Object.defineProperty(proto, name, {
      configurable: true,
      get(this: Record<string, string>) { return this[own]; },
      set(this: Record<string, string>, v: string) { this[own] = v; },
    });
    done.push(name);
  }
  return done;
}

/** The nearest ancestor that scrolls vertically (overflow other than visible, and taller content than its box). */
function scrollParent(el: Element): HTMLElement | null {
  for (let p = el.parentElement; p; p = p.parentElement) {
    if (p.scrollHeight > p.clientHeight && getComputedStyle(p).overflowY !== "visible") return p;
  }
  return null;
}

/**
 * `scrollIntoView({ block })` (Chromium 61): an older engine reads the object as `true` (align to the top). The
 * options are honoured on the nearest scrolling box; `inline` and `behavior` are left to the engine.
 */
function polyfillScrollIntoViewOptions(doc: Document): void {
  if ("scrollBehavior" in doc.documentElement.style) return;
  const native = Element.prototype.scrollIntoView;
  Element.prototype.scrollIntoView = function (this: Element, arg?: boolean | ScrollIntoViewOptions) {
    if (arg === undefined || typeof arg === "boolean") return native.call(this, arg);
    const block = arg.block ?? "start";
    if (block === "start") return native.call(this, true);
    if (block === "end") return native.call(this, false);
    const box = scrollParent(this);
    if (!box) return native.call(this, true);
    const r = this.getBoundingClientRect();
    const b = box.getBoundingClientRect();
    // The rects are scaled with the stage; scrollTop is not.
    const scale = box.offsetHeight > 0 ? b.height / box.offsetHeight || 1 : 1;
    if (block === "center") box.scrollTop += (r.top + r.height / 2 - (b.top + b.height / 2)) / scale;
    else if (r.top < b.top) box.scrollTop += (r.top - b.top) / scale;
    else if (r.bottom > b.bottom) box.scrollTop += (r.bottom - b.bottom) / scale;
  } as typeof Element.prototype.scrollIntoView;
}

/** Latin letters with accents and the letters they are made on, place by place (what NFKD leaves once the marks go). */
const ACCENTED = "ÀÁÂÃÄÅÇÈÉÊËÌÍÎÏÑÒÓÔÕÖÙÚÛÜÝàáâãäåçèéêëìíîïñòóôõöùúûüýÿĀāĂăĄąĆćĈĉĊċČčĎďĒēĔĕĖėĘęĚěĜĝĞğĠġĢģĤĥĨĩĪīĬĭĮįİĴĵĶķĹĺĻļĽľŃńŅņŇňŌōŎŏŐőŔŕŖŗŘřŚśŜŝŞşŠšŢţŤťŨũŪūŬŭŮůŰűŲųŴŵŶŷŸŹźŻżŽžſƠơƯưǍǎǏǐǑǒǓǔǕǖǗǘǙǚǛǜǞǟǠǡǢǣǦǧǨǩǪǫǬǭǮǯǰǴǵǸǹǺǻǼǽǾǿȀȁȂȃȄȅȆȇȈȉȊȋȌȍȎȏȐȑȒȓȔȕȖȗȘșȚțȞȟȦȧȨȩȪȫȬȭȮȯȰȱȲȳ";
const PLAIN = "AAAAAACEEEEIIIINOOOOOUUUUYaaaaaaceeeeiiiinooooouuuuyyAaAaAaCcCcCcCcDdEeEeEeEeEeGgGgGgGgHhIiIiIiIiIJjKkLlLlLlNnNnNnOoOoOoRrRrRrSsSsSsSsTtTtUuUuUuUuUuUuWwYyYZzZzZzsOoUuAaIiOoUuUuUuUuUuAaAaÆæGgKkOoOoƷʒjGgNnAaÆæØøAaAaEeEeIiIiOoOoRrRrUuUuSsTtHhAaEeOoOoOoOoYy";

/**
 * `String.prototype.normalize` (Chrome 34, Safari 10): Tizen 2.4's engine has none, and search, the guide's matching
 * and the 18+ words called it on every channel ("'undefined' is not a function", the guide never linked). The
 * stand-in leaves the composed forms as they are and folds the accented Latin letters to their plain ones for the
 * decomposed forms: every caller drops the accent marks right after, so it reads the same as the real one.
 */
export function polyfillNormalize(proto: { normalize?: unknown } = String.prototype as unknown as { normalize?: unknown }): boolean {
  if (typeof proto.normalize === "function") return false;
  proto.normalize = function (this: string, form?: string): string {
    const s = String(this);
    if (form !== "NFD" && form !== "NFKD") return s;
    let out = "";
    for (let i = 0; i < s.length; i++) {
      const at = ACCENTED.indexOf(s.charAt(i));
      out += at < 0 ? s.charAt(i) : PLAIN.charAt(at);
    }
    return out;
  };
  return true;
}

let preventScroll: boolean | null = null;

/** Whether `focus({ preventScroll })` is honoured (Chromium 64): an older engine never reads the option. */
export function supportsPreventScroll(): boolean {
  if (preventScroll !== null) return preventScroll;
  preventScroll = false;
  try {
    const probe = document.createElement("div");
    probe.focus({ get preventScroll() { preventScroll = true; return true; } } as FocusOptions);
  } catch { /* stays false */ }
  return preventScroll;
}

/**
 * `el.focus({ preventScroll: true })` that also holds on an engine without the option: the scroll positions of the
 * ancestors are put back after the focus (the browser would scroll a list, or the stage, to the control).
 */
export function focusWithoutScroll(el: HTMLElement): void {
  if (supportsPreventScroll()) { el.focus({ preventScroll: true }); return; }
  const saved: Array<[Element, number, number]> = [];
  for (let p = el.parentElement; p; p = p.parentElement) saved.push([p, p.scrollTop, p.scrollLeft]);
  const x = window.pageXOffset;
  const y = window.pageYOffset;
  el.focus();
  for (const [p, top, left] of saved) {
    if (p.scrollTop !== top) p.scrollTop = top;
    if (p.scrollLeft !== left) p.scrollLeft = left;
  }
  if (window.pageXOffset !== x || window.pageYOffset !== y) window.scrollTo(x, y);
}

/**
 * Sets up what the engine lacks, before the first render: `html.no-flex-gap` for the stylesheet fallbacks and the
 * text-run marks they need, `:focus-within`, `isConnected` and `scrollIntoView` options. Returns what was missing.
 */
export function installLegacySupport(doc: Document = document): string[] {
  const missing: string[] = [];
  try {
    if (polyfillNormalize()) missing.push("normalize");
    if (typeof Element !== "undefined") polyfillElementMethods(Element.prototype, typeof NodeList !== "undefined" ? NodeList.prototype : undefined);
    if (typeof KeyboardEvent !== "undefined") { polyfillKeyName(KeyboardEvent.prototype); if (polyfillKeyRepeat(KeyboardEvent.prototype, window)) missing.push("key-repeat"); }
    if (typeof CSSStyleDeclaration !== "undefined" && polyfillPrefixedStyles(doc.documentElement.style, CSSStyleDeclaration.prototype).length > 0) missing.push("plain-styles");
    polyfillIsConnected();
    if (!supportsFlexGap(doc)) {
      missing.push("flex-gap");
      doc.documentElement.classList.add("no-flex-gap");
      watchTextNeighbours(doc.body || doc.documentElement);
    }
    if (!supportsSelector(doc, ":focus-within")) { missing.push("focus-within"); polyfillFocusWithin(doc); }
    if (!("scrollBehavior" in doc.documentElement.style)) { missing.push("scroll-into-view-options"); polyfillScrollIntoViewOptions(doc); }
    if (!supportsPreventScroll()) missing.push("prevent-scroll");
  } catch { /* a fallback must never stop the app from starting */ }
  return missing;
}
