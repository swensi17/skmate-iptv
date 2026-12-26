/** Goes through everything the design shows and says what is cut, hidden or lies on something else. Runs in a browser. */
interface Rect { left: number; top: number; right: number; bottom: number }
const meets = (a: Rect, b: Rect): Rect => ({ left: Math.max(a.left, b.left), top: Math.max(a.top, b.top), right: Math.min(a.right, b.right), bottom: Math.min(a.bottom, b.bottom) });
const seenAt = (e: Element): boolean => { const s = getComputedStyle(e); return s.display !== "none" && s.visibility !== "hidden" && (e as HTMLElement).getClientRects().length > 0; };
const name = (e: Element): string => e.className || (e.parentElement ? `${e.parentElement.className}>${e.tagName}` : e.tagName);
/** Whole boxes: none of them may be cut by anything. */
const WHOLE = ".d-row,.d-logo,.d-meter,.d-key,.d-mark,.d-days,.d-hint,.d-b-logo,.d-b-line,.d-b-size,.d-note,.d-digits,.d-story,.d-bar,.d-list,.d-side,.d-foot,.d-head,.d-hole,.d-s-poster,.d-s-title,.d-s-time,.d-s-next,.d-read,.d-read-n,.d-g-row,.d-g-name,.d-g-words,.d-in";

export function cut(root: Element): string[] {
  const bad: string[] = [];
  const say = (what: string, e: Element, words = ""): void => { bad.push(`${what}: ${name(e)}${words ? ` "${words.slice(0, 40)}"` : ""}`); };
  const screen: Rect = { left: 0, top: 0, right: window.innerWidth, bottom: window.innerHeight };
  const clips = (e: Element | null): Element[] => { const out: Element[] = []; for (let x = e; x && x !== root; x = x.parentElement) if (getComputedStyle(x).overflow === "hidden") out.push(x); return out; };
  const texts: Array<{ r: Rect; e: Element; words: string }> = [];
  const walk = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
  for (let n = walk.nextNode(); n; n = walk.nextNode()) {
    const e = n.parentElement as Element, words = (n.nodeValue || "").replace(/\u00a0/g, " ").trim();
    if (!words || !seenAt(e)) continue;
    // What an ellipsis stands for is not on the screen: words end where their box does, less its padding.
    const range = document.createRange();
    range.selectNodeContents(n);
    const around = clips(e);
    for (const b of Array.from(range.getClientRects())) {
      if (b.width < 1) continue;
      // A font's box is higher than its letters: that much of it over an edge shows nothing cut.
      const room = b.height * 0.17;
      let r: Rect = b, gone = false;
      for (const c of around) {
        const k = c.getBoundingClientRect(), s = getComputedStyle(c);
        const out = b.bottom <= k.top + room || b.top >= k.bottom - room;
        const paged = c.classList.contains("d-read-v"), clamped = s.webkitLineClamp !== "none" && s.webkitLineClamp !== "";
        if (out && (paged || clamped)) { gone = true; break; }
        if (out) say("not seen", e, words); else if (b.top < k.top - room || b.bottom > k.bottom + room) say("cut across", e, words);
        if ((b.left < k.left - 1.5 || b.right > k.right + 1.5) && s.textOverflow !== "ellipsis" && !clamped && !around.some((x) => x.classList.contains("roll")) && !around.some((x) => c.contains(x) && getComputedStyle(x).textOverflow === "ellipsis")) say("cut at the side", e, words);
        const pad = s.textOverflow === "ellipsis" ? parseFloat(s.paddingRight) || 0 : 0;
        r = meets(r, { left: k.left, top: k.top, right: k.right - pad, bottom: k.bottom });
      }
      if (gone) continue;
      if (r.left < -1 || r.right > screen.right + 1 || r.top < -room || r.bottom > screen.bottom + room) say("off the screen", e, words);
      if (r.right - r.left > 1) texts.push({ r, e, words });
    }
  }
  root.querySelectorAll(WHOLE).forEach((e) => {
    if (!seenAt(e)) return;
    const b = e.getBoundingClientRect();
    if (b.width === 0 || b.height === 0) return;
    const page = e.closest(".d-read-v");
    if (page) { const k = page.getBoundingClientRect(); if (b.top >= k.bottom - 1 || b.bottom <= k.top + 1) return; }
    for (const k of clips(e.parentElement).map((c) => c.getBoundingClientRect() as Rect).concat(screen)) if (b.left < k.left - 1 || b.top < k.top - 1 || b.right > k.right + 1 || b.bottom > k.bottom + 1) say("box cut", e, (e.textContent || "").trim());
  });
  const layer = (e: Element): Element | null => e.closest(".d-note,.d-digits");
  texts.forEach((a, i) => texts.slice(i + 1).forEach((b) => {
    if (a.e === b.e || layer(a.e) !== layer(b.e)) return;
    const m = meets(a.r, b.r), least = Math.min(a.r.bottom - a.r.top, b.r.bottom - b.r.top);
    if (m.right - m.left > 2 && m.bottom - m.top > least * 0.34) say(`lies on "${b.words.slice(0, 30)}" (${name(b.e)})`, a.e, a.words);
  }));
  const parts = [".d-head", ".d-list", ".d-side", ".d-foot", ".d-hole"].map((q) => root.querySelector(q)).filter((e): e is Element => !!e && seenAt(e));
  parts.forEach((a, i) => parts.slice(i + 1).forEach((b) => { const m = meets(a.getBoundingClientRect(), b.getBoundingClientRect()); if (m.right - m.left > 1 && m.bottom - m.top > 1) say(`lies on ${name(b)}`, a); }));
  // A message or a typed number over a list: never on a row or on the words beside it.
  root.querySelectorAll(".d-note,.d-digits").forEach((n) => {
    if (!seenAt(n)) return;
    const b = n.getBoundingClientRect(), top = document.elementFromPoint((b.left + b.right) / 2, (b.top + b.bottom) / 2);
    if (top !== n) say("is under something", n);
    root.querySelectorAll(".d-row,.d-side,.d-clock").forEach((e) => { if (!seenAt(e)) return; const m = meets(n.getBoundingClientRect(), e.getBoundingClientRect()); if (m.right - m.left > 1 && m.bottom - m.top > 1) say(`lies on ${name(e)}`, n); });
  });
  // The keys take one line, whole, and never move the list.
  const hints = Array.from(root.querySelectorAll(".d-hint")).filter(seenAt).map((e) => e.getBoundingClientRect()), foot = root.querySelector(".d-foot");
  if (foot && seenAt(foot) && hints.length) {
    const f = foot.getBoundingClientRect();
    if (hints.some((r) => Math.abs(r.top - (hints[0] as DOMRect).top) > 1)) say("keys on two lines", foot);
    if (hints.some((r) => r.right > f.right + 1)) say("keys past the side", foot);
  }
  // Nothing but the usual margin to the left of a row's first thing.
  const em = parseFloat(getComputedStyle(root).fontSize), list = root.querySelector(".d-list");
  root.querySelectorAll(".d-row").forEach((row) => {
    if (!list || !seenAt(row)) return;
    const first = Math.min(...Array.from(row.children).filter((e) => seenAt(e) && !e.classList.contains("d-meter") && !e.classList.contains("d-mark") && !e.classList.contains("d-days") && (e.textContent || e.classList.contains("d-logo"))).map((e) => e.getBoundingClientRect().left));
    if (first - list.getBoundingClientRect().left > em * 0.8) say("empty on the left", row, row.textContent || "");
  });
  root.querySelectorAll(".d-row").forEach((row) => {
    if (!seenAt(row)) return;
    const box = Array.from(row.children).filter((e) => seenAt(e) && (e.textContent || e.classList.contains("d-logo") || e.classList.contains("d-meter")));
    // The line of the programme's course runs along the row's very foot, under the letters.
    const thin = (e: Element): boolean => e.classList.contains("d-meter") && e.getBoundingClientRect().height <= Math.max(3, row.getBoundingClientRect().height * 0.09);
    box.forEach((a, i) => box.slice(i + 1).forEach((b) => { if (thin(a) || thin(b)) return; const m = meets(a.getBoundingClientRect(), b.getBoundingClientRect()); if (m.right - m.left > 1 && m.bottom - m.top > 1) say(`lies on ${name(b)}`, a, row.textContent || ""); }));
  });
  return bad.filter((x, i) => bad.indexOf(x) === i);
}
